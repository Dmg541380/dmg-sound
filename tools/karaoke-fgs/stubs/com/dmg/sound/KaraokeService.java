package com.dmg.sound; import android.content.*;
/** Solo para el PC: imita start() del real (incluido el rechazo de Android). El real se compila contra android.jar. */
final class KaraokeService {
  static final int IDLE=0, STARTING=1, FOREGROUND=2, FAILED=3;
  static volatile int state=IDLE; static volatile String lastStartError=""; static volatile boolean deny;
  static String stateText(){ return "stub "+state; }
  static boolean start(Context app){ if(deny){ state=FAILED; lastStartError="ForegroundServiceStartNotAllowedException (simulada)"; return false; }
    app.startForegroundService(new Intent(app, KaraokeService.class)); state=FOREGROUND; return true; } }
