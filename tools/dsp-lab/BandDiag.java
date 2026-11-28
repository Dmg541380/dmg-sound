package com.dmg.sound;
public class BandDiag { public static void main(String[] a){ int FS=44100;
  for(double f: new double[]{50,63,100,160,315,1000,3000}){
    PremiumChain p=new PremiumChain(FS,true); p.configure(0.5f,0.4f,0.4f,0f); int n=FS*4; float[] y=new float[2*n];
    for(int i=0;i<n;i++){ float v=(float)(0.0316*Math.sin(2*Math.PI*f*i/FS)); p.process(v,v); y[2*i]=p.outL; y[2*i+1]=p.outR; }
    System.out.printf("%5.0f Hz: %+.2f dB%n", f, AuditTest.db(AuditTest.fit(y,2,FS,f,3*FS,4*FS-2000)[0]/0.0316)); } } }
