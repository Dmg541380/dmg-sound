/* Trabajador del karaoke: separa la pista del acompañamiento de la voz con el
   modelo UVR MDX-Net Inst_HQ_3, el mismo que usa la app de Android.

   Va en un hilo aparte para que la interfaz siga fluida mientras trabaja.
   Recibe el audio ya descodificado (44.100 Hz, dos canales) y devuelve dos
   pistas en 16 bits: el acompañamiento (para cantar encima) y la voz sola. */
"use strict";

importScripts("karaoke-dsp.js", "ort/ort.wasm.min.js");

const D = self.DmgDsp;
let cancelled = false;

self.onmessage = e => {
  const m = e.data || {};
  if (m.cmd === "cancel") { cancelled = true; return; }
  if (m.cmd === "run") {
    cancelled = false;
    run(m).catch(err => self.postMessage({ type: "error", error: String(err && err.message || err) }));
  }
};

const say = (type, extra) => self.postMessage(Object.assign({ type }, extra));

async function run(m) {
  const { NF, DIM_F, DIM_T, SEG, PAD, STEP, COMPENSATE } = D;
  const left = m.left, right = m.right;
  const frames = left.length;

  say("stage", { stage: "Preparando el modelo…", progress: 0.02 });
  // ruta absoluta: con "ort/" a secas el navegador lo toma por un nombre de módulo
  self.ort.env.wasm.wasmPaths = new URL("ort/", self.location.href).href;
  self.ort.env.wasm.numThreads = m.threads || 1;
  self.ort.env.logLevel = "error";

  const t0 = Date.now();
  const session = await self.ort.InferenceSession.create(m.model, {
    executionProviders: ["wasm"],
    graphOptimizationLevel: "all"
  });
  const inName = session.inputNames[0];
  const outName = session.outputNames[0];
  const sessionMs = Date.now() - t0;
  if (cancelled) return say("cancelled", {});

  const fft = new D.MixedFft(NF);
  const win = D.hann();
  const wsum = D.windowSum(win);
  const re = new Float32Array(NF), im = new Float32Array(NF);
  const sl = new Float32Array(SEG), sr = new Float32Array(SEG);
  const spec = new Float32Array(4 * DIM_F * DIM_T);
  const specIn = new Float32Array(4 * DIM_F * DIM_T);
  const ol = new Float32Array(SEG), or_ = new Float32Array(SEG);
  const ml = new Float32Array(SEG), mr = new Float32Array(SEG);

  const inst = new Int16Array(frames * 2);
  const voice = new Int16Array(frames * 2);

  const total = Math.ceil(frames / STEP);
  let modelMs = 0;

  for (let w = 0; w < total; w++) {
    if (cancelled) return say("cancelled", {});
    const start = w * STEP - PAD;

    // el trozo de audio de esta ventana, con ceros fuera de la canción
    sl.fill(0); sr.fill(0);
    const from = Math.max(0, start);
    const to = Math.min(frames, start + SEG);
    for (let i = from; i < to; i++) {
      const p = i - start;
      sl[p] = left[i];
      sr[p] = right[i];
    }

    D.stft(sl, sr, spec, fft, win, re, im);
    specIn.set(spec);                       // la mezcla de referencia, para sacar la voz

    const tM = Date.now();
    const tin = new self.ort.Tensor("float32", spec, [1, 4, DIM_F, DIM_T]);
    const res = await session.run({ [inName]: tin });
    modelMs += Date.now() - tM;
    const out = res[outName].data;
    spec.set(out);
    if (cancelled) return say("cancelled", {});

    D.istft(spec, ol, or_, fft, win, re, im);      // acompañamiento
    D.istft(specIn, ml, mr, fft, win, re, im);     // mezcla original

    const n = Math.min(STEP, frames - w * STEP);
    const base = w * STEP;
    for (let i = 0; i < n; i++) {
      const p = PAD + i;
      const a = COMPENSATE * ol[p] / wsum[p];
      const b = COMPENSATE * or_[p] / wsum[p];
      const o = (base + i) * 2;
      inst[o] = D.pcm16(a);
      inst[o + 1] = D.pcm16(b);
      voice[o] = D.pcm16(ml[p] / wsum[p] - a);     // voz = mezcla − acompañamiento
      voice[o + 1] = D.pcm16(mr[p] / wsum[p] - b);
    }

    const done = w + 1;
    const elapsed = (Date.now() - t0) / 1000;
    const queda = Math.round(elapsed / done * (total - done));
    say("stage", {
      stage: "Separando la voz… " + Math.round(100 * done / total) + " %" +
             (done < total ? " · faltan " + (queda < 90 ? queda + " s" : Math.ceil(queda / 60) + " min") : ""),
      progress: 0.05 + 0.93 * done / total,
      window: done, total
    });
    await new Promise(r => setTimeout(r, 0));      // deja llegar un posible «cancelar»
  }

  session.release && session.release();
  say("done", {
    inst, voice, frames,
    sessionMs, modelMs, totalMs: Date.now() - t0
  });
}
