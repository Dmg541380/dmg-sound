package com.dmg.sound;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Servicio en primer plano del Karaoke IA. NO ejecuta la separación: el trabajo sigue en
 * {@link AiKaraoke} (un solo estado compartido con la interfaz). El servicio hace tres cosas:
 * mantiene el proceso con prioridad de primer plano, muestra la notificación con el progreso y
 * el botón Cancelar, y mantiene la CPU despierta mientras dura el trabajo.
 *
 * Se cierra solo 1,5 s después de que termine el último trabajo. Si Android no permite arrancarlo
 * (restricciones de segundo plano), el trabajo sigue como antes, sin notificación.
 */
public final class KaraokeService extends Service {

    static final String ACTION_CANCEL = "com.dmg.sound.action.KARAOKE_CANCEL";
    private static final String CHANNEL = "dmg_karaoke_ai";
    private static final int NOTIF_ID = 4107;
    private static final int NOTIF_ERR_ID = 4108;

    private Handler handler;
    private Runnable listener;
    private Runnable stopper;
    private PowerManager.WakeLock wake;
    private final KaraokeProgress.Gate gate = new KaraokeProgress.Gate();
    private boolean cancelling;
    private boolean inForeground;
    /** true cuando el propio servicio decide pararse (fin normal o límite de tiempo). */
    private boolean selfStop;
    private Runnable health;
    private static final long HEALTH_EVERY_MS = 10_000L;

    static final int IDLE = 0;
    static final int STARTING = 1;
    static final int FOREGROUND = 2;
    static final int FAILED = 3;
    /** Estado del servicio, para el perro guardián y el informe de diagnóstico. */
    static volatile int state = IDLE;
    static volatile String lastStartError = "";

    static String stateText() {
        String[] n = {"inactivo", "arrancando", "en primer plano", "rechazado"};
        return n[Math.max(0, Math.min(3, state))] + (lastStartError.isEmpty() ? "" : " · último rechazo: " + lastStartError);
    }

