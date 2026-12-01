package com.dan.physics.gang;

/**
 * Die Welt, in der ein {@link Geher} geht (HalligHooge Werkbuch 192, FG1): Boden, Hindernisse, Wasser und Belag am Ort.
 * Das Package kennt kein Gelände und keine Bühne; wer den Geher benutzt, füllt diese Schnittstelle aus seinen Daten
 * ({@code lauf.Gehwelt} aus Gelände, Brücken, Häusern und Gestaltkarte). Orte in m (Ost, Nord), Höhen in m.
 * <p>
 * Gerufen in dem Faden, der den Geher bewegt; mehrmals je Schritt. Die Antworten sollen sich zwischen zwei Aufrufen
 * eines Schritts nicht ändern.
 */
public interface Umwelt {
    /** Höhe des Bodens am Ort (m), auf einer Brücke das Deck. */
    double boden(double ost, double nord);

    /**
     * Kann ein Mensch hier stehen? Falsch, wenn ein Hindernis (Wand) näher liegt als {@code halbmesser}, der Ort in einem
     * Haus liegt oder der Boden gesperrt ist (Graben, Teich). Wasser der Tide zählt hier nicht, das regelt {@link #wasser}.
     */
    boolean begehbar(double ost, double nord, double halbmesser);

    /**
     * Wasser am Ort: {Tiefe über dem Boden (m), Strom nach Ost, Strom nach Nord (m/s)}; null oder Tiefe ≤ 0: trocken.
     * In der Tiefe steckt, was der Geher als Tiefe spüren soll (Spiegel minus Boden, dazu der halbe Seegang).
     */
    double[] wasser(double ost, double nord);

    /** Der Belag am Ort (nie null). */
    Belag belag(double ost, double nord);

    /**
     * Seit FG3 (Werkbuch 196, F335 A): der Wind am Ort in Kopfhöhe, wie er jetzt weht, mit der Böe: {nach Ost, nach Nord}
     * (m/s, wohin er weht); null: kein Wind.
     */
    default double[] wind(double ost, double nord) { return null; }
}
