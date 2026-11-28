package com.dmg.sound;

import androidx.media3.common.C;
import java.util.*;

/** Laboratorio de medidas objetivas del DSP (PC, no Android). Todas las señales son sintéticas. */
public class DspLab {
  static final int FS = 44100;

  interface Cfg { void apply(); }
  static final String[] NAMES = {"POWER por defecto", "POWER 100 %", "HI-FI por defecto", "HI-FI + compresor"};
  static final Cfg[] CFGS = {
    () -> { AuditTest.setMode(2); SoundSettings.set(new LiveDsp.Settings(true, SoundSettings.DEFAULT_EQ.clone(), 0f, 0f, 0f, 0f, -1.5f, 0.5f, 0.4f, 0.4f)); },
    () -> { AuditTest.setMode(2); AuditTest.power(1f); },
    () -> { AuditTest.setMode(1); HifiSettings.peqOn = true; HifiSettings.compOn = false; HifiSettings.bassOn = false; HifiSettings.save(); },
    () -> { AuditTest.setMode(1); HifiSettings.peqOn = true; HifiSettings.compOn = true; HifiSettings.bassOn = false; HifiSettings.save(); },
  };

  static float[] proc(int cfg, float[] x) throws Exception {
    CFGS[cfg].apply();
    DmgAudioProcessor p = AuditTest.proc(FS, 2, C.ENCODING_PCM_FLOAT);
    return AuditTest.run(p, x, 2, C.ENCODING_PCM_FLOAT, 1024);
  }

  static double amp(float[] y, double f, int from, int to) { return AuditTest.fit(y, 2, FS, f, from, to)[0]; }

  /** canal izquierdo de una señal estéreo intercalada */
  static float[] left(float[] x) { float[] l = new float[x.length / 2]; for (int i = 0; i < l.length; i++) l[i] = x[2 * i]; return l; }

  /** pico real (true peak) por sobremuestreo 8x con sinc de 64 taps con ventana de Kaiser */
  static double truePeak(float[] y, int from) {
    int OS = 8, H = 32; double m = 0;
    float[] l = left(y);
    double[][] k = new double[OS][2 * H];
    for (int p = 0; p < OS; p++) for (int j = 0; j < 2 * H; j++) {
      double d = j - H + 1 - p / (double) OS;
      double s = Math.abs(d) < 1e-12 ? 1 : Math.sin(Math.PI * d) / (Math.PI * d);
      double u = d / (H + 1); double w = u * u >= 1 ? 0 : bessel(9 * Math.sqrt(1 - u * u)) / bessel(9);
      k[p][j] = s * w;
    }
    for (int i = from / 2 + H; i < l.length - H; i++) for (int p = 0; p < OS; p++) {
      double acc = 0; for (int j = 0; j < 2 * H; j++) acc += k[p][j] * l[i - H + 1 + j];
      m = Math.max(m, Math.abs(acc));
    }
    return m;
  }
  public static double[] env(float[] y, int s0, int W) { int n = (FS / 2) / (W / 2) - 2; double[] e = new double[n]; for (int k = 0; k < n; k++) e[k] = amp(y, 55, s0 + k * W / 2, s0 + k * W / 2 + W); return e; }
  public static int argmax(double[] e) { int m = 0; for (int i = 1; i < e.length; i++) if (e[i] > e[m]) m = i; return m; }
  static double bessel(double x) { double s = 1, t = 1, q = x * x / 4; for (int i = 1; i < 50; i++) { t *= q / (i * i); s += t; } return s; }

  static void pumpOnly(String label) throws Exception {
    int n = FS * 8; float[] x = new float[2 * n];
    for (int i = 0; i < n; i++) { double t = i / (double) FS; double ph = t % 0.6; double env = ph < 0.3 ? Math.min(1, Math.min(ph, 0.3 - ph) / 0.005) : 0;
      float v = (float) (0.063 * Math.sin(2 * Math.PI * 1000 * t) + 0.398 * env * Math.sin(2 * Math.PI * 50 * t)); x[2 * i] = v; x[2 * i + 1] = v; }
    DmgAudioProcessor p = AuditTest.proc(FS, 2, C.ENCODING_PCM_FLOAT); float[] y = AuditTest.run(p, x, 2, C.ENCODING_PCM_FLOAT, 1024);
    int w = (int) (FS * 0.04); double on = 0, off = 0; int non = 0, noff = 0;
    for (int s = 4 * FS; s + w < n; s += w / 2) { double l = AuditTest.db(amp(y, 1000, s, s + w)); double ph = (s / (double) FS) % 0.6;
      if (ph > 0.05 && ph < 0.25) { on += l; non++; } else if (ph > 0.35 && ph < 0.55) { off += l; noff++; } }
    System.out.printf(Locale.US, "  %-48s voz con bombo vs sin bombo %+.2f dB · GR limitador final %.1f dB%n", label, on / non - off / noff, Meters.limGrDb);
  }

