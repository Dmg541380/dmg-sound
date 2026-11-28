package com.dmg.sound;
import java.io.*; import java.util.*;
public class BenchTest { public static void main(String[] a) throws Exception {
  File work=new File(a[0]); work.mkdirs(); final List<String> st=new ArrayList<>(); final boolean[] cancel={false};
  AiBenchmark.Probe p=new AiBenchmark.Probe(){ long pss=300000; public long pssKb(){ pss+=1000; return pss;} public String thermal(){return "normal";} public String device(){return "Dispositivo: PRUEBA PC (no es Android)";} public boolean cancelled(){return cancel[0];} public void status(String s){ st.add(s); System.out.println("  estado: "+s);} };
  long t0=System.currentTimeMillis();
  AiBenchmark.Result r=AiBenchmark.run(new File("x"),work,p);
  System.out.println("duración total "+(System.currentTimeMillis()-t0)+" ms");
  System.out.println(AiBenchmark.report(r));
  boolean ok=r.windowMs.length==5&&r.modelMs.length==5&&r.sessionMs>=0&&r.peakPssKb>r.startPssKb;
  for(int i=0;i<5;i++) ok&=r.modelMs[i]<=r.windowMs[i];
  ok&=work.listFiles().length==0; // limpió temporales
  System.out.println(ok?"OK   benchmark: 5 ventanas, modelMs<=windowMs, pico>inicio, sin temporales":"FALLA benchmark");
  // cancelación
  cancel[0]=false; final int[] cnt={0};
  AiBenchmark.Probe p2=new AiBenchmark.Probe(){ public long pssKb(){return 1;} public String thermal(){return "n";} public String device(){return "d";} public boolean cancelled(){return cnt[0]>=2;} public void status(String s){ if(s.startsWith("Ventana")) cnt[0]++; } };
  AiBenchmark.Result r2=AiBenchmark.run(new File("x"),work,p2);
  System.out.println((r2.cancelled&&r2.windowMs.length>=2&&r2.windowMs.length<5&&work.listFiles().length==0?"OK   ":"FALLA ")+"cancelar a mitad: ventanas="+r2.windowMs.length+" cancelado="+r2.cancelled+" temporales="+work.listFiles().length);
  System.exit(0);
}}
