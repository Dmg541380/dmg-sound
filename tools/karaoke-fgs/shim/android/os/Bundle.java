package android.os; import java.util.*;
public class Bundle { final Map<String,String> m=new HashMap<>(); public void putString(String k,String v){m.put(k,v);} public String getString(String k){return m.get(k);} }
