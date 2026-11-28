package android.content;
import java.io.File; import java.util.*;
public abstract class Context {
  public static final List<String> started = Collections.synchronizedList(new ArrayList<>());
  public static final int MODE_PRIVATE=0;
  public static final String AUDIO_SERVICE="audio", POWER_SERVICE="power", ACTIVITY_SERVICE="activity", NOTIFICATION_SERVICE="notification";
  public Object getSystemService(String n){ return null; }
  public SharedPreferences getSharedPreferences(String n,int m){ return null; }
  public abstract File getFilesDir();
  public File getCacheDir(){ return new File(getFilesDir(),"cache"); }
  public Context getApplicationContext(){ return this; }
  public ComponentName startService(Intent i){ started.add("startService:"+i.cls.getSimpleName()); return new ComponentName(); }
  public ComponentName startForegroundService(Intent i){ started.add("startForegroundService:"+i.cls.getSimpleName()); return new ComponentName(); }
}
