package com.dan.physics.gang;

/**
 * Wie man unterwegs ist (HalligHooge Werkbuch 194, F327 A): zu Fuß oder mit dem Fahrrad. Das Rad fährt nur auf Wegen
 * ({@link Belag#WEG}, {@link Belag#GRASWEG}), vorwärts und im Trockenen; sonst wird es geschoben, und es gilt das Gehen.
 */
public enum Gangart {
    FUSS, RAD
}
