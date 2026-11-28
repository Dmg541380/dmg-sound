package com.dmg.sound;
import androidx.media3.common.C;
public class KickSweep { public static void main(String[] a) throws Exception { int FS=44100;
  int n=FS*8; float[] x=new float[2*n];
  for(int i=0;i<n;i++){ double t=(i/(double)FS)%0.5; float v=(float)(0.5*Math.exp(-t/0.15)*Math.sin(2*Math.PI*55*t)); x[2*i]=v; x[2*i+1]=v; }
  double[][] combos={{20,320},{30,320},{40,320},{30,500},{40,500},{30,140},{20,200}};
  for(double[] c: combos){ PremiumChain.BASS_ATTACK_MS=c[0]; PremiumChain.BASS_LIM_RELEASE_MS=c[1]; StringBuilder sb=new StringBuilder(String.format("ataque %2.0f ms, liberación %3.0f ms:",c[0],c[1]));
    for(int cfg=0;cfg<2;cfg++){ float[] y=DspLab.proc(cfg,x); double ai=0,ti=0,ao=0,to=0; int W=(int)(0.018*FS);
      for(int b=4;b<15;b++){ int s0=b*FS/2; double[] ex=DspLab.env(x,s0,W), ey=DspLab.env(y,s0,W); int px=DspLab.argmax(ex), py=DspLab.argmax(ey); int tl=22;
        ai+=AuditTest.db(ex[px]); ti+=AuditTest.db(ex[Math.min(ex.length-1,px+tl)]); ao+=AuditTest.db(ey[py]); to+=AuditTest.db(ey[Math.min(ey.length-1,py+tl)]); }
      // THD 60 Hz -12 dBFS
      float[] s=AuditTest.sine(FS,2,60,0.25,6); float[] ys=DspLab.proc(cfg,s); double[] r=AuditTest.fit(ys,2,FS,60,4*FS,6*FS-300); double h=0; for(int k=2;k<=10;k++){ double ah=DspLab.amp(ys,60*k,4*FS,6*FS-300); h+=ah*ah; }
      sb.append(String.format("  %s: bombo %+.1f dB, THD60 %.1f dB", cfg==0?"defecto":"100 %", (ao-to)/11-(ai-ti)/11, AuditTest.db(Math.sqrt(h)/r[0]))); }
    System.out.println(sb); } } }
