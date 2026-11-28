package com.dan.lauf;

import java.io.File;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Die Pferdebusse eines Szenarios (K3, Werkbuch HalligHooge 181), wie die Szenendatei sie nennt: die Strecken
 * ({@code kutschen.datei}, gerechnet vom Steuerhaus mit {@code --kutschen}), die Gespanne (Bauart und zwei Felle), die Fähren,
 * zu deren Ankunft eine Rundfahrt beginnt, die Saison (Ortszeit), die Abfahrt nach der Ankunft der Fähre und die Rückkehr
 * vor ihrer Abfahrt (s).
 */
public final class Kutschenangabe {
    public final File datei;
    /** Je Gespann: Bauart (lang, kurz), Fell links, Fell rechts. */
    public final List<String[]> gespanne = new ArrayList<>();
    /** Namen der Schwimmer, zu deren Ankunft gefahren wird; leer: alle mit Fahrplan. */
    public final List<String> faehren = new ArrayList<>();
    public MonthDay saisonVon = MonthDay.of(4, 1), saisonBis = MonthDay.of(10, 31);
    public ZoneId zone = ZoneId.of("Europe/Berlin");
    public double abfahrt = 600, zurueck = 900;

    public Kutschenangabe(File datei) { this.datei = datei; }

    /** Liegt der Tag in der Saison? */
    public boolean inSaison(java.time.LocalDate d) {
        MonthDay m = MonthDay.from(d);
        return !m.isBefore(saisonVon) && !m.isAfter(saisonBis);
    }
}
