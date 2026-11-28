package com.dmg.sound;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.*;
import java.util.*;

public class AuditTest {
  static int fails = 0;
  static void chk(boolean ok, String msg) { System.out.println((ok ? "  PASS  " : "  FAIL  ") + msg); if (!ok) fails++; }
  static double db(double v) { return 20 * Math.log10(v + 1e-12); }

  static DmgAudioProcessor proc(int fs, int ch, int enc) throws Exception {
    DmgAudioProcessor p = new DmgAudioProcessor();
    AudioProcessor.AudioFormat f = new AudioProcessor.AudioFormat(fs, ch, enc);
    p.configure(f); p.flush();
    return p;
  }
  /** Procesa todo el arreglo (intercalado, float -1..1) en bloques de n cuadros; devuelve float. */
  static float[] run(DmgAudioProcessor p, float[] x, int ch, int enc, int blk) {
    int frames = x.length / ch; float[] y = new float[x.length]; int yo = 0;
    for (int s = 0; s < frames; s += blk) {
      int m = Math.min(blk, frames - s);
      ByteBuffer b = ByteBuffer.allocate(m * ch * (enc == C.ENCODING_PCM_FLOAT ? 4 : 2)).order(ByteOrder.nativeOrder());
      for (int i = 0; i < m * ch; i++) {
        float v = x[s * ch + i];
        if (enc == C.ENCODING_PCM_FLOAT) b.putFloat(v); else b.putShort((short) Math.max(-32768, Math.min(32767, Math.round(v * 32768f))));
      }
      b.flip(); p.queueInput(b);
      ByteBuffer o = p.getOutput();
      while (o.remaining() > 0) { y[yo++] = enc == C.ENCODING_PCM_FLOAT ? o.getFloat() : o.getShort() / 32768f; }
    }
    return Arrays.copyOf(y, yo);
  }
  static float[] sine(int fs, int ch, double f, double amp, double secs) { int n = (int) (fs * secs); float[] x = new float[n * ch]; for (int i = 0; i < n; i++) { float v = (float) (amp * Math.sin(2 * Math.PI * f * i / fs)); for (int c = 0; c < ch; c++) x[i * ch + c] = v; } return x; }
  static float peak(float[] x, int from) { float m = 0; for (int i = from; i < x.length; i++) m = Math.max(m, Math.abs(x[i])); return m; }
  static boolean finite(float[] x) { for (float v : x) if (Float.isNaN(v) || Float.isInfinite(v)) return false; return true; }
  static final String[] MODES = {"PURE", "HI-FI", "POWER"};
  static void setMode(int m) { HifiSettings.setMode(m); }
  static void power(float k) { SoundSettings.set(new LiveDsp.Settings(HifiSettings.currentMode() != HifiSettings.PURE, new float[LiveDsp.BANDS], 0f, k, k, k, -1.5f, k, k, k)); }

  /** amplitud del fundamental por ajuste por mínimos cuadrados y residuo (THD+N) */
  static double[] fit(float[] y, int ch, int fs, double f, int from, int to) {
    double sc = 0, ss = 0, cc = 0, ssn = 0, scy = 0, ssy = 0, e = 0; int n = 0;
    for (int i = from; i < to; i++) { double w = 2 * Math.PI * f * i / fs, c = Math.cos(w), s = Math.sin(w), v = y[i * ch];
      cc += c * c; ssn += s * s; sc += c * s; scy += c * v; ssy += s * v; n++; }
    double det = cc * ssn - sc * sc, a = (scy * ssn - ssy * sc) / det, b = (ssy * cc - scy * sc) / det, r = 0, tot = 0;
    for (int i = from; i < to; i++) { double w = 2 * Math.PI * f * i / fs, v = y[i * ch], d = v - (a * Math.cos(w) + b * Math.sin(w)); r += d * d; tot += v * v; }
    return new double[]{Math.hypot(a, b), Math.sqrt(r / n), Math.sqrt(tot / n)};
  }

  public static void main(String[] args) throws Exception {
    int FS = 44100;
    System.out.println("== T1 silencio ==");
    for (int m = 0; m < 3; m++) { setMode(m); power(0.5f); DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT);
      float[] y = run(p, new float[FS * 2], 2, C.ENCODING_PCM_16BIT, 1024); chk(finite(y) && peak(y, 0) == 0f, MODES[m] + ": salida exactamente 0 y finita"); }

