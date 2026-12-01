package com.dan.weather.db;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Zerlegt die SQL-Skripte des Schemas WETTER ({@code /com/dan/weather/db/sql}) in Anweisungen, wie SQL Developer sie
 * ausführt (wie com.dan.store.Skript, das dieses Paket nicht kennen darf): Eine SQL-Anweisung endet mit ; am Zeilenende, ein
 * PL/SQL-Block (Trigger, Paket, BEGIN … END) mit einer Zeile, die nur / enthält. Kommentarzeilen (--) fallen weg.
 */
public final class Skript {
    private Skript() { }

    /** Eine Anweisung mit der Zeile, in der sie beginnt. */
    public record Anweisung(String sql, int zeile, boolean plsql) {
        public String kurz() {
            String f = sql.strip().split("\\R", 2)[0];
            return f.length() > 90 ? f.substring(0, 87) + " …" : f;
        }
    }

    private static final Pattern PLSQL = Pattern.compile("^(CREATE\\s+(OR\\s+REPLACE\\s+)?(TRIGGER|PROCEDURE|FUNCTION|PACKAGE|TYPE)\\b|BEGIN\\b|DECLARE\\b)",
            Pattern.CASE_INSENSITIVE);

    public static List<Anweisung> zerlegen(String text) {
        List<Anweisung> l = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int start = 0, no = 0;
        boolean pl = false;
        for (String raw : text.split("\\R", -1)) {
            no++;
            String z = raw.strip();
            if (cur.length() == 0) {
                if (z.isEmpty() || z.startsWith("--") || z.toUpperCase(Locale.ROOT).startsWith("SET ") || z.toUpperCase(Locale.ROOT).startsWith("PROMPT") || z.equals("/"))
                    continue;
                start = no;
                pl = PLSQL.matcher(z).find();
            }
            if (pl) {
                if (z.equals("/")) {
                    l.add(new Anweisung(cur.toString().strip(), start, true));
                    cur.setLength(0);
                    continue;
                }
                cur.append(raw).append('\n');
            } else {
                if (z.startsWith("--")) continue;
                if (z.endsWith(";")) {
                    cur.append(raw, 0, raw.lastIndexOf(';'));
                    l.add(new Anweisung(cur.toString().strip(), start, false));
                    cur.setLength(0);
                } else cur.append(raw).append('\n');
            }
        }
        if (cur.toString().strip().length() > 0) l.add(new Anweisung(cur.toString().strip(), start, pl));
        return l;
    }
}
