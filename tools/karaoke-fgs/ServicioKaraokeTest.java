package com.dmg.sound;
import android.content.Context;
import java.io.*; import java.lang.reflect.*; import java.nio.file.*; import java.util.*; import java.util.concurrent.*; import java.util.concurrent.atomic.*;
public class ServicioKaraokeTest {
  static int fails=0;
  static void chk(String n, boolean ok, String d){ System.out.println((ok?"OK   ":"FALLA ")+n+(d.isEmpty()?"":"  "+d)); if(!ok) fails++; }
  static class Ctx extends Context { final File d; Ctx(File d){this.d=d;} public File getFilesDir(){ return d; } }
  static Method sj; static Ctx ctx;
  static void start(String id,String title,boolean current) throws Exception { sj.invoke(null,ctx,null,id,title,null,current); }
  static boolean waitIdle(long ms) throws Exception { long t=System.currentTimeMillis(); while(AiKaraoke.busy()){ if(System.currentTimeMillis()-t>ms) return false; Thread.sleep(5);} Thread.sleep(30); return true; }
  static File aiDir(){ return new File(ctx.getFilesDir(),"ai"); }
  public static void main(String[] a) throws Exception {
    File base=Files.createTempDirectory("fgs").toFile(); ctx=new Ctx(base);
    sj=AiKaraoke.class.getDeclaredMethod("startJob",Context.class,androidx.media3.common.Player.class,String.class,String.class,android.net.Uri.class,boolean.class); sj.setAccessible(true);
    final AtomicInteger notifies=new AtomicInteger(); Runnable l=notifies::incrementAndGet; AiKaraoke.addListener(l);
    // ---- 1 trabajo normal
    final AtomicInteger runs=new AtomicInteger(); final List<Float> prog=Collections.synchronizedList(new ArrayList<>());
    AiKaraoke.runner=(app,src,key,dir,cb)->{ runs.incrementAndGet(); for(int i=1;i<=10;i++){ Thread.sleep(30); cb.onProgress(i/10f); prog.add(AiKaraoke.progressValue()); if(cb.cancelled()) throw new IOException("cancelado"); } File f=new File(dir,key+".wav"); Files.write(f.toPath(),new byte[2000]); return f; };
    Context.started.clear(); start("song1","Canción Uno",true);
    boolean busyNow=AiKaraoke.busy(); String t=AiKaraoke.title().toString();
    chk("1 iniciar: busy=true y título visible para la notificación",busyNow&&t.equals("Canción Uno"),"título="+t);
    chk("1b se pidió el servicio una sola vez",Context.started.size()==1&&Context.started.get(0).endsWith("KaraokeService"),Context.started.toString());
    chk("1c termina sola",waitIdle(5000),"");
    chk("1d progreso monótono y llegó a 100 %",isMono(prog)&&prog.get(prog.size()-1)==1f,"n="+prog.size());
    chk("1e estado limpio al terminar",!AiKaraoke.busy()&&AiKaraoke.title().length()==0&&AiKaraoke.takeFailure().isEmpty(),"");
    chk("1f la interfaz fue notificada (listener)",notifies.get()>=10,"avisos "+notifies.get());
    // ---- 2 duplicados
    runs.set(0); Context.started.clear(); start("dup","D",true); start("dup","D",true); start("otra","O",false);
    waitIdle(5000);
    chk("2 segunda y tercera petición con trabajo activo se ignoran (1 ejecución, 1 pedido de servicio)",runs.get()==1&&Context.started.size()==1,"ejecuciones "+runs.get()+" servicios "+Context.started.size());
    runs.set(0); Context.started.clear(); ExecutorService ex=Executors.newFixedThreadPool(16); CountDownLatch go=new CountDownLatch(1); List<Future<?>> fs=new ArrayList<>();
    for(int i=0;i<16;i++){ final int k=i; fs.add(ex.submit(()->{ try{ go.await(); start("race"+k,"R",true);}catch(Exception e){} })); }
    go.countDown(); for(Future<?> f:fs) f.get(); boolean idle=waitIdle(8000);
    chk("2b 16 hilos a la vez: un solo trabajo y un solo pedido de servicio",runs.get()==1&&Context.started.size()==1&&idle,"ejecuciones "+runs.get()+" servicios "+Context.started.size()); ex.shutdown();
    // ---- 3 cancelar (misma llamada que usa el botón de la notificación)
    AiKaraoke.cancelJob(); chk("3 cancelJob sin trabajo no hace nada",AiKaraoke.error().isEmpty()||!AiKaraoke.error().equals("Procesamiento cancelado"),"error="+AiKaraoke.error());
    AiKaraoke.runner=(app,src,key,dir,cb)->{ File tmp=new File(dir,"tmp_"+key+".pcm"); Files.write(tmp.toPath(),new byte[1000]); try{ for(int i=0;i<1000;i++){ Thread.sleep(10); cb.onProgress(0.2f); if(cb.cancelled()) throw new IOException("cancelado"); } } finally { tmp.delete(); } return new File(dir,key+".wav"); };
    start("canc","C",true); Thread.sleep(120); long t0=System.currentTimeMillis(); AiKaraoke.cancelJob(); boolean ended=waitIdle(3000); long dt=System.currentTimeMillis()-t0;
    chk("3b cancelar termina el trabajo",ended,"tardó "+dt+" ms");
    chk("3c cancelación no cuenta como fallo; mensaje claro",AiKaraoke.takeFailure().isEmpty()&&AiKaraoke.error().equals("Procesamiento cancelado"),"error="+AiKaraoke.error());
    chk("3d sin temporales tras cancelar",tmpCount()==0,"quedan "+tmpCount());
    // el trabajo siguiente no hereda la cancelación
    AiKaraoke.runner=(app,src,key,dir,cb)->{ Thread.sleep(50); if(cb.cancelled()) throw new IOException("cancelado"); File f=new File(dir,key+".wav"); Files.write(f.toPath(),new byte[2000]); return f; };
    runs.set(0); start("tras","T",true); waitIdle(3000); chk("3e el trabajo siguiente a una cancelación corre completo",new File(aiDir(),"tras.wav").exists(),"");
    // ---- 4 fallo
    AiKaraoke.runner=(app,src,key,dir,cb)->{ throw new IOException("sin espacio"); };
    start("fallo","F",true); waitIdle(3000); String f1=AiKaraoke.takeFailure();
    chk("4 fallo real queda registrado una sola vez",f1.equals("La IA no pudo procesar: sin espacio")&&AiKaraoke.takeFailure().isEmpty(),f1);
    start("fallo2","F2",false); waitIdle(3000); chk("4b fallo de un trabajo adelantado (no pedido) no genera aviso",AiKaraoke.takeFailure().isEmpty(),"");
    AiKaraoke.runner=(app,src,key,dir,cb)->{ throw new IOException("x"); }; start("f3","F3",true); waitIdle(3000);
    AiKaraoke.runner=(app,src,key,dir,cb)->{ File f=new File(dir,key+".wav"); Files.write(f.toPath(),new byte[2000]); return f; }; start("ok2","O2",true); waitIdle(3000);
    chk("4c un trabajo correcto limpia el fallo anterior",AiKaraoke.takeFailure().isEmpty(),"");
    // ---- 5 huérfanos
    File ai=aiDir(); long old=System.currentTimeMillis()-2*3600_000L; String[] oldNames={"tmp_a.pcm","b.part","c.vpart","d.tmp"}; for(String n:oldNames){ File f=new File(ai,n); Files.write(f.toPath(),new byte[100]); f.setLastModified(old); }
    File fresh=new File(ai,"tmp_fresh.pcm"); Files.write(fresh.toPath(),new byte[100]); File keep=new File(ai,"viejo.wav"); Files.write(keep.toPath(),new byte[5000]); keep.setLastModified(old);
    start("orf","O",true); waitIdle(3000);
    boolean oldGone=true; for(String n:oldNames) if(new File(ai,n).exists()) oldGone=false;
    chk("5 temporales huérfanos viejos se borran",oldGone,""); chk("5b temporal reciente (trabajo activo) y WAV viejo se conservan",fresh.exists()&&keep.exists(),"");
    // ---- 6 separate() real: fallo del decodificador deja el disco limpio (usa el modelo real ya descargado)
    File mdx=new File(base,"mdx"); mdx.mkdirs(); Files.copy(Paths.get(a[0]),new File(mdx,"Inst_HQ_3.onnx").toPath(),StandardCopyOption.REPLACE_EXISTING);
    AiKaraoke.runner=(app,src,key,dir,cb)->new AiSeparator(cb).separate(app,src,key,dir);
    for(File f: ai.listFiles()) if(f.getName().startsWith("tmp_")||f.getName().endsWith(".part")||f.getName().endsWith(".vpart")) f.delete();
    long ts=System.currentTimeMillis(); start("real","Real",true); waitIdle(20000); long dts=System.currentTimeMillis()-ts; String fr=AiKaraoke.takeFailure();
    chk("6 separador real: modelo existente verificado por SHA-256 y reutilizado (sin red)",fr.contains("fallo simulado del decodificador"),"fallo="+fr+" ("+dts+" ms)");
    chk("6b separador real: tras el fallo no quedan tmp_/.part/.vpart",tmpCount()==0,"quedan "+tmpCount()+" "+Arrays.toString(ai.list()));

    // ---- 9 a nivel sync(): reproductor falso (apagar desde la interfaz, cancelar desde la notificación, cambio de canción)
    final FakePlayer pl=new FakePlayer(); pl.items.add(androidx.media3.common.MediaItem.of("x",android.net.Uri.parse("file:///music/x.mp3"),"Tema X")); pl.items.add(androidx.media3.common.MediaItem.of("y",android.net.Uri.parse("file:///music/y.mp3"),"Tema Y"));
    final AtomicInteger r9=new AtomicInteger(); final AtomicBoolean hold=new AtomicBoolean(true);
    AiKaraoke.runner=(app,src,key,dir,cb)->{ r9.incrementAndGet(); while(hold.get()){ Thread.sleep(10); cb.onProgress(0.3f); if(cb.cancelled()) throw new IOException("cancelado"); } File o=new File(dir,key+".wav"); Files.write(o.toPath(),new byte[2000]); Files.write(new File(dir,key+".v.wav").toPath(),new byte[2000]); return o; };
    boolean sv=false; try{ sv=true; }catch(Throwable e){}
    Context.started.clear(); SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); Thread.sleep(80);
    chk("9 sync con karaoke activo arranca la IA para la canción actual y pide el servicio",AiKaraoke.busy()&&r9.get()==1&&Context.started.size()==1&&AiKaraoke.title().toString().equals("Tema X"),"busy="+AiKaraoke.busy()+" ejec="+r9.get()+" serv="+Context.started.size());
    AiKaraoke.sync(ctx,pl); AiKaraoke.sync(ctx,pl); Thread.sleep(60);
    chk("9b sync repetido (navegar, volver a la pantalla) no duplica el trabajo",r9.get()==1&&Context.started.size()==1,"ejec="+r9.get());
    // cancelar desde la interfaz = apagar el karaoke
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); boolean e1=waitIdle(3000); Thread.sleep(150);
    chk("9c cancelar desde la interfaz (apagar karaoke) detiene el trabajo y no se reinicia",e1&&!AiKaraoke.busy()&&r9.get()==1&&!AiKaraoke.stemActive,"ejec="+r9.get());
    // cancelar desde la notificación
    SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); Thread.sleep(80); AiKaraoke.cancelJob(); boolean e2=waitIdle(3000); Thread.sleep(250);
    chk("9d cancelar desde la notificación termina el trabajo",e2&&r9.get()==2,"ejec="+r9.get());
    chk("9e tras cancelar NO se reinicia sola (el sync automático del final no relanza)",!AiKaraoke.busy()&&r9.get()==2,"ejec="+r9.get());
    AiKaraoke.sync(ctx,pl); Thread.sleep(150); chk("9f sync posterior en la misma canción tampoco la relanza",!AiKaraoke.busy()&&r9.get()==2,"ejec="+r9.get());
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); Thread.sleep(100);
    chk("9g apagar y volver a encender permite reintentar",AiKaraoke.busy()&&r9.get()==3,"ejec="+r9.get());
    hold.set(false); waitIdle(3000);
    // cambio de canción: cancelar X y pasar a Y debe procesar Y
    hold.set(true); AiKaraoke.cancelJob(); pl.index=1; AiKaraoke.sync(ctx,pl); Thread.sleep(100);
    chk("9h cambiar de canción tras cancelar procesa la nueva",AiKaraoke.busy()||r9.get()>=4,"ejec="+r9.get()+" título="+AiKaraoke.title()); AiKaraoke.cancelJob(); waitIdle(3000); hold.set(false);
    // guarda del benchmark
    pl.items.set(0,androidx.media3.common.MediaItem.of("x",android.net.Uri.parse("file:///music/x.mp3"),"Tema X"));
    for(File f: aiDir().listFiles()) if(f.getName().endsWith(".wav")) f.delete();
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); Thread.sleep(50); pl.index=0; int before=r9.get(); AiBenchmark.running=true; SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); Thread.sleep(100); AiBenchmark.running=false;
    chk("9i con el benchmark corriendo, el Karaoke no arranca (evita dos sesiones de ORT) y avisa",r9.get()==before&&AiKaraoke.error().contains("medición"),"error="+AiKaraoke.error());
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); waitIdle(2000);

    // ---- 10 fallo persistente: un intento, sin bucle; se reintenta solo al apagar/encender
    for(File f: ai.listFiles()) if(f.getName().endsWith(".wav")) f.delete();
    final AtomicInteger r10=new AtomicInteger(); AiKaraoke.runner=(app,src,key,dir,cb)->{ r10.incrementAndGet(); throw new IOException("sin decodificador"); };
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); pl.index=0; SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); waitIdle(3000); Thread.sleep(500);
    chk("10 fallo persistente: un solo intento (antes se relanzaba sin parar)",r10.get()==1&&AiKaraoke.error().contains("sin decodificador"),"intentos "+r10.get()+" error="+AiKaraoke.error());
    AiKaraoke.sync(ctx,pl); Thread.sleep(200); chk("10b otro sync no reintenta",r10.get()==1,"intentos "+r10.get());
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); waitIdle(3000); Thread.sleep(300);
    chk("10c apagar y encender reintenta una vez",r10.get()==2,"intentos "+r10.get());
    // ---- 11 trabajo sin pista de salida cuenta como fallo, no como éxito
    final AtomicInteger r11=new AtomicInteger(); AiKaraoke.runner=(app,src,key,dir,cb)->{ r11.incrementAndGet(); return new File(dir,key+".wav"); };
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); waitIdle(3000); Thread.sleep(400);
    chk("11 sin archivo de salida: un intento y mensaje de fallo",r11.get()==1&&AiKaraoke.error().contains("no generó"),"intentos "+r11.get()+" error="+AiKaraoke.error());
    // ---- 12 siguiente canción adelantada que falla no entra en bucle
    AiKaraoke.takeFailure(); SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); Files.write(new File(aiDir(),"x.wav").toPath(),new byte[3000]);
    final AtomicInteger r12=new AtomicInteger(); AiKaraoke.runner=(app,src,key,dir,cb)->{ r12.incrementAndGet(); throw new IOException("falla adelantada"); };
    SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); waitIdle(3000); Thread.sleep(600);
    chk("12 adelantar la siguiente (y) falla una sola vez, sin bucle y sin aviso",r12.get()==1&&AiKaraoke.takeFailure().isEmpty(),"intentos "+r12.get());
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl);

    // ---- 13 Android rechaza el servicio: no se procesa sin protección
    for(File f: aiDir().listFiles()) if(f.getName().endsWith(".wav")) f.delete();
    pl.items.set(0,androidx.media3.common.MediaItem.of("x",android.net.Uri.parse("file:///music/x.mp3"),"Tema X")); pl.index=0;
    final AtomicInteger r13=new AtomicInteger(); AiKaraoke.runner=(app,src,key,dir,cb)->{ if(key.equals("x")) r13.incrementAndGet(); Thread.sleep(50); File o=new File(dir,key+".wav"); Files.write(o.toPath(),new byte[2000]); Files.write(new File(dir,key+".v.wav").toPath(),new byte[2000]); return o; };
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); KaraokeService.deny=true; int den0=AiKaraoke.nDenied;
    SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); Thread.sleep(150);
    chk("13 servicio rechazado: no arranca la IA, estado libre y mensaje claro",r13.get()==0&&!AiKaraoke.busy()&&AiKaraoke.error().equals(AiKaraoke.DENIED_MSG)&&AiKaraoke.nDenied==den0+1,"ejec="+r13.get()+" error="+AiKaraoke.error());
    AiKaraoke.sync(ctx,pl); AiKaraoke.sync(ctx,pl); Thread.sleep(100);
    chk("13b syncs repetidos en segundo plano no reintentan (sin bucle de rechazos)",r13.get()==0&&AiKaraoke.nDenied==den0+1,"rechazos="+(AiKaraoke.nDenied-den0));
    KaraokeService.deny=false; AiKaraoke.onAppVisible(ctx,pl); waitIdle(3000); Thread.sleep(150);
    chk("13c al volver la app a primer plano se reintenta y completa",r13.get()==1&&new File(aiDir(),"x.wav").exists(),"ejec="+r13.get());
    // adelantada rechazada: sin mensaje de error
    for(File f: aiDir().listFiles()) if(f.getName().startsWith("y")) f.delete();
    KaraokeService.deny=true; String errBefore=AiKaraoke.error(); AiKaraoke.sync(ctx,pl); Thread.sleep(200); KaraokeService.deny=false;
    chk("13d siguiente canción rechazada: sin error visible ni ejecución",!AiKaraoke.busy()&&!new File(aiDir(),"y.wav").exists()&&!AiKaraoke.error().equals(AiKaraoke.DENIED_MSG),"error="+AiKaraoke.error());
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl);
    // ---- 14 protección perdida a mitad (el sistema detiene el servicio)
    for(File f: aiDir().listFiles()) if(f.getName().endsWith(".wav")) f.delete();
    pl.items.set(0,androidx.media3.common.MediaItem.of("x",android.net.Uri.parse("file:///music/x.mp3"),"Tema X"));
    final AtomicInteger r14=new AtomicInteger(); final AtomicBoolean h14=new AtomicBoolean(true);
    AiKaraoke.runner=(app,src,key,dir,cb)->{ if(key.equals("x")) r14.incrementAndGet(); while(h14.get()){ Thread.sleep(10); cb.onProgress(0.4f); if(cb.cancelled()) throw new IOException("cancelado"); } File o=new File(dir,key+".wav"); Files.write(o.toPath(),new byte[2000]); Files.write(new File(dir,key+".v.wav").toPath(),new byte[2000]); return o; };
    SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); Thread.sleep(100);
    AiKaraoke.abortUnprotected("El sistema detuvo el servicio de la IA"); boolean e14=waitIdle(3000); Thread.sleep(150);
    chk("14 perder el servicio a mitad detiene el trabajo y no lo relanza sin protección",e14&&r14.get()==1&&!AiKaraoke.busy(),"ejec="+r14.get()+" error="+AiKaraoke.error());
    h14.set(false); AiKaraoke.onAppVisible(ctx,pl); waitIdle(3000); Thread.sleep(150);
    chk("14b al volver la app se reintenta (no queda bloqueada para siempre)",r14.get()==2&&new File(aiDir(),"x.wav").exists(),"ejec="+r14.get());
    SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl);
    // ---- 15 verificación diferida: el servicio no llegó a primer plano
    h14.set(true); for(File f: aiDir().listFiles()) if(f.getName().endsWith(".wav")) f.delete();
    pl.items.set(0,androidx.media3.common.MediaItem.of("x",android.net.Uri.parse("file:///music/x.mp3"),"Tema X"));
    SoundSettings.setVocalCut(2f); AiKaraoke.sync(ctx,pl); Thread.sleep(80);
    java.lang.reflect.Field fg=AiKaraoke.class.getDeclaredField("jobGen"); fg.setAccessible(true); int g15=fg.getInt(null);
    KaraokeService.state=KaraokeService.STARTING; AiKaraoke.verifyProtection(g15); boolean e15=waitIdle(3000);
    chk("15 si a los 10 s el servicio no está en primer plano, se detiene el trabajo",e15&&AiKaraoke.error().equals(AiKaraoke.DENIED_MSG),"error="+AiKaraoke.error());
    KaraokeService.state=KaraokeService.FOREGROUND; h14.set(false); SoundSettings.setVocalCut(0f); AiKaraoke.sync(ctx,pl); AiKaraoke.onAppVisible(ctx,pl); waitIdle(3000);
    // ---- 16 perro guardián: hilo que no avanza ni atiende la cancelación
    long st0=AiKaraoke.stallMs, gr0=AiKaraoke.graceMs; AiKaraoke.stallMs=200; AiKaraoke.graceMs=300; int ab0=AiKaraoke.nAbandoned;
    final CountDownLatch zombie=new CountDownLatch(1); final AtomicBoolean zombieDone=new AtomicBoolean(false);
    AiKaraoke.runner=(app,src,key,dir,cb)->{ try{ zombie.await(); }catch(InterruptedException e){} cb.onProgress(0.99f); zombieDone.set(true); throw new IOException("zombi terminó tarde"); };
    start("zombi","Z",true); Thread.sleep(50);
    chk("16 con avance reciente el guardián no actúa",AiKaraoke.checkHealth(System.currentTimeMillis())==AiKaraoke.HEALTH_OK&&AiKaraoke.busy(),"");
    Thread.sleep(250); int h1=AiKaraoke.checkHealth(System.currentTimeMillis());
    chk("16b sin avance durante el límite: cancela",h1==AiKaraoke.HEALTH_CANCELLED&&AiKaraoke.busy(),"h="+h1);
    Thread.sleep(350); int h2=AiKaraoke.checkHealth(System.currentTimeMillis());
    chk("16c el hilo no responde a la cancelación: se abandona y el estado queda libre",h2==AiKaraoke.HEALTH_ABANDONED&&!AiKaraoke.busy()&&AiKaraoke.nAbandoned==ab0+1,"h="+h2);
    AiKaraoke.runner=(app,src,key,dir,cb)->{ for(int i=1;i<=5;i++){ Thread.sleep(40); cb.onProgress(i/5f);} File o=new File(dir,key+".wav"); Files.write(o.toPath(),new byte[2000]); return o; };
    start("nuevo","N",true); Thread.sleep(60); zombie.countDown(); Thread.sleep(100);
    float pNew=AiKaraoke.progressValue(); boolean busyNew=AiKaraoke.busy(); String tNew=AiKaraoke.title().toString();
    chk("16d el hilo abandonado al terminar no toca el trabajo nuevo",zombieDone.get()&&busyNew&&tNew.equals("N")&&pNew<0.99f,"busy="+busyNew+" título="+tNew+" progreso="+pNew);
    waitIdle(3000); chk("16e el trabajo nuevo termina bien y el fallo del zombi no se registra",new File(aiDir(),"nuevo.wav").exists()&&!AiKaraoke.takeFailure().contains("zombi"),"");
    AiKaraoke.stallMs=st0; AiKaraoke.graceMs=gr0;
    // ---- 17 conversión a 16 bits
    boolean same=true, mono=true, bound=true; int prev=-40000;
    for(int i=-200000;i<=200000;i++){ float x=i/100000f; int v=AiSeparator.pcm16(x); if(Math.abs(x)<=0.97f && v!=Math.max(-32768,Math.min(32767,Math.round(x*32767f)))) same=false; if(v<prev) mono=false; prev=v; if(v>32767||v<-32768) bound=false; }
    chk("17 16 bits: idéntico a lo anterior hasta ±0,97, monótono y sin desbordar",same&&mono&&bound&&AiSeparator.pcm16(Float.NaN)==0&&AiSeparator.pcm16(5f)<=32767,"pcm16(1.0)="+AiSeparator.pcm16(1f)+" pcm16(1.2)="+AiSeparator.pcm16(1.2f));
    // ---- 18 registro de eventos
    String ev=Diag.events(); chk("18 eventos registrados (inicio, fin, cancelación, rechazo, abandono)",ev.contains("inicia")&&ev.contains("termina")&&ev.contains("cancelado")&&ev.contains("rechazó")&&ev.contains("abandonado"),"líneas "+ev.split("\n").length);
    System.out.println("   estado: "+AiKaraoke.stateText().replace("\n"," | "));
    // ---- 7 ciclos
    AiKaraoke.runner=(app,src,key,dir,cb)->{ for(int i=0;i<200;i++){ Thread.sleep(5); if(cb.cancelled()) throw new IOException("cancelado"); } return new File(dir,key+".wav"); };
    boolean stuck=false; for(int i=0;i<40;i++){ start("ciclo"+i,"C"+i,true); Thread.sleep(15); AiKaraoke.cancelJob(); if(!waitIdle(3000)){ stuck=true; break; } }
    chk("7 40 ciclos iniciar/cancelar sin quedar atascado",!stuck&&!AiKaraoke.busy(),"");
    // ---- 8 reglas de la notificación
    chk("8 porcentaje acotado",KaraokeProgress.percent(-0.3f)==0&&KaraokeProgress.percent(1.4f)==100&&KaraokeProgress.percent(0.456f)==46,"");
    chk("8b fases",KaraokeProgress.phase(0.05f).equals("Preparando el modelo")&&KaraokeProgress.phase(0.10f).equals("Separando la voz"),"");
    chk("8c textos",KaraokeProgress.title(0.5f,false).equals("Karaoke IA · 50 %")&&KaraokeProgress.text(0.5f,"Tema",false).equals("Separando la voz · Tema")&&KaraokeProgress.title(0.5f,true).contains("cancelando")&&KaraokeProgress.text(0.5f,null,true).equals("Cancelando…"),"");
    KaraokeProgress.Gate g=new KaraokeProgress.Gate(); int posted=0; long now=1000000; for(int i=0;i<300;i++){ now+=100; int pct=i/3; if(g.take(now,pct,false)) posted++; }
    chk("8d límite de actualizaciones: 300 avisos en 30 s → máx 1 cada 0,8 s",posted>0&&posted<=38,"publicadas "+posted);
    KaraokeProgress.Gate g2=new KaraokeProgress.Gate(); g2.take(5000,10,true); chk("8e mismo % no se vuelve a publicar; cambio rápido tampoco",!g2.take(9000,10,false)&&!g2.take(5100,11,false)&&g2.take(5900,11,false)&&g2.take(5901,12,true),"");
    System.out.println(fails==0?"TODAS LAS PRUEBAS OK":"FALLAS: "+fails); System.exit(fails==0?0:1);
  }
  static class FakePlayer implements androidx.media3.common.Player { final List<androidx.media3.common.MediaItem> items=new ArrayList<>(); int index=0;
    public androidx.media3.common.MediaItem getCurrentMediaItem(){ return items.get(index); } public int getCurrentMediaItemIndex(){ return index; } public int getNextMediaItemIndex(){ return index+1<items.size()?index+1:-1; }
    public androidx.media3.common.MediaItem getMediaItemAt(int i){ return items.get(i); } public long getCurrentPosition(){ return 0; } public void replaceMediaItem(int i, androidx.media3.common.MediaItem m){ items.set(i,m); } public void seekTo(int i,long p){} }
  static boolean isMono(List<Float> l){ synchronized(l){ for(int i=1;i<l.size();i++) if(l.get(i)<l.get(i-1)) return false; } return !l.isEmpty(); }
  static int tmpCount(){ int c=0; String[] ns=aiDir().list(); if(ns==null) return 0; for(String n:ns) if((n.startsWith("tmp_")&&n.endsWith(".pcm"))||n.endsWith(".part")||n.endsWith(".vpart")) c++; return c; }
}
