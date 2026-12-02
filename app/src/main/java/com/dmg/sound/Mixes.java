package com.dmg.sound;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Listas sugeridas para la pantalla de búsqueda: momentos del día, géneros y,
 * si la persona dijo su edad, la música de sus propios años.
 *
 * Una lista no guarda canciones: guarda una búsqueda. Así siempre trae lo que
 * hay ahora en YouTube Music y no se queda vieja. El mismo catálogo está en la
 * versión de PC, con los mismos nombres y las mismas búsquedas.
 */
final class Mixes {

    /** Una lista sugerida: su nombre, una línea de ayuda y lo que busca. */
    static final class Mix {
        final String name;
        final String note;
        final String query;
        final int color;

        Mix(String name, String note, String query, int color) {
            this.name = name;
            this.note = note;
            this.query = query;
            this.color = color;
        }
    }

    private Mixes() {}

    // ------------------------------------------------------------- la edad

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("dmg_user", Context.MODE_PRIVATE);
    }
    /** 0 si no la ha dicho. */
    static int age(Context c) {
        return prefs(c).getInt("age", 0);
    }
    static void setAge(Context c, int age) {
        prefs(c).edit().putInt("age", Math.max(0, Math.min(110, age))).putBoolean("asked", true).apply();
    }
    /** true si ya se le preguntó alguna vez, diga lo que diga. */
    static boolean asked(Context c) {
        return prefs(c).getBoolean("asked", false);
    }
    static void markAsked(Context c) {
        prefs(c).edit().putBoolean("asked", true).apply();
    }
    static int thisYear() {
        return Calendar.getInstance().get(Calendar.YEAR);
    }

    // --------------------------------------------------------- el catálogo

    /** La música de sus años: la de cuando tenía 16 y la de su década. */
    static List<Mix> forYou(Context c) {
        List<Mix> out = new ArrayList<>();
        int age = age(c);
        int now = thisYear();
        out.add(new Mix("Lo nuevo", "Lo que suena este año",
                "éxitos " + now + " lo más nuevo", 0xFF0A84FF));
        if (age >= 13) {
            int born = now - age;
            int teen = Math.max(1960, Math.min(now, born + 16));
            int decade = Math.max(1960, Math.min((now / 10) * 10, ((born + 15) / 10) * 10));
            out.add(new Mix("Tus años", "Lo que sonaba cuando tenías 16",
                    "éxitos " + teen, 0xFFBF5AF2));
            out.add(new Mix("Tu década", "Lo mejor de los " + decade,
                    "lo mejor de los " + decade + " grandes éxitos", 0xFFFF9500));
            if (age >= 30) {
                out.add(new Mix("De tu infancia", "La música de cuando eras niño",
                        "éxitos " + Math.max(1960, born + 8), 0xFF34C759));
            }
        }
        return out;
    }

    /** Para qué está sonando: entrenar, trabajar, descansar, jugar… */
    static List<Mix> moments() {
        List<Mix> out = new ArrayList<>();
        out.add(new Mix("Deporte", "Para entrenar con todo",
                "música para entrenar gym motivación", 0xFFFF375F));
        out.add(new Mix("Trabajo", "Concentración, sin distraer",
                "música para concentrarse y trabajar instrumental", 0xFF64D2FF));
        out.add(new Mix("Descanso", "Para bajar revoluciones",
                "música relajante para descansar y dormir", 0xFF5E5CE6));
        out.add(new Mix("Gamer", "Electrónica para jugar",
                "música para jugar videojuegos electrónica", 0xFF30D158));
        out.add(new Mix("Fiesta", "Para prender la casa",
                "mix fiesta éxitos para bailar", 0xFFFF9F0A));
        out.add(new Mix("Carretera", "Para el camino",
                "música para viajar en carretera", 0xFFFFD60A));
        out.add(new Mix("Romántica", "Para dos",
                "baladas románticas en español", 0xFFFF2D55));
        out.add(new Mix("Estudio", "Fondo para leer",
                "lofi para estudiar concentración", 0xFF00C7BE));
        return out;
    }

    /** Los géneros de siempre. */
    static List<Mix> genres() {
        List<Mix> out = new ArrayList<>();
        out.add(new Mix("Clásicos del rock", "Los de toda la vida",
                "clásicos del rock grandes éxitos", 0xFFFF375F));
        out.add(new Mix("Rock en español", "De este lado",
                "rock en español clásicos", 0xFFFF9500));
        out.add(new Mix("Pop", "Lo que todos cantan",
                "pop éxitos", 0xFF0A84FF));
        out.add(new Mix("Techno", "Pista y luces",
                "techno set electrónica", 0xFF5E5CE6));
        out.add(new Mix("Reggaetón", "Perreo y calle",
                "reggaetón éxitos", 0xFFBF5AF2));
        out.add(new Mix("Salsa", "Clásica y brava",
                "salsa clásica grandes éxitos", 0xFF34C759));
        out.add(new Mix("Vallenato", "Acordeón y verso",
                "vallenato éxitos", 0xFFFFD60A));
        out.add(new Mix("Hip-hop", "Rimas",
                "hip hop en español", 0xFF64D2FF));
        out.add(new Mix("Baladas", "Para cantar con el alma",
                "baladas en español grandes éxitos", 0xFFFF2D55));
        out.add(new Mix("Electrónica", "Para moverse",
                "electrónica dance éxitos", 0xFF00C7BE));
        return out;
    }
}
