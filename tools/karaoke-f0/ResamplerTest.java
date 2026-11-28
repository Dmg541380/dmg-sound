package com.dmg.sound;
import java.util.*;
public class ResamplerTest {
  static int fails=0;
  static void chk(String n, boolean ok, String d){ System.out.println((ok?"OK   ":"FALLA ")+n+"  "+d); if(!ok) fails++; }
  // goertzel amplitud (pico) de la frecuencia f en x
  static double amp(float[] x,int n,double f,double fs){ double w=2*Math.PI*f/fs, c=2*Math.cos(w), s1=0,s2=0; for(int i=0;i<n;i++){ double win=0.5-0.5*Math.cos(2*Math.PI*i/(n-1)); double s=x[i]*win+c*s1-s2; s2=s1; s1=s;} double re=s1-s2*Math.cos(w), im=s2*Math.sin(w); return 2*Math.sqrt(re*re+im*im)/(0.5*n); }
  static double db(double a){ return 20*Math.log10(Math.max(a,1e-12)); }
  static float[][] run(int inR,int outR,float[] l,float[] r,int chunk){
    Resampler rs=new Resampler(inR,outR); int cap=(int)(l.length*(double)outR/inR)+4000; float[] ol=new float[cap], or=new float[cap]; int o=0;
    for(int p=0;p<l.length;p+=chunk){ int n=Math.min(chunk,l.length-p); int k=rs.push(Arrays.copyOfRange(l,p,p+n),Arrays.copyOfRange(r,p,p+n),n); System.arraycopy(rs.outL,0,ol,o,k); System.arraycopy(rs.outR,0,or,o,k); o+=k; }
    int k=rs.finish(); System.arraycopy(rs.outL,0,ol,o,k); System.arraycopy(rs.outR,0,or,o,k); o+=k;
    return new float[][]{Arrays.copyOf(ol,o),Arrays.copyOf(or,o)};
  }
  // interpolación lineal sin filtro: copia del código anterior de AiSeparator.decode
  static float[] legacy(int inR,float[] l,float[] rr){
    double ratio=inR/44100.0, next=0; long idx=0; float pl=0; ArrayList<Float> o=new ArrayList<>();
    float[] out=new float[(int)(l.length/ratio)+10]; int c=0;
    for(int i=0;i<l.length;i++){ float v=l[i]; if(idx==0) pl=v; while(next<=idx){ double fr= idx==0?1.0:next-(idx-1); out[c++]=(float)(pl+(v-pl)*fr); next+=ratio; } pl=v; idx++; }
    return Arrays.copyOf(out,c);
  }
  static float[] sine(double f,double fs,int n,double a){ float[] x=new float[n]; for(int i=0;i<n;i++) x[i]=(float)(a*Math.sin(2*Math.PI*f*i/fs)); return x; }
  public static void main(String[] a){
    // 1. igual frecuencia: paso exacto
    { float[] x=sine(1000,44100,5000,0.5); float[][] y=run(44100,44100,x,x,333); boolean eq=y[0].length==x.length; for(int i=0;i<x.length&&eq;i++) eq=x[i]==y[0][i]; chk("1 44,1k->44,1k exacto",eq,"len "+y[0].length); }
    int[] rates={48000,96000,88200,32000,22050,16000,8000,192000,47999};
    for(int R:rates){
      int n=R*3; float[] x=sine(1000,R,n,0.5); float[][] y=run(R,44100,x,x,4096);
      int m=y[0].length; double expect=n*44100.0/R;
      // medir en el tramo central
      int s0=m/4, len=m/2; float[] mid=Arrays.copyOfRange(y[0],s0,s0+len);
      double a1=amp(mid,len,1000,44100);
      chk("2 longitud "+R,Math.abs(m-expect)<=2,"salida "+m+" esperada "+(int)expect);
      chk("3 ganancia 1 kHz "+R,Math.abs(db(a1)-db(0.5))<0.01,"error "+String.format("%.4f",db(a1)-db(0.5))+" dB");
    }
    // 4. continua
    { float[] x=new float[48000*2]; Arrays.fill(x,0.25f); float[][] y=run(48000,44100,x,x,1000); double mn=9,mx=-9; for(int i=2000;i<y[0].length-2000;i++){mn=Math.min(mn,y[0][i]);mx=Math.max(mx,y[0][i]);} chk("4 DC 48k",Math.abs(mn-0.25)<1e-5&&Math.abs(mx-0.25)<1e-5,"min "+mn+" max "+mx); }
    // 5. aliasing: tono 23 kHz a 48 kHz -> aliasa a 21,1 kHz con lineal
    { int R=48000,n=R*3; float[] x=sine(23000,R,n,0.5); float[][] y=run(R,44100,x,x,4096); int m=y[0].length;
      float[] mid=Arrays.copyOfRange(y[0],m/4,m/4+m/2); double aNew=amp(mid,mid.length,44100-23000,44100);
      float[] lg=legacy(R,x,x); float[] lm=Arrays.copyOfRange(lg,lg.length/4,lg.length/4+lg.length/2); double aOld=amp(lm,lm.length,44100-23000,44100);
      System.out.println("   alias 23k@48k -> 21,1k: antes "+String.format("%.1f",db(aOld))+" dBFS, ahora "+String.format("%.1f",db(aNew))+" dBFS");
      chk("5 alias 23k@48k < -70 dBFS",db(aNew)<-70,""); chk("5b mejora > 40 dB",db(aOld)-db(aNew)>40,"mejora "+String.format("%.1f",db(aOld)-db(aNew))+" dB"); }
    // 6. aliasing 96k: tono 30 kHz -> aliasa a 14,1 kHz
    { int R=96000,n=R*3; float[] x=sine(30000,R,n,0.5); float[][] y=run(R,44100,x,x,4096); int m=y[0].length;
      float[] mid=Arrays.copyOfRange(y[0],m/4,m/4+m/2); double aNew=amp(mid,mid.length,44100-30000,44100);
      float[] lg=legacy(R,x,x); float[] lm=Arrays.copyOfRange(lg,lg.length/4,lg.length/4+lg.length/2); double aOld=amp(lm,lm.length,44100-30000,44100);
      System.out.println("   alias 30k@96k -> 14,1k: antes "+String.format("%.1f",db(aOld))+" dBFS, ahora "+String.format("%.1f",db(aNew))+" dBFS");
      chk("6 alias 30k@96k < -70 dBFS",db(aNew)<-70,""); }
    // 7. respuesta en banda de paso 48k: 10k, 15k, 18k, 19.5k
    for(double f: new double[]{100,5000,10000,15000,18000,19500}){ int R=48000,n=R*3; float[] x=sine(f,R,n,0.5); float[][] y=run(R,44100,x,x,4096); int m=y[0].length;
      float[] mid=Arrays.copyOfRange(y[0],m/4,m/4+m/2); double e=db(amp(mid,mid.length,f,44100))-db(0.5); chk("7 paso de banda "+(int)f+" Hz",Math.abs(e)<0.1,"error "+String.format("%.3f",e)+" dB"); }
    // 8. independencia del tamaño de bloque
    { int R=48000,n=R*2; float[] x=new float[n]; Random rnd=new Random(1); for(int i=0;i<n;i++) x[i]=(float)(rnd.nextGaussian()*0.1);
      float[][] ref=run(R,44100,x,x,n); boolean ok=true; String d="";
      for(int ch: new int[]{1,7,100,1024,4097,50000}){ float[][] y=run(R,44100,x,x,ch); if(y[0].length!=ref[0].length){ok=false;d+=" len@"+ch;continue;} double md=0; for(int i=0;i<y[0].length;i++) md=Math.max(md,Math.abs(y[0][i]-ref[0][i])); if(md>1e-6){ok=false;d+=" dif@"+ch+"="+md;} }
      chk("8 mismo resultado con bloques 1..50000",ok,d); }
    // 9. canales independientes (L tono, R silencio)
    { int R=48000,n=R*2; float[] x=sine(1000,R,n,0.5); float[] z=new float[n]; float[][] y=run(R,44100,x,z,4096); double mx=0; for(float v:y[1]) mx=Math.max(mx,Math.abs(v)); chk("9 sin fuga entre canales",mx==0,"max R="+mx); }
    // 10. archivo corto y vacío
    { float[] x=sine(1000,48000,10,0.5); float[][] y=run(48000,44100,x,x,4); chk("10 10 muestras",Math.abs(y[0].length-9)<=1,"salida "+y[0].length); float[][] e=run(48000,44100,new float[0],new float[0],4); chk("10b vacío",e[0].length==0,""+e[0].length);}
    // 11. sin NaN, impulso/energía finita
    { float[] x=new float[48000]; x[24000]=1; float[][] y=run(48000,44100,x,x,4096); boolean fin=true; for(float v:y[0]) if(Float.isNaN(v)||Float.isInfinite(v)) fin=false; chk("11 impulso finito",fin,""); }
    // 12. velocidad
    { int R=48000,n=R*60; float[] x=sine(440,R,n,0.4); long t0=System.nanoTime(); float[][] y=run(R,44100,x,x,4096); double ms=(System.nanoTime()-t0)/1e6; System.out.println("   velocidad 48k->44,1k: "+String.format("%.0f",ms)+" ms por 60 s de audio (servidor, no S24) => 3,5 min ≈ "+String.format("%.1f",ms*3.5)+" ms"); 
      t0=System.nanoTime(); x=sine(440,96000,96000*60,0.4); y=run(96000,44100,x,x,4096); ms=(System.nanoTime()-t0)/1e6; System.out.println("   velocidad 96k->44,1k: "+String.format("%.0f",ms)+" ms por 60 s de audio"); }
    System.out.println(fails==0?"TODAS LAS PRUEBAS OK":"FALLAS: "+fails);
  }
}
