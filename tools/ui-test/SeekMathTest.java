package com.dmg.sound;
public class SeekMathTest {
  static int fails=0; static void chk(String n, boolean ok, String d){ System.out.println((ok?"OK   ":"FALLA ")+n+(d.isEmpty()?"":"  "+d)); if(!ok) fails++; }
  public static void main(String[] a){
    // interpolación continua y topes
    chk("1 avanza entre sondeos al ritmo real", SeekMath.estimate(10_000,1_000,1_500,true,1f,200_000)==10_500,"");
    chk("1b velocidad 1,5x", SeekMath.estimate(10_000,1_000,2_000,true,1.5f,200_000)==11_500,"");
    chk("1c en pausa no avanza", SeekMath.estimate(10_000,1_000,9_000,false,1f,200_000)==10_000,"");
    chk("1d no pasa del final ni baja de 0", SeekMath.estimate(199_900,0,5_000,true,1f,200_000)==200_000 && SeekMath.estimate(-50,0,0,false,1f,1000)==0,"");
    // fracción y búsqueda fina
    chk("2 fracción acotada", SeekMath.fraction(-5,10,100)==0f && SeekMath.fraction(500,10,100)==1f && Math.abs(SeekMath.fraction(60,10,100)-0.5f)<1e-6,"");
    chk("2b velocidades de búsqueda fina 1, ½, ¼", SeekMath.scrubRate(10,56)==1f && SeekMath.scrubRate(60,56)==0.5f && SeekMath.scrubRate(200,56)==0.25f,"");
    long t=SeekMath.scrub(60_000,100,1000,240_000,1f), tf=SeekMath.scrub(60_000,100,1000,240_000,0.25f);
    chk("2c 100 px = 24 s normal; 6 s en ¼", t==84_000 && tf==66_000,"normal "+t+" fina "+tf);
    chk("2d arrastre acotado a [0, duración]", SeekMath.scrub(1_000,-5000,1000,240_000,1f)==0 && SeekMath.scrub(239_000,5000,1000,240_000,1f)==240_000,"");
    chk("2e sin duración no se mueve", SeekMath.scrub(5_000,100,1000,0,1f)==5_000,"");
    // formato
    chk("3 formato m:ss / h:mm:ss", SeekMath.fmt(0).equals("0:00") && SeekMath.fmt(65_000).equals("1:05") && SeekMath.fmt(3_725_000).equals("1:02:05") && SeekMath.fmt(-3).equals("0:00"),SeekMath.fmt(3_725_000));
    chk("3b diferencia con signo", SeekMath.delta(35_000).equals("+0:35") && SeekMath.delta(-62_000).equals("−1:02"),"");
    // animación y ritmo de dibujo
    chk("4 easeOut 0→1 monótona", SeekMath.easeOut(0)==0f && SeekMath.easeOut(1)==1f && SeekMath.easeOut(0.5f)>0.5f && SeekMath.easeOut(0.3f)<SeekMath.easeOut(0.6f),"");
    long d1=SeekMath.frameDelayMs(1000,180_000,1f), d2=SeekMath.frameDelayMs(1000,10_000,1f), d3=SeekMath.frameDelayMs(1000,3_600_000,1f);
    chk("4b redibujo adaptativo: 3 min≈90 ms, pista corta 16 ms, 1 h tope 100 ms", d1==90 && d2==16 && d3==100,"3min "+d1+" corta "+d2+" 1h "+d3);
    // regla (RulerSeek): cabezal fijo en el centro, la regla se desliza
    float cx=500f, pps=13.125f; // 5 dp/s a 2,625 px/dp
    chk("5 el instante actual cae bajo el cabezal", SeekMath.rulerX(60_000,60_000,cx,pps)==cx,"");
    chk("5b 10 s después = 50 dp a la derecha", Math.abs(SeekMath.rulerX(70_000,60_000,cx,pps)-(cx+131.25f))<1e-3,"");
    chk("5c rulerTime inversa de rulerX", SeekMath.rulerTime(SeekMath.rulerX(83_000,60_000,cx,pps),60_000,cx,pps)==83_000,"");
    long ft=SeekMath.firstTick(60_000,cx,pps,2_000);
    float fx=SeekMath.rulerX(ft,60_000,cx,pps);
    chk("5d primera marca múltiplo de 2 s y justo a la izquierda del borde", ft%2_000==0 && fx<=0f && fx>-2*pps,"t="+ft+" x="+fx);
    chk("5e primera marca con tiempos negativos (inicio de canción)", SeekMath.firstTick(1_000,cx,pps,2_000)%2_000==0 && SeekMath.firstTick(1_000,cx,pps,2_000)<0,"");
    chk("6 arrastrar a la derecha retrocede", SeekMath.dragRuler(60_000,131.25f,pps,240_000)==50_000,"");
    chk("6b arrastrar a la izquierda avanza", SeekMath.dragRuler(60_000,-131.25f,pps,240_000)==70_000,"");
    chk("6c acotado a [0, duración]", SeekMath.dragRuler(2_000,10_000f,pps,240_000)==0 && SeekMath.dragRuler(239_000,-10_000f,pps,240_000)==240_000,"");
    float f0=SeekMath.flingOffset(2000f,325f,0f), f1=SeekMath.flingOffset(2000f,325f,325f), fInf=SeekMath.flingOffset(2000f,325f,100_000f);
    chk("7 inercia: 0 al inicio, 63 % en τ, tope v·τ", f0==0f && Math.abs(f1-650f*0.6321f)<1f && Math.abs(fInf-650f)<0.01f,"τ "+f1+" ∞ "+fInf);
    chk("7b inercia con signo", SeekMath.flingOffset(-2000f,325f,325f)==-f1,"");
    chk("8 valle: máximo bajo el cabezal, simétrico y tiende a 0", SeekMath.dip(cx,cx,24f,68f)==24f
        && SeekMath.dip(cx-30,cx,24f,68f)==SeekMath.dip(cx+30,cx,24f,68f) && SeekMath.dip(cx+400,cx,24f,68f)<0.01f,"");
    System.out.println(fails==0?"TODAS LAS PRUEBAS OK":"FALLAS: "+fails);
  } }