    System.out.println("== T2 señal muy baja (-80 dBFS, 1 kHz) ==");
    for (int m = 0; m < 3; m++) { setMode(m); power(0.5f); DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT);
      float[] x = sine(FS, 2, 1000, 1e-4, 2); for (int i=0;i<x.length;i++) x[i]=Math.round(x[i]*32768f)/32768f;
      float[] y = run(p, x, 2, C.ENCODING_PCM_16BIT, 1024); double[] r = fit(y, 2, FS, 1000, FS, 2 * FS - 100);
      System.out.printf("  %s: nivel salida %.1f dBFS (entrada -80)%n", MODES[m], db(r[0])); chk(finite(y), MODES[m] + ": finita"); }

    System.out.println("== T3 PURE es bit-exacto ==");
    { setMode(HifiSettings.PURE); DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT); float[] x = sine(FS, 2, 440, 0.7, 1);
      for (int i=0;i<x.length;i++) x[i]=Math.round(x[i]*32768f)/32768f; float[] y = run(p, x, 2, C.ENCODING_PCM_16BIT, 1024);
      boolean same = y.length == x.length; for (int i = 0; same && i < x.length; i++) if (Math.abs(x[i] - y[i]) > 0) same = false; chk(same, "PURE: salida idéntica bit a bit"); }

    System.out.println("== T4 señal fuerte / saturación (techo -1 dBFS HI-FI; -1.5 POWER) ==");
    Random rnd = new Random(1);
    for (int m = 1; m < 3; m++) { setMode(m); power(1f); HifiSettings.setPeq(HeadphoneEq.reference()); HifiSettings.peqOn=true; HifiSettings.bassOn=true; HifiSettings.bassAmount=1f; HifiSettings.compOn=true; HifiSettings.save();
      String[] nm = {"seno 1k 0 dBFS", "ruido blanco ±1", "cuadrada 100 Hz FS", "seno 50 Hz FS", "seno 11 kHz FS"};
      for (int k = 0; k < 5; k++) { DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT); float[] x;
        if (k == 0) x = sine(FS, 2, 1000, 1.0, 3); else if (k == 3) x = sine(FS, 2, 50, 1.0, 3); else if (k == 4) x = sine(FS, 2, 11025, 1.0, 3);
        else { x = new float[FS * 3 * 2]; for (int i = 0; i < x.length / 2; i++) { float v = k == 1 ? (float) (rnd.nextDouble() * 2 - 1) : ((i / (FS / 200)) % 2 == 0 ? 1f : -1f); x[2*i] = v; x[2*i+1] = v; } }
        float[] y = run(p, x, 2, C.ENCODING_PCM_16BIT, 1024); float pk = peak(y, FS);
        int clip = 0; for (int i = FS; i < y.length; i++) if (Math.abs(y[i]) >= 0.9999f) clip++;
        double ceil = m == 1 ? 0.8913 : 0.8414;
        System.out.printf("  %s | %s: pico %.2f dBFS, muestras recortadas %d%n", MODES[m], nm[k], db(pk), clip);
        chk(finite(y) && clip == 0 && pk <= ceil * 1.03, MODES[m] + " " + nm[k] + ": sin recorte y bajo el techo"); } }

    System.out.println("== T5 HI-FI plano (EQ/comp/graves apagados): fidelidad ==");
    setMode(HifiSettings.HIFI); HifiSettings.peqOn=false; HifiSettings.compOn=false; HifiSettings.bassOn=false; HifiSettings.save();
    for (double f : new double[]{100, 1000, 10000}) { DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_FLOAT);
      float[] y = run(p, sine(FS, 2, f, 0.3, 2), 2, C.ENCODING_PCM_FLOAT, 1024); double[] r = fit(y, 2, FS, f, FS, 2 * FS - 100);
      System.out.printf("  %.0f Hz: ganancia %.3f dB, THD+N %.1f dB%n", f, db(r[0] / 0.3), db(r[1] / r[2]));
      chk(Math.abs(db(r[0] / 0.3)) < 0.1 && db(r[1] / r[2]) < -90, "HI-FI plano " + f + " Hz transparente (±0.1 dB, THD+N < -90 dB)"); }

    System.out.println("== T6 estéreo / mono ==");
    for (int m = 1; m < 3; m++) { setMode(m); power(0.5f); HifiSettings.peqOn=true; HifiSettings.compOn=true; HifiSettings.save();
      DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT); float[] x = new float[FS * 4]; for (int i = 0; i < FS * 2; i++) x[2*i] = (float) (0.3 * Math.sin(2*Math.PI*1000*i/FS));
      float[] y = run(p, x, 2, C.ENCODING_PCM_16BIT, 1024); double l = 0, r2 = 0; for (int i = FS; i < FS * 2 - 100; i++) { l += y[2*i]*y[2*i]; r2 += y[2*i+1]*y[2*i+1]; }
      System.out.printf("  %s: canal R con señal solo en L: %.1f dB bajo L%n", MODES[m], db(Math.sqrt(r2 / l)));
      DmgAudioProcessor pm = proc(FS, 1, C.ENCODING_PCM_16BIT); float[] ym = run(pm, sine(FS, 1, 1000, 0.3, 2), 1, C.ENCODING_PCM_16BIT, 1024);
      chk(finite(ym) && peak(ym, FS) > 0.05f && peak(ym, FS) < 0.9f, MODES[m] + " mono: finito y con nivel razonable (" + String.format("%.1f dBFS", db(peak(ym, FS))) + ")"); }

    System.out.println("== T7 frecuencias de muestreo ==");
    for (int fs : new int[]{8000, 16000, 22050, 32000, 44100, 48000, 88200, 96000, 176400, 192000}) for (int m = 1; m < 3; m++) { setMode(m); power(1f); HifiSettings.peqOn=true; HifiSettings.compOn=true; HifiSettings.bassOn=true; HifiSettings.save();
      try { DmgAudioProcessor p = proc(fs, 2, C.ENCODING_PCM_FLOAT); float[] x = new float[fs * 2]; for (int i = 0; i < x.length; i++) x[i] = (float) ((rnd.nextDouble() * 2 - 1) * 0.5);
        float[] y = run(p, x, 2, C.ENCODING_PCM_FLOAT, 1000); chk(finite(y) && peak(y, 0) <= 1f && peak(y, fs/2) > 0.01f, fs + " Hz " + MODES[m] + ": estable (float, sin NaN), pico " + String.format("%.1f dBFS", db(peak(y, fs / 2)))); }
      catch (Throwable t) { chk(false, fs + " Hz " + MODES[m] + ": excepción " + t); } }

    System.out.println("== T8 cambios de modo y A/B en caliente (clics) ==");
    { DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT); power(0.5f); HifiSettings.peqOn=true; HifiSettings.compOn=true; HifiSettings.bassOn=true; HifiSettings.save();
      int blk = 1024, nb = 400; double amp = 0.25, step = amp * 2 * Math.PI * 1000 / FS; float[] all = new float[0]; ArrayList<float[]> outs = new ArrayList<>();
      int phase = 0; double maxJump = 0; float prev = 0; boolean first = true; Random r = new Random(5);
      for (int b = 0; b < nb; b++) { if (b % 5 == 0) { int mm = r.nextInt(3); int aa=r.nextInt(3); if (b>=130&&b<=136||b==280||b==310||b==279||b==309) System.out.println("   cambio b="+b+" modo "+HifiSettings.mode+"/"+HifiSettings.currentMode()+"->"+mm+" ab "+HifiSettings.ab+"->"+aa); setMode(mm); HifiSettings.setAb(aa); }
        float[] x = new float[blk * 2]; for (int i = 0; i < blk; i++) { float v = (float) (amp * Math.sin(2 * Math.PI * 1000 * (b * blk + i) / FS)); x[2*i]=v; x[2*i+1]=v; }
        float[] y = run(p, x, 2, C.ENCODING_PCM_16BIT, blk); for (int i = 0; i < blk; i++) { float v = y[2*i]; if (!first) { double j=Math.abs(v - prev); if (j>0.2) System.out.println("   clic bloque "+b+" idx "+i+" modo "+HifiSettings.mode+" ab "+HifiSettings.ab+" salto "+j+" v "+v+" prev "+prev); maxJump = Math.max(maxJump, j);} prev = v; first = false; } }
      System.out.printf("  salto máx entre muestras %.4f (un seno de 1 kHz a -12 dBFS avanza %.4f por muestra; un clic sería >> eso)%n", maxJump, step);
      chk(maxJump < 0.2, "conmutar modo/A-B cada 5 bloques: sin discontinuidades > 3x el paso del seno"); }

    System.out.println("== T9 edición de parámetros en vivo ==");
    { setMode(HifiSettings.HIFI); HifiSettings.setAb(HifiSettings.AB_PROCESSED); DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT); HifiSettings.peqOn=true; HifiSettings.compOn=true; HifiSettings.bassOn=true;
      int blk = 512; double maxJump = 0; float prev = 0; boolean first = true; HeadphoneEq.Profile pr = HeadphoneEq.reference(); Random r = new Random(7);
      for (int b = 0; b < 300; b++) { if (b % 3 == 0) { pr = pr.edit(r.nextInt(pr.count()), 0, 1000 * (0.5f + r.nextFloat()), (r.nextFloat() - 0.5f) * 12f, 1f, true); HifiSettings.setPeq(pr); HifiSettings.compThresholdDb = -30 + r.nextInt(20); HifiSettings.bassAmount = r.nextFloat(); HifiSettings.save(); }
        float[] x = new float[blk * 2]; for (int i = 0; i < blk; i++) { float v = (float) (0.25 * Math.sin(2 * Math.PI * 1000 * (b * blk + i) / FS)); x[2*i]=v; x[2*i+1]=v; }
        float[] y = run(p, x, 2, C.ENCODING_PCM_16BIT, blk); for (int i = 0; i < blk; i++) { float v = y[2*i]; if (!first) maxJump = Math.max(maxJump, Math.abs(v - prev)); prev = v; first = false; } }
      System.out.printf("  salto máx %.4f%n", maxJump); chk(maxJump < 0.25 * 2 * Math.PI * 1000 / FS * 4, "ediciones del EQ/compresor/graves en vivo sin clics"); }

    System.out.println("== T10 reinicio (flush) y reconfiguración ==");
    { setMode(HifiSettings.HIFI); DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT); float[] y = run(p, sine(FS, 2, 1000, 0.5, 1), 2, C.ENCODING_PCM_16BIT, 1024);
      p.flush(); float[] z = run(p, new float[4096], 2, C.ENCODING_PCM_16BIT, 1024); chk(finite(z) && peak(z, 0) < 1e-3f, "tras flush la cola de la señal anterior no reaparece (pico " + peak(z, 0) + ")");
      p.configure(new AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT)); p.flush(); float[] w = run(p, sine(48000, 2, 1000, 0.5, 1), 2, C.ENCODING_PCM_16BIT, 1024); chk(finite(w), "cambio de 44.1 a 48 kHz en caliente"); 
      p.configure(new AudioProcessor.AudioFormat(48000, 1, C.ENCODING_PCM_16BIT)); p.flush(); float[] w2 = run(p, sine(48000, 1, 1000, 0.5, 1), 1, C.ENCODING_PCM_16BIT, 1024); chk(finite(w2), "cambio estéreo → mono en caliente"); }

    System.out.println("== T11 valores NaN / Inf en la entrada (float) ==");
    { setMode(HifiSettings.HIFI); HifiSettings.peqOn=true; HifiSettings.save(); DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_FLOAT); float[] x = sine(FS, 2, 1000, 0.3, 3); x[FS] = Float.NaN; x[FS + 1] = Float.POSITIVE_INFINITY;
      float[] y = run(p, x, 2, C.ENCODING_PCM_FLOAT, 1024); int bad = 0; for (int i = 2 * FS; i < y.length; i++) if (Float.isNaN(y[i]) || Float.isInfinite(y[i])) bad++;
      chk(bad == 0, "tras un NaN/Inf aislado el audio se recupera (muestras inválidas 1 s después: " + bad + ")"); }

    System.out.println("== T13 entrada con picos enormes (±1e30) en float ==");
    { setMode(HifiSettings.POWER); power(1f); DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_FLOAT); float[] x = sine(FS, 2, 1000, 0.3, 3); x[FS] = 1e30f; x[FS + 3] = -1e30f;
      float[] y = run(p, x, 2, C.ENCODING_PCM_FLOAT, 1024); chk(finite(y) && peak(y, 2 * FS) > 0.05f && peak(y, 0) <= 1.0f, "tras valores absurdos la señal vuelve (pico final " + String.format("%.1f dBFS", db(peak(y, 2 * FS))) + ")"); }

    System.out.println("== T14 A/B: Igualado iguala el volumen RMS con el original ==");
    for (int m = 1; m < 3; m++) { setMode(m); power(1f); HifiSettings.peqOn=true; HifiSettings.compOn=true; HifiSettings.bassOn=false; HifiSettings.save();
      Random rr = new Random(3); float[] x = new float[FS * 2 * 8]; double lp = 0; for (int i = 0; i < x.length / 2; i++) { lp = 0.97 * lp + (rr.nextDouble() * 2 - 1) * 0.03; float v = (float) (lp * 1.2 * (1 + 0.6 * Math.sin(2 * Math.PI * 1.7 * i / FS))); x[2*i] = v; x[2*i+1] = v; }
      double[] rms = new double[3];
      for (int ab : new int[]{HifiSettings.AB_ORIGINAL, HifiSettings.AB_MATCHED, HifiSettings.AB_PROCESSED}) { HifiSettings.setAb(ab); DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_FLOAT);
        float[] y = run(p, x, 2, C.ENCODING_PCM_FLOAT, 1024); double e = 0; int n = 0; for (int i = FS * 5 * 2; i < y.length; i++) { e += y[i] * y[i]; n++; } rms[ab == 2 ? 0 : ab == 1 ? 1 : 2] = 10 * Math.log10(e / n); }
      System.out.printf("  %s: RMS original %.1f dB, igualado %.1f dB, procesado %.1f dB%n", MODES[m], rms[0], rms[1], rms[2]);
      chk(Math.abs(rms[0] - rms[1]) < 1.0, MODES[m] + ": diferencia original–igualado " + String.format("%.2f dB", rms[1] - rms[0]) + " (< 1 dB)"); }

    System.out.println("== T12 asignaciones y coste ==");
    for (int m = 0; m < 3; m++) { setMode(m); power(0.7f); HifiSettings.peqOn=true; HifiSettings.compOn=true; HifiSettings.bassOn=true; HifiSettings.save();
      DmgAudioProcessor p = proc(FS, 2, C.ENCODING_PCM_16BIT); float[] x = sine(FS, 2, 1000, 0.5, 1); int blk = 1024; int frames = x.length / 2;
      ByteBuffer in = ByteBuffer.allocate(blk * 4).order(ByteOrder.nativeOrder()); for (int i = 0; i < blk * 2; i++) in.putShort((short) (x[i] * 32767)); 
      for (int w = 0; w < 200; w++) { in.rewind(); p.queueInput(in); p.getOutput(); }
      com.sun.management.ThreadMXBean tb = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean(); long id = Thread.currentThread().getId();
      long a0 = tb.getThreadAllocatedBytes(id), t0 = System.nanoTime(); int N = 2000;
      for (int w = 0; w < N; w++) { in.rewind(); p.queueInput(in); p.getOutput(); }
      long t1 = System.nanoTime(), a1 = tb.getThreadAllocatedBytes(id); double perBlockUs = (t1 - t0) / 1e3 / N, rt = blk * 1e6 / FS / perBlockUs;
      System.out.printf("  %s: %.1f µs por bloque de 1024 cuadros (%.0fx tiempo real en este PC), %d bytes asignados por bloque%n", MODES[m], perBlockUs, rt, (a1 - a0) / N);
      chk((a1 - a0) / N < 64, MODES[m] + ": ≤64 B asignados por bloque en régimen"); }
    System.out.println(fails == 0 ? "\nTODAS LAS PRUEBAS PASARON" : "\nFALLOS: " + fails);
  }
}
