package com.dmg.sound; import java.io.File;
final class Downloads { static File file(String id){ return new File("/nonexistent/"+id); } static synchronized boolean has(String id){ return false; } }
