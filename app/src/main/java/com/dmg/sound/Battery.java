package com.dmg.sound;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;

/** Ayudas para que Android (y One UI de Samsung) no cierren la música en segundo plano. */
final class Battery {

    private Battery() {
    }

    static boolean isUnrestricted(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    /** Pide al sistema que no optimice la batería de esta app (muestra un aviso del sistema). */
    static void requestUnrestricted(Activity a) {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + a.getPackageName()));
            a.startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (ActivityNotFoundException e2) {
                openAppSettings(a);
            }
        }
    }

    static void openAppSettings(Activity a) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + a.getPackageName()));
            a.startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(a, "No se pudo abrir los ajustes de la app", Toast.LENGTH_SHORT).show();
        }
    }
}
