package android.net; import java.io.File;
public class Uri { final String s; Uri(String s){this.s=s;} public static Uri parse(String s){return new Uri(s);} public static Uri fromFile(File f){return new Uri("file://"+f.getAbsolutePath());}
 public String getScheme(){ int i=s.indexOf(':'); return i<0?null:s.substring(0,i);} public String getPath(){ String p=s; int i=p.indexOf("://"); if(i>=0)p=p.substring(i+3); return p;} public String toString(){return s;} }
