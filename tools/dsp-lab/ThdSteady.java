package com.dmg.sound;
import androidx.media3.common.C;
public class ThdSteady {
  static double amp(float[] y,int ch,int fs,double f,int from,int to){ double[] r=AuditTest.fit(y,ch,fs,f,from,to); return r[0]; }
  public static void main(String[] a) throws Exception { int FS=44100; int secs=8;
    String[] names={"HI-FI + graves (30 %)","POWER 50 %","POWER 100 %"};
    for(int c=0;c<3;c++){
      int m = c==0?1:2; float k = c==0?0.5f:(c==1?0.5f:1f);
      AuditTest.setMode(m); AuditTest.power(k); HifiSettings.peqOn=true; HifiSettings.compOn=true; HifiSettings.bassOn=(m==1); HifiSettings.bassAmount=0.3f; HifiSettings.save();
      for(double f: new double[]{60,1000,4000}) for(double am: new double[]{0.1,0.4}){
        DmgAudioProcessor p=AuditTest.proc(FS,2,C.ENCODING_PCM_FLOAT);
        float[] y=AuditTest.run(p,AuditTest.sine(FS,2,f,am,secs),2,C.ENCODING_PCM_FLOAT,1024);
        int from=(secs-2)*FS, to=secs*FS-300;
        double[] r=AuditTest.fit(y,2,FS,f,from,to); double fund=r[0];
        double h2=0; StringBuilder hs=new StringBuilder();
        for(int h=2;h<=10;h++){ double fh=f*h; if(fh>FS*0.45) break; double ah=amp(y,2,FS,fh,from,to); h2+=ah*ah; if(h<=3) hs.append(String.format(" H%d %.0f",h,AuditTest.db(ah/fund))); }
        System.out.printf("%-22s %5.0f Hz %4.0f dBFS: THD (armónicos) %6.1f dB | THD+N %6.1f dB |%s%n",names[c],f,AuditTest.db(am),AuditTest.db(Math.sqrt(h2)/fund),AuditTest.db(r[1]/r[0]),hs);
      }
    }
  }
}
