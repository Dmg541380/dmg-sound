package com.dmg.sound;
import androidx.media3.common.C;
import java.util.*;
public class TpDiag { public static void main(String[] a) throws Exception { int FS=44100;
  float[] x=new float[2*FS*4]; Random rnd=new Random(3); double[] f={3000,5300,7700,9900,13100}; double[] ph=new double[5]; for(int k=0;k<5;k++) ph[k]=rnd.nextDouble()*6.28;
  for(int i=0;i<FS*4;i++){ double v=0; for(int k=0;k<5;k++) v+=0.5*Math.sin(2*Math.PI*f[k]*i/FS+ph[k]); x[2*i]=(float)v; x[2*i+1]=(float)v; }
  LookaheadLimiter L=new LookaheadLimiter(FS,24.0,220.0); L.truePeak=true; float c=(float)Math.pow(10,-1.5/20); float[] y=new float[x.length];
  for(int i=0;i<FS*4;i++){ L.process(x[2*i],x[2*i+1],c); y[2*i]=L.outL; y[2*i+1]=L.outR; }
  System.out.printf("limitador solo: TP salida %.2f dBTP (techo -1.50), pico muestra %.2f%n", AuditTest.db(DspLab.truePeak(y,2*2*FS)), AuditTest.db(AuditTest.peak(y,2*2*FS)));
  // ganancia sola: ¿cuánto varía la ganancia dentro de la ventana?
  LookaheadLimiter L2=new LookaheadLimiter(FS,5.0,150.0); L2.truePeak=true;
  for(int i=0;i<FS*4;i++){ L2.process(x[2*i],x[2*i+1],c); y[2*i]=L2.outL; y[2*i+1]=L2.outR; }
  System.out.printf("limitador HI-FI (5 ms): TP salida %.2f dBTP%n", AuditTest.db(DspLab.truePeak(y,2*2*FS)));
  // cadena POWER por defecto sin y con cada etapa
  DspLab.CFGS[0].apply(); DmgAudioProcessor p=AuditTest.proc(FS,2,C.ENCODING_PCM_FLOAT); float[] z=AuditTest.run(p,x,2,C.ENCODING_PCM_FLOAT,1024);
  System.out.printf("POWER por defecto: TP %.2f dBTP%n", AuditTest.db(DspLab.truePeak(z,2*2*FS)));
}}
