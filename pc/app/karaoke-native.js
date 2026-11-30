/* Separación de voz, en su propio proceso.
 *
 * Misma matemática que en el teléfono (AiSeparator.java) y el mismo modelo
 * UVR MDX-Net Inst_HQ_3, pero con ONNX Runtime nativo, que en un PC va mucho
 * más rápido que el motor de navegador.
 *
 * Recibe un archivo con el audio en 16 bits (44.100 Hz, dos canales
 * entrelazados) y deja dos WAV: el acompañamiento y la voz sola.
 */
"use strict";

const fs = require("fs");
const path = require("path");
const D = require("./karaoke-dsp.js");
const ort = require("onnxruntime-node");

const { NF, DIM_F, DIM_T, SEG, PAD, STEP, RATE, COMPENSATE } = D;

/** Avisa al proceso principal de cómo va. */
function say(msg) {
  try {
    if (process.parentPort) process.parentPort.postMessage(msg);
    else if (process.send) process.send(msg);
  } catch (e) {}
}

function wavHeader(frames) {
  const data = frames * 4;
  const h = Buffer.alloc(44);
  h.write("RIFF", 0); h.writeUInt32LE(36 + data, 4); h.write("WAVE", 8);
  h.write("fmt ", 12); h.writeUInt32LE(16, 16); h.writeUInt16LE(1, 20); h.writeUInt16LE(2, 22);
  h.writeUInt32LE(RATE, 24); h.writeUInt32LE(RATE * 4, 28); h.writeUInt16LE(4, 32); h.writeUInt16LE(16, 34);
  h.write("data", 36); h.writeUInt32LE(data, 40);
  return h;
}

async function main(job) {
  const pcm = new Int16Array(fs.readFileSync(job.pcm).buffer);
  const frames = Math.floor(pcm.length / 2);
  if (!frames) throw new Error("el audio llegó vacío");

  const sess = await ort.InferenceSession.create(job.model, {
    executionProviders: ["cpu"],
    graphOptimizationLevel: "all",
    intraOpNumThreads: Math.max(1, job.threads | 0) || 2,
    interOpNumThreads: 1
  });
  const inName = sess.inputNames[0];
  const outName = sess.outputNames[0];

  const fdInst = fs.openSync(job.inst, "w");
  const fdVoice = fs.openSync(job.voice, "w");
  fs.writeSync(fdInst, wavHeader(frames));
  fs.writeSync(fdVoice, wavHeader(frames));

  const fft = new D.MixedFft(NF);
  const win = D.hann();
  const wsum = D.windowSum(win);
  const re = new Float32Array(NF), im = new Float32Array(NF);
  const sl = new Float32Array(SEG), sr = new Float32Array(SEG);
  const spec = new Float32Array(4 * DIM_F * DIM_T);
  const specIn = new Float32Array(4 * DIM_F * DIM_T);
  const ol = new Float32Array(SEG), or_ = new Float32Array(SEG);
  const ml = new Float32Array(SEG), mr = new Float32Array(SEG);
  const outA = Buffer.alloc(STEP * 4);
  const outB = Buffer.alloc(STEP * 4);

  const total = Math.ceil(frames / STEP);
  const t0 = Date.now();
  let modelMs = 0;

  for (let w = 0; w < total; w++) {
    const start = w * STEP - PAD;
    sl.fill(0); sr.fill(0);
    const from = Math.max(0, start), to = Math.min(frames, start + SEG);
    for (let i = from; i < to; i++) {
      const p = i - start;
      sl[p] = pcm[2 * i] / 32768;
      sr[p] = pcm[2 * i + 1] / 32768;
    }

    D.stft(sl, sr, spec, fft, win, re, im);
    specIn.set(spec);                       // la mezcla de referencia, para la voz

    const tM = Date.now();
    const res = await sess.run({ [inName]: new ort.Tensor("float32", spec, [1, 4, DIM_F, DIM_T]) });
    modelMs += Date.now() - tM;
    spec.set(res[outName].data);

    D.istft(spec, ol, or_, fft, win, re, im);      // acompañamiento
    D.istft(specIn, ml, mr, fft, win, re, im);     // mezcla original

    const n = Math.min(STEP, frames - w * STEP);
    for (let i = 0; i < n; i++) {
      const p = PAD + i;
      const a = COMPENSATE * ol[p] / wsum[p];
      const b = COMPENSATE * or_[p] / wsum[p];
      outA.writeInt16LE(D.pcm16(a), i * 4);
      outA.writeInt16LE(D.pcm16(b), i * 4 + 2);
      outB.writeInt16LE(D.pcm16(ml[p] / wsum[p] - a), i * 4);      // voz = mezcla − acompañamiento
      outB.writeInt16LE(D.pcm16(mr[p] / wsum[p] - b), i * 4 + 2);
    }
    fs.writeSync(fdInst, outA, 0, n * 4);
    fs.writeSync(fdVoice, outB, 0, n * 4);

    const done = w + 1;
    const elapsed = (Date.now() - t0) / 1000;
    const left = Math.round(elapsed / done * (total - done));
    say({
      type: "progress",
      progress: done / total,
      window: done, total,
      stage: `Separando la voz… ${Math.round(100 * done / total)} %` +
             (done < total ? ` · faltan ${left < 60 ? left + " s" : Math.ceil(left / 60) + " min"}` : "")
    });
  }

  fs.closeSync(fdInst);
  fs.closeSync(fdVoice);
  say({ type: "done", frames, totalMs: Date.now() - t0, modelMs, windows: total });
}

const job = JSON.parse(process.argv[2] || "{}");
main(job).catch(e => {
  say({ type: "error", error: String((e && e.message) || e) });
  setTimeout(() => process.exit(1), 50);
});
