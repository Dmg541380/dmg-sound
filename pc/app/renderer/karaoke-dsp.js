/* Motor del karaoke: la misma matemática que en el teléfono (AiSeparator.java y
   MixedFft.java), portada a JavaScript. Se carga en el trabajador del karaoke y
   también se puede cargar desde Node para probarla.

   Modelo UVR MDX-Net Inst_HQ_3: entrada [1, 4, 3072, 256] con el espectro de
   los dos canales (L real, L imaginaria, R real, R imaginaria). */
(function (root) {
  "use strict";

  const NF = 6144;            // tamaño de la ventana
  const HOP = 1024;
  const DIM_F = 3072;         // bins que ve la red
  const DIM_T = 256;          // columnas de tiempo por ventana
  const SEG = HOP * (DIM_T - 1);      // 261120 muestras
  const PAD = 8192;
  const STEP = SEG - 2 * PAD;         // avance útil
  const RATE = 44100;
  const COMPENSATE = 1.022;   // factor de UVR para este modelo exacto
  const ZERO_BINS = 3;        // UVR pone a cero de DC a ~14 Hz

  /** FFT compleja de tamaño 2^a · 3^b (aquí 6144 = 3 · 2048), recursiva, sin reservar por llamada. */
  class MixedFft {
    constructor(n) {
      this.n = n;
      let m = n;
      const f = [];
      while (m % 3 === 0) { f.push(3); m /= 3; }
      while (m % 2 === 0) { f.push(2); m /= 2; }
      if (m !== 1) throw new Error("Tamaño no soportado: " + n);
      this.factors = f;
      this.cosT = new Float32Array(n);
      this.sinT = new Float32Array(n);
      for (let i = 0; i < n; i++) {
        const a = -2 * Math.PI * i / n;
        this.cosT[i] = Math.cos(a);
        this.sinT[i] = Math.sin(a);
      }
      this.tr = new Float32Array(n);
      this.ti = new Float32Array(n);
    }

    forward(re, im) {
      this._rec(re, im, 0, 1, this.n, 0, this.tr, this.ti, 0);
      re.set(this.tr);
      im.set(this.ti);
    }

    /** Inversa: conj(fft(conj(x))) / n. */
    inverse(re, im) {
      const n = this.n;
      for (let i = 0; i < n; i++) im[i] = -im[i];
      this.forward(re, im);
      const s = 1 / n;
      for (let i = 0; i < n; i++) { re[i] *= s; im[i] = -im[i] * s; }
    }

    _rec(xr, xi, off, stride, len, fi, or_, oi, o) {
      if (len === 1) { or_[o] = xr[off]; oi[o] = xi[off]; return; }
      const p = this.factors[fi];
      const m = len / p;
      for (let q = 0; q < p; q++) {
        this._rec(xr, xi, off + q * stride, stride * p, m, fi + 1, or_, oi, o + q * m);
      }
      const tw = this.n / len;
      const cosT = this.cosT, sinT = this.sinT;
      if (p === 2) {
        for (let k = 0; k < m; k++) {
          const wr = cosT[k * tw], wi = sinT[k * tw];
          const a = o + k, b = a + m;
          const br = or_[b] * wr - oi[b] * wi;
          const bi = or_[b] * wi + oi[b] * wr;
          const ar = or_[a], ai = oi[a];
          or_[a] = ar + br; oi[a] = ai + bi;
          or_[b] = ar - br; oi[b] = ai - bi;
        }
      } else {
        const c = -0.5, s = -0.8660254037844386;   // sin(-2π/3)
        for (let k = 0; k < m; k++) {
          const a = o + k, b = a + m, d = b + m;
          const w1r = cosT[k * tw], w1i = sinT[k * tw];
          const w2r = cosT[2 * k * tw], w2i = sinT[2 * k * tw];
          const x0r = or_[a], x0i = oi[a];
          const x1r = or_[b] * w1r - oi[b] * w1i;
          const x1i = or_[b] * w1i + oi[b] * w1r;
          const x2r = or_[d] * w2r - oi[d] * w2i;
          const x2i = or_[d] * w2i + oi[d] * w2r;
          const sr = x1r + x2r, si = x1i + x2i;
          const dr = x1r - x2r, di = x1i - x2i;
          or_[a] = x0r + sr; oi[a] = x0i + si;
          const mr = x0r + c * sr, mi = x0i + c * si;
          or_[b] = mr - s * di; oi[b] = mi + s * dr;
          or_[d] = mr + s * di; oi[d] = mi - s * dr;
        }
      }
    }
  }

  function hann() {
    const w = new Float32Array(NF);
    for (let i = 0; i < NF; i++) w[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / NF);
    return w;
  }
  /** Suma de ventanas al cuadrado: deshace el solapamiento al reconstruir. */
  function windowSum(win) {
    const ws = new Float32Array(SEG);
    for (let t = 0; t < DIM_T; t++) {
      const base = t * HOP - NF / 2;
      for (let i = 0; i < NF; i++) {
        const p = base + i;
        if (p >= 0 && p < SEG) ws[p] += win[i] * win[i];
      }
    }
    for (let i = 0; i < SEG; i++) if (ws[i] < 1e-4) ws[i] = 1e-4;
    return ws;
  }
  function reflect(p, len) {
    if (p < 0) p = -p;
    if (p >= len) p = 2 * (len - 1) - p;
    return p < 0 ? 0 : (p >= len ? len - 1 : p);
  }

  /** STFT de los dos canales con una sola FFT compleja (L real, R imaginario). */
  function stft(sl, sr, out, fft, win, re, im) {
    for (let t = 0; t < DIM_T; t++) {
      const base = t * HOP - NF / 2;
      for (let i = 0; i < NF; i++) {
        const p = reflect(base + i, SEG);
        re[i] = sl[p] * win[i];
        im[i] = sr[p] * win[i];
      }
      fft.forward(re, im);
      for (let k = 0; k < DIM_F; k++) {
        const m = k === 0 ? 0 : NF - k;
        let lr = 0.5 * (re[k] + re[m]);
        let li = 0.5 * (im[k] - im[m]);
        let rr = 0.5 * (im[k] + im[m]);
        let ri = -0.5 * (re[k] - re[m]);
        if (k < ZERO_BINS) { lr = 0; li = 0; rr = 0; ri = 0; }
        out[(0 * DIM_F + k) * DIM_T + t] = lr;
        out[(1 * DIM_F + k) * DIM_T + t] = li;
        out[(2 * DIM_F + k) * DIM_T + t] = rr;
        out[(3 * DIM_F + k) * DIM_T + t] = ri;
      }
    }
  }

  /** ISTFT con solapamiento de un espectro [4][DIM_F][DIM_T]. */
  function istft(spec, outL, outR, fft, win, re, im) {
    outL.fill(0); outR.fill(0);
    for (let t = 0; t < DIM_T; t++) {
      re.fill(0); im.fill(0);
      for (let k = 0; k < DIM_F; k++) {
        const lr = spec[(0 * DIM_F + k) * DIM_T + t];
        const li = spec[(1 * DIM_F + k) * DIM_T + t];
        const rr = spec[(2 * DIM_F + k) * DIM_T + t];
        const ri = spec[(3 * DIM_F + k) * DIM_T + t];
        re[k] += lr - ri;
        im[k] += li + rr;
        if (k > 0) {
          const m = NF - k;
          re[m] += lr + ri;
          im[m] += -li + rr;
        }
      }
      fft.inverse(re, im);
      const base = t * HOP - NF / 2;
      for (let i = 0; i < NF; i++) {
        const p = base + i;
        if (p < 0 || p >= SEG) continue;
        outL[p] += re[i] * win[i];
        outR[p] += im[i] * win[i];
      }
    }
  }

  /** A entero de 16 bits, con la misma curva suave de UVR por encima de 0,97. */
  function pcm16(x) {
    const a = Math.abs(x);
    if (a > 0.97) {
      if (Number.isNaN(x)) return 0;
      const y = 0.97 + 0.03 * Math.tanh((a - 0.97) / 0.03);
      x = x < 0 ? -y : y;
    }
    return Math.max(-32768, Math.min(32767, Math.round(x * 32767)));
  }

  root.DmgDsp = {
    NF, HOP, DIM_F, DIM_T, SEG, PAD, STEP, RATE, COMPENSATE, ZERO_BINS,
    MixedFft, hann, windowSum, reflect, stft, istft, pcm16
  };
})(typeof self !== "undefined" ? self : globalThis);

if (typeof module !== "undefined" && module.exports) {
  module.exports = (typeof self !== "undefined" ? self : globalThis).DmgDsp;
}
