package android.os; import java.util.concurrent.*;
public class Handler { static final ExecutorService MAIN=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"fake-main");t.setDaemon(true);return t;});
  public Handler(Looper l){} public boolean post(Runnable r){ MAIN.execute(()->{ try{r.run();}catch(Throwable e){ e.printStackTrace(); }}); return true; }
  public boolean postDelayed(Runnable r,long ms){ return post(r); } public void removeCallbacks(Runnable r){} }
