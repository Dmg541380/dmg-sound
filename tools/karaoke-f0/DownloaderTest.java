package com.dmg.sound;
import com.sun.net.httpserver.*;
import java.io.*; import java.net.*; import java.nio.file.*; import java.util.*; import java.util.concurrent.atomic.*; import java.security.*;
public class DownloaderTest {
  static int fails=0;
  static void chk(String n, boolean ok, String d){ System.out.println((ok?"OK   ":"FALLA ")+n+"  "+d); if(!ok) fails++; }
  static byte[] data; static String sha;
  static volatile String mode="ok"; static AtomicInteger reqs=new AtomicInteger(); static List<String> ranges=Collections.synchronizedList(new ArrayList<>());
  static AtomicLong sent=new AtomicLong();
  static ModelDownloader.Progress pg(final long cancelAt){ return new ModelDownloader.Progress(){ long d=0; public void onProgress(long a,long t){d=a;} public boolean cancelled(){ return cancelAt>0 && d>=cancelAt; } }; }
  static File tmp(){ try{ return Files.createTempDirectory("dl").toFile(); }catch(Exception e){throw new RuntimeException(e);} }
  static void reset(String m){ mode=m; reqs.set(0); ranges.clear(); sent.set(0); }
  public static void main(String[] a) throws Exception {
    data=new byte[6*1024*1024+123]; new Random(7).nextBytes(data);
    MessageDigest md=MessageDigest.getInstance("SHA-256"); StringBuilder sb=new StringBuilder(); for(byte b:md.digest(data)) sb.append(String.format("%02x",b&0xff)); sha=sb.toString();
    HttpServer srv=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
    srv.createContext("/m",ex->{ reqs.incrementAndGet(); String rg=ex.getRequestHeaders().getFirst("Range"); ranges.add(String.valueOf(rg));
      try{
      if(mode.equals("404")){ ex.sendResponseHeaders(404,-1); ex.close(); return; }
      if(mode.equals("503once")){ mode="ok"; ex.sendResponseHeaders(503,-1); ex.close(); return; }
      if(mode.equals("redirect")){ ex.getResponseHeaders().add("Location","/real"); ex.sendResponseHeaders(302,-1); ex.close(); return; }
      serve(ex,rg);
      }catch(IOException e){} });
    srv.createContext("/real",ex->{ reqs.incrementAndGet(); String rg=ex.getRequestHeaders().getFirst("Range"); ranges.add("real:"+rg); serve(ex,rg); });
    srv.start(); String url="http://127.0.0.1:"+srv.getAddress().getPort()+"/m"; long N=data.length;
    // 1 descarga completa + segunda llamada sin red
    { File d=tmp(); reset("ok"); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("1 descarga completa",f.length()==N&&Arrays.equals(Files.readAllBytes(f.toPath()),data),"reqs "+reqs.get());
      int r=reqs.get(); ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("1b segunda llamada sin red",reqs.get()==r,"reqs "+reqs.get()); chk("1c marca .ok y sin .part",new File(d,"m.onnx.ok").exists()&&!new File(d,"m.onnx.part").exists(),""); }
    // 2 corte a mitad -> reanuda
    { File d=tmp(); reset("cut2MB"); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); boolean res=ranges.stream().anyMatch(x->x.startsWith("bytes=")&&!x.equals("null"));
      chk("2 corte y reanudación",Arrays.equals(Files.readAllBytes(f.toPath()),data)&&res,"ranges "+ranges+" enviados "+sent.get()+" de "+N);
      chk("2b no repite lo ya descargado",sent.get()<N+64*1024,"enviados "+sent.get()+" vs "+N); }
    // 3 servidor ignora Range con .part previo
    { File d=tmp(); reset("noRange"); Files.write(new File(d,"m.onnx.part").toPath(),Arrays.copyOf(data,1000000)); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("3 servidor sin Range: reinicia",Arrays.equals(Files.readAllBytes(f.toPath()),data),"ranges "+ranges); }
    // 4 contenido corrupto
    { File d=tmp(); reset("corrupt"); boolean thr=false; String msg=""; try{ ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); }catch(IOException e){ thr=true; msg=e.getMessage(); }
      chk("4 corrupto: falla y no deja archivo",thr&&msg.contains("SHA-256")&&!new File(d,"m.onnx").exists()&&!new File(d,"m.onnx.part").exists(),msg+" reqs "+reqs.get()); }
    // 5 404
    { File d=tmp(); reset("404"); boolean thr=false; String msg=""; try{ ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); }catch(IOException e){ thr=true; msg=e.getMessage(); }
      chk("5 404: error claro y sin reintentos",thr&&msg.contains("404")&&reqs.get()==1,msg+" reqs "+reqs.get()); }
    // 6 archivo viejo de otro tamaño
    { File d=tmp(); reset("ok"); Files.write(new File(d,"m.onnx").toPath(),new byte[(int)N-5]); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("6 archivo de tamaño erróneo se reemplaza",Arrays.equals(Files.readAllBytes(f.toPath()),data),""); }
    // 7 mismo tamaño, contenido dañado
    { File d=tmp(); reset("ok"); byte[] bad=data.clone(); bad[1234]^=1; Files.write(new File(d,"m.onnx").toPath(),bad); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("7 un bit dañado se detecta y se reemplaza",Arrays.equals(Files.readAllBytes(f.toPath()),data)&&reqs.get()>=1,"reqs "+reqs.get()); }
    // 8 cancelar y reanudar
    { File d=tmp(); reset("ok"); boolean can=false; try{ ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(1<<20)); }catch(IOException e){ can="cancelado".equals(e.getMessage()); }
      long part=new File(d,"m.onnx.part").length(); chk("8 cancelar conserva .part",can&&part>=(1<<20)&&part<N,"part "+part);
      reset("ok"); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("8b reanuda desde el .part",Arrays.equals(Files.readAllBytes(f.toPath()),data)&&ranges.get(0).equals("bytes="+part+"-"),"range "+ranges.get(0)); }
    // 9 servidor manda de más
    { File d=tmp(); reset("long"); boolean thr=false; try{ ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); }catch(IOException e){ thr=true; } chk("9 bytes de más: rechazado",thr&&!new File(d,"m.onnx").exists(),""); }
    // 10 .part mayor que lo esperado
    { File d=tmp(); reset("ok"); Files.write(new File(d,"m.onnx.part").toPath(),new byte[(int)N+10]); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("10 .part sobredimensionado se reinicia",Arrays.equals(Files.readAllBytes(f.toPath()),data),""); }
    // 11 redirección conserva Range
    { File d=tmp(); reset("redirect"); Files.write(new File(d,"m.onnx.part").toPath(),Arrays.copyOf(data,500000)); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("11 redirección conserva Range",Arrays.equals(Files.readAllBytes(f.toPath()),data)&&ranges.contains("real:bytes=500000-"),"ranges "+ranges); }
    // 12 error temporal 503
    { File d=tmp(); reset("503once"); long t0=System.currentTimeMillis(); File f=ModelDownloader.ensure(d,"m.onnx",url,N,sha,pg(0)); chk("12 503 temporal: reintenta",Arrays.equals(Files.readAllBytes(f.toPath()),data)&&reqs.get()==2,"reqs "+reqs.get()+" "+(System.currentTimeMillis()-t0)+" ms"); }
    srv.stop(0); System.out.println(fails==0?"TODAS LAS PRUEBAS OK":"FALLAS: "+fails); System.exit(fails==0?0:1);
  }
  static void serve(HttpExchange ex,String rg) throws IOException {
    long N=data.length; long from=0; boolean partial=false;
    if(rg!=null && !mode.equals("noRange")){ from=Long.parseLong(rg.substring(6,rg.indexOf('-'))); partial=true; }
    byte[] body=data; if(mode.equals("corrupt")){ body=data.clone(); body[(int)(N/2)]^=0x55; }
    long len=N-from; if(mode.equals("long")) len=N-from+10;
    if(partial){ ex.getResponseHeaders().add("Content-Range","bytes "+from+"-"+(N-1)+"/"+N); ex.sendResponseHeaders(206,len); } else ex.sendResponseHeaders(200,len);
    OutputStream o=ex.getResponseBody();
    try{
      long cut = (mode.equals("cut2MB") && from==0) ? 2L<<20 : Long.MAX_VALUE;
      long w=0; int chunk=64*1024;
      while(w<len){ int n=(int)Math.min(chunk,len-w); if(w+n>cut){ n=(int)(cut-w); }
        if(from+w+n<=N){ o.write(body,(int)(from+w),n);} else { o.write(new byte[n]); }
        w+=n; sent.addAndGet(n); if(w>=cut){ o.flush(); ex.close(); return; } }
      o.close();
    }catch(IOException e){ }
  }
}