  static boolean hasRoute() { try { Class.forName("com.dmg.sound.OutputRoute"); return true; } catch (Throwable e) { return false; } }
  static void setRoute(int r) { try { Class.forName("com.dmg.sound.OutputRoute").getDeclaredField("route").setInt(null, r); } catch (Throwable e) { } }

  public static void main(String[] a) throws Exception {
    if (hasRoute()) setRoute(2);   // por defecto: audífonos (como en el uso real de Diego)
    if (a.length > 0 && a[0].equals("xover")) {
      // planitud del cruce: PremiumChain solo con "width" (L=R: el lateral es 0) → la señal atraviesa solo el cruce
      PremiumChain pc = new PremiumChain(FS, true); pc.configure(0f, 0f, 0f, 0.5f);
      double worst = 0; StringBuilder sb = new StringBuilder();
      for (double f : new double[]{40, 60, 100, 130, 150, 180, 250, 500, 1000, 2000, 2500, 2800, 3200, 5000, 10000, 16000}) {
        PremiumChain p = new PremiumChain(FS, true); p.configure(0f, 0f, 0f, 0.5f);
        int n = FS * 2; float[] y = new float[2 * n];
        for (int i = 0; i < n; i++) { float v = (float) (0.1 * Math.sin(2 * Math.PI * f * i / FS)); p.process(v, v); y[2 * i] = p.outL; y[2 * i + 1] = p.outR; }
        double g = AuditTest.db(amp(y, f, FS, 2 * FS - 2000) / 0.1); worst = Math.max(worst, Math.abs(g)); sb.append(String.format(Locale.US, " %.0f:%+.2f", f, g));
      }
      System.out.println("Cruce (suma de bandas, dB):" + sb + String.format(Locale.US, "  → desviación máx %.2f dB", worst));
      // fuga del bombo de 50 Hz a la banda de medios: ver M2
      return;
    }
    if (a.length > 0 && a[0].equals("route")) {
      int[] rs = {2, 1}; String[] rn = {"audífonos", "altavoz"};
      for (int c = 0; c < 2; c++) for (int k = 0; k < 2; k++) {
        setRoute(rs[k]);
        // 1) mezcla con mucho grave continuo: 50 Hz -8 dBFS + 1 kHz -24 dBFS
        int n = FS * 6; float[] x = new float[2 * n];
        for (int i = 0; i < n; i++) { double t = i / (double) FS; float v = (float) (0.398 * Math.sin(2 * Math.PI * 50 * t) + 0.063 * Math.sin(2 * Math.PI * 1000 * t)); x[2 * i] = v; x[2 * i + 1] = v; }
        float[] y = proc(c, x);
        double v1k = AuditTest.db(amp(y, 1000, 4 * FS, 6 * FS - 400)), v50 = AuditTest.db(amp(y, 50, 4 * FS, 6 * FS - 400));
        float gr = Meters.limGrDb;
        // 2) THD de un grave de 60 Hz a -12 dBFS (armónicos 2-10)
        float[] s = AuditTest.sine(FS, 2, 60, 0.25, 6); float[] ys = proc(c, s);
        double[] r = AuditTest.fit(ys, 2, FS, 60, 4 * FS, 6 * FS - 300); double h2 = 0, h23 = 0;
        for (int h = 2; h <= 10; h++) { double ah = amp(ys, 60 * h, 4 * FS, 6 * FS - 300); h2 += ah * ah; }
        System.out.printf(Locale.US, "%-18s %-10s 1 kHz con grave fuerte %+.1f dB · 50 Hz a la salida %+.1f dB · GR limitador %.1f dB · THD 60 Hz %.1f dB (2.º y 3.er armónico incluidos)%n",
            NAMES[c], rn[k], v1k + 24, v50 + 8, gr, AuditTest.db(Math.sqrt(h2) / r[0]));
      }
      setRoute(2);
      return;
    }
    if (a.length > 0 && a[0].equals("pumpdiag")) {
      AuditTest.setMode(2);
      float[][] v = {{1,1,1,1,1,1},{0,1,1,1,1,1},{1,0,1,1,1,1},{1,1,0,1,1,1},{1,1,1,0,1,1},{1,1,1,1,0,1},{1,1,1,1,1,0},{0,0,0,1,1,1},{1,1,1,0,0,0}};
      String[] n = {"boost","bass","spatial","power","deep","immersive"};
      for (float[] c : v) { StringBuilder sb = new StringBuilder(); for (int i = 0; i < 6; i++) if (c[i] == 0) sb.append(n[i]).append("=0 ");
        SoundSettings.set(new LiveDsp.Settings(true, new float[LiveDsp.BANDS], 0f, c[0], c[1], c[2], -1.5f, c[3], c[4], c[5]));
        pumpOnly(sb.length() == 0 ? "todo al 100 %" : sb.toString()); }
      return;
    }
    String only = a.length > 0 ? a[0] : "all";
    double[] fr = {20, 31.5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600, 2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000};
    for (int c = 0; c < CFGS.length; c++) {
      System.out.println("\n===== " + NAMES[c] + " =====");
      if (only.equals("all") || only.contains("fr")) {
        // M1 respuesta en frecuencia a -30 dBFS (régimen estable, normalizada a 1 kHz)
        double[] g = new double[fr.length]; double g1k = 0;
        for (int i = 0; i < fr.length; i++) {
          float[] x = AuditTest.sine(FS, 2, fr[i], 0.0316, 4);
          float[] y = proc(c, x);
          g[i] = AuditTest.db(amp(y, fr[i], 3 * FS, 4 * FS - 400) / 0.0316);
          if (fr[i] == 1000) g1k = g[i];
        }
        StringBuilder sb = new StringBuilder("M1 respuesta (dB rel. 1 kHz):");
        for (int i = 0; i < fr.length; i++) sb.append(String.format(Locale.US, " %s:%+.1f", fr[i] >= 1000 ? (fr[i] / 1000) + "k" : String.valueOf((int) fr[i]), g[i] - g1k));
        System.out.println(sb);
        System.out.printf(Locale.US, "   ganancia absoluta a 1 kHz: %+.1f dB%n", g1k);
      }
      if (only.equals("all") || only.contains("pump")) {
        // M2 pumping: voz-tono 1 kHz -24 dBFS + bombo 50 Hz -8 dBFS (300 ms sí / 300 ms no)
        int n = FS * 8; float[] x = new float[2 * n];
        for (int i = 0; i < n; i++) {
          double t = i / (double) FS; double ph = t % 0.6; double env = ph < 0.3 ? Math.min(1, Math.min(ph, 0.3 - ph) / 0.005) : 0;
          float v = (float) (0.063 * Math.sin(2 * Math.PI * 1000 * t) + 0.398 * env * Math.sin(2 * Math.PI * 50 * t));
          x[2 * i] = v; x[2 * i + 1] = v;
        }
        float[] y = proc(c, x);
        int w = (int) (FS * 0.04); double mx = -1e9, mn = 1e9, on = 0, off = 0; int non = 0, noff = 0;
        for (int s = 4 * FS; s + w < n; s += w / 2) {
          double l = AuditTest.db(amp(y, 1000, s, s + w));
          double ph = (s / (double) FS) % 0.6;
          if (ph > 0.05 && ph < 0.25) { on += l; non++; } else if (ph > 0.35 && ph < 0.55) { off += l; noff++; }
          mx = Math.max(mx, l); mn = Math.min(mn, l);
        }
        System.out.printf(Locale.US, "M2 pumping de la voz (1 kHz) con bombo de 50 Hz: oscilación %.2f dB · con bombo vs sin bombo %+.2f dB%n", mx - mn, on / non - off / noff);
      }
      if (only.equals("all") || only.contains("imd")) {
        // M3 IMD SMPTE 60 Hz + 7 kHz (4:1)
        float[] x = new float[2 * FS * 6];
        for (int i = 0; i < FS * 6; i++) { float v = (float) (0.316 * Math.sin(2 * Math.PI * 60 * i / FS) + 0.079 * Math.sin(2 * Math.PI * 7000 * i / FS)); x[2 * i] = v; x[2 * i + 1] = v; }
        float[] y = proc(c, x);
        int from = 4 * FS, to = 6 * FS - 400;
        double a7 = amp(y, 7000, from, to), sb = 0;
        for (int k = 1; k <= 3; k++) { double p = amp(y, 7000 + 60 * k, from, to), q = amp(y, 7000 - 60 * k, from, to); sb += p * p + q * q; }
        System.out.printf(Locale.US, "M3 IMD SMPTE (60 Hz + 7 kHz): %.1f dB (%.3f %%)%n", AuditTest.db(Math.sqrt(sb) / a7), 100 * Math.sqrt(sb) / a7);
      }
      if (only.equals("all") || only.contains("tp")) {
        // M4 true peak: (a) 11025 Hz a 45° muy alto, (b) multitono brillante muy alto
        float[] x = new float[2 * FS * 4];
        for (int i = 0; i < FS * 4; i++) { float v = (float) (1.4 * Math.sin(2 * Math.PI * 11025 * i / FS + Math.PI / 4)); x[2 * i] = v; x[2 * i + 1] = v; }
        double tpa = truePeak(proc(c, x), 2 * 2 * FS);
        Random rnd = new Random(3); double[] f = {3000, 5300, 7700, 9900, 13100}; double[] ph = new double[5]; for (int k = 0; k < 5; k++) ph[k] = rnd.nextDouble() * 6.28;
        for (int i = 0; i < FS * 4; i++) { double v = 0; for (int k = 0; k < 5; k++) v += 0.5 * Math.sin(2 * Math.PI * f[k] * i / FS + ph[k]); x[2 * i] = (float) v; x[2 * i + 1] = (float) v; }
        float[] yb = proc(c, x);
        double tpb = truePeak(yb, 2 * 2 * FS), spb = AuditTest.peak(yb, 2 * 2 * FS);
        System.out.printf(Locale.US, "M4 true peak (techo -1.5): 11 kHz a 45° %.2f dBTP · multitono %.2f dBTP (pico de muestra %.2f dBFS)%n", AuditTest.db(tpa), AuditTest.db(tpb), AuditTest.db(spb));
      }
      if (only.equals("all") || only.contains("kick")) {
        // M5 firmeza del grave: bombo 55 Hz con caída exponencial (150 ms) cada 500 ms a -6 dBFS
        int n = FS * 8; float[] x = new float[2 * n];
        for (int i = 0; i < n; i++) { double t = (i / (double) FS) % 0.5; float v = (float) (0.5 * Math.exp(-t / 0.15) * Math.sin(2 * Math.PI * 55 * t)); x[2 * i] = v; x[2 * i + 1] = v; }
        float[] y = proc(c, x);
        // envolvente en ventanas de 1 ciclo (18 ms) alineada al máximo de cada golpe (la latencia varía por modo)
        double ai = 0, ti = 0, ao = 0, to = 0; int nk = 0; int W = (int) (0.018 * FS);
        for (int b = 4; b < 15; b++) {
          int s0 = b * FS / 2;
          double[] ex = env(x, s0, W), ey = env(y, s0, W);
          int px = argmax(ex), py = argmax(ey);
          int tail = (int) Math.round(0.20 / 0.009);   // 200 ms después del máximo (pasos de 9 ms)
          ai += AuditTest.db(ex[px]); ti += AuditTest.db(ex[Math.min(ex.length - 1, px + tail)]);
          ao += AuditTest.db(ey[py]); to += AuditTest.db(ey[Math.min(ey.length - 1, py + tail)]); nk++;
        }
        System.out.printf(Locale.US, "M5 bombo: caída a 200 ms entrada %.1f dB → salida %.1f dB (cambio %+.1f dB; negativo = grave más blando/largo) · nivel del golpe %+.1f dB%n",
            (ai - ti) / nk, (ao - to) / nk, (ao - to) / nk - (ai - ti) / nk, (ao - ai) / nk);
      }
      if (only.equals("all") || only.contains("cpu")) {
        float[] x = new float[2 * FS * 20]; Random r = new Random(1); for (int i = 0; i < x.length; i++) x[i] = (float) (r.nextGaussian() * 0.1);
        proc(c, Arrays.copyOf(x, 2 * FS));
        long t0 = System.nanoTime(); proc(c, x); double ns = (System.nanoTime() - t0) / (double) (FS * 20);
        System.out.printf(Locale.US, "M6 CPU: %.0f ns por cuadro estéreo (%.2f %% de un núcleo del servidor en tiempo real)%n", ns, ns * FS / 1e7);
      }
    }
  }
}