    /** Pide el servicio. Idempotente: si ya existe, solo se vuelve a ejecutar onStartCommand. */
    static boolean start(Context app) {
        try {
            if (state != FOREGROUND) state = STARTING;
            Intent i = new Intent(app, KaraokeService.class);
            if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i);
            else app.startService(i);
            return true;
        } catch (Throwable e) {
            // p. ej. ForegroundServiceStartNotAllowedException (Android 12+ con la app en segundo plano)
            state = FAILED;
            lastStartError = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            return false;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        listener = this::refresh;
        stopper = this::finishIfIdle;
        health = () -> {
            int h = AiKaraoke.checkHealth(System.currentTimeMillis());
            if (h == AiKaraoke.HEALTH_ABANDONED) refresh();
            handler.postDelayed(health, HEALTH_EVERY_MS);
        };
        AiKaraoke.addListener(listener);
        handler.postDelayed(health, HEALTH_EVERY_MS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Obligatorio dentro de los 5 s de startForegroundService, aunque el trabajo ya haya terminado.
        try {
            Notification n = build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIF_ID, n);
            }
            inForeground = true;
            state = FOREGROUND;
        } catch (Throwable e) {
            // Android no dejó pasar a primer plano: el trabajo no sigue sin protección
            state = FAILED;
            lastStartError = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            AiKaraoke.abortUnprotected(AiKaraoke.DENIED_MSG);
            selfStop = true;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_CANCEL.equals(intent.getAction()) && AiKaraoke.busy()) {
            cancelling = true;
            AiKaraoke.cancelJob();
        }
        gate.take(System.currentTimeMillis(), KaraokeProgress.percent(AiKaraoke.progressValue()), true);
        refresh();
        return START_NOT_STICKY;   // si Android mata el proceso, el trabajo muere con él: no tiene sentido relanzar
    }

    /** Se llama en el hilo principal cada vez que cambia el estado del Karaoke. */
    private void refresh() {
        if (AiKaraoke.busy()) {
            handler.removeCallbacks(stopper);
            holdWake();
            int pct = KaraokeProgress.percent(AiKaraoke.progressValue());
            if (gate.take(System.currentTimeMillis(), pct, false)) post(build());
        } else {
            cancelling = false;
            releaseWake();
            handler.removeCallbacks(stopper);
            handler.postDelayed(stopper, KaraokeProgress.STOP_DELAY_MS);
        }
    }

    private void finishIfIdle() {
        if (AiKaraoke.busy()) {
            refresh();
            return;
        }
        releaseWake();
        String fail = AiKaraoke.takeFailure();
        if (inForeground) {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(Service.STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
            inForeground = false;
        }
        if (!fail.isEmpty()) postFailure(fail);
        selfStop = true;
        stopSelf();
    }

    /**
     * Android 15 (API 35) limita el tiempo de los servicios dataSync y avisa con este método; si no
     * se detiene en unos segundos, el sistema lanza un error. Se declara sin @Override para compilar
     * con compileSdk 34: en Android 15 el sistema lo llama igual (misma firma). Con targetSdk 34 el
     * límite aún no se aplica, pero queda listo para cuando se suba targetSdk.
     */
    public void onTimeout(int startId, int fgsType) {
        stopForTimeout();
    }

    /** Android 14: aviso de tiempo agotado (solo para shortService; por seguridad hace lo mismo). */
    @Override
    public void onTimeout(int startId) {
        stopForTimeout();
    }

    private void stopForTimeout() {
        AiKaraoke.cancelJob("Android detuvo la IA por límite de tiempo en segundo plano");
        cancelling = false;
        releaseWake();
        if (handler != null) handler.removeCallbacks(stopper);
        try {
            if (inForeground) stopForeground(Service.STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        inForeground = false;
        selfStop = true;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (state != FAILED) state = IDLE;
        // si el sistema detiene el servicio con un trabajo en curso, ese trabajo queda sin protección
        if (!selfStop && AiKaraoke.busy()) AiKaraoke.abortUnprotected("El sistema detuvo el servicio de la IA");
        AiKaraoke.removeListener(listener);
        if (handler != null) handler.removeCallbacksAndMessages(null);
        releaseWake();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------------ CPU

    private void holdWake() {
        try {
            if (wake == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DMGSound:karaoke-ai");
                wake.setReferenceCounted(false);
            }
            if (!wake.isHeld()) wake.acquire(KaraokeProgress.WAKELOCK_MAX_MS);
        } catch (Throwable ignored) {
            // sin wake lock el trabajo sigue; solo puede ir más lento con la pantalla apagada
        }
    }

    private void releaseWake() {
        try {
            if (wake != null && wake.isHeld()) wake.release();
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ notificaciones

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Karaoke IA", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Progreso de la separación de voz");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private PendingIntent openApp() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification.Builder builder() {
        ensureChannel();
        return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
    }

    private Notification build() {
        float p = AiKaraoke.progressValue();
        Notification.Builder b = builder();
        b.setSmallIcon(R.drawable.ic_stat_karaoke)
                .setContentTitle(KaraokeProgress.title(p, cancelling))
                .setContentText(KaraokeProgress.text(p, AiKaraoke.title(), cancelling))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setContentIntent(openApp());
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_LOW);
        if (cancelling) b.setProgress(0, 0, true);
        else b.setProgress(100, KaraokeProgress.percent(p), false);
        if (!cancelling) {
            Intent c = new Intent(this, KaraokeService.class).setAction(ACTION_CANCEL);
            PendingIntent pi = PendingIntent.getService(this, 1, c,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_stat_karaoke), "Cancelar", pi).build());
        }
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    private void post(Notification n) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, n);
        } catch (Throwable ignored) {
        }
    }

    /** Aviso normal (no permanente) cuando la IA falló y el usuario no está mirando la app. */
    private void postFailure(String msg) {
        try {
            Notification.Builder b = builder();
            b.setSmallIcon(R.drawable.ic_stat_karaoke)
                    .setContentTitle("Karaoke IA")
                    .setContentText(msg)
                    .setStyle(new Notification.BigTextStyle().bigText(msg))
                    .setAutoCancel(true)
                    .setContentIntent(openApp());
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ERR_ID, b.build());
        } catch (Throwable ignored) {
        }
    }
}
