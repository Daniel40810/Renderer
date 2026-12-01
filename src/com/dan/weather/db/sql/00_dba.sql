-- com.dan.weather.db · Schema WETTER – Teil des Admins (Wetter-Werkbuch 6, W3; WF22 A)
-- Einmal als Admin (SYSTEM oder ein DBA) in PDBORCL ausführen, NACH dem Anlegen des Benutzers WETTER
-- (HalligHooge\db\WETTER.sql mit manage_user). Danach richtet com.dan.weather.db.Einrichten als WETTER alles Übrige ein.
--
-- Wie MDSYS: WETTER besitzt Tabellen, Sichten und das Paket WETTER_API; alle anderen Schemas sehen sie über öffentliche
-- Synonyme ohne Vorsatz („SELECT * FROM WE_ORT“, „WETTER_API.ORT_SETZEN(…)“), lesen mit SELECT (für PUBLIC) und
-- schreiben nur über WETTER_API (EXECUTE für PUBLIC). Die Synonyme dürfen vor den Objekten stehen.
-- Wachstumsgrenze (wie DB1): WETTER bekommt 2 GB auf seinem Tablespace, nicht mehr.
--
-- Zwei Wege (seit 01.12.2026): In PDBORCL hat der Admin WETTER stattdessen CREATE PUBLIC SYNONYM gegeben (Rechte über die
-- Rolle DB_CONNECT, Quota auf USERS); dann legt Einrichten die Synonyme als WETTER selbst an und dieses Skript ist nicht
-- nötig. Es bleibt der Weg für eine Datenbank, in der WETTER das Recht nicht bekommen soll.

GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE, CREATE VIEW, CREATE PROCEDURE, CREATE TRIGGER TO WETTER;

BEGIN
  FOR u IN (SELECT DEFAULT_TABLESPACE FROM DBA_USERS WHERE USERNAME = 'WETTER') LOOP
    EXECUTE IMMEDIATE 'ALTER USER WETTER QUOTA 2G ON ' || u.DEFAULT_TABLESPACE;
  END LOOP;
END;
/

CREATE OR REPLACE PUBLIC SYNONYM WE_SCHEMA FOR WETTER.WE_SCHEMA;
CREATE OR REPLACE PUBLIC SYNONYM WE_ORT FOR WETTER.WE_ORT;
CREATE OR REPLACE PUBLIC SYNONYM WE_SZENARIO FOR WETTER.WE_SZENARIO;
CREATE OR REPLACE PUBLIC SYNONYM WE_AUFZEICHNUNG FOR WETTER.WE_AUFZEICHNUNG;
CREATE OR REPLACE PUBLIC SYNONYM WE_STAND FOR WETTER.WE_STAND;
CREATE OR REPLACE PUBLIC SYNONYM WE_ROH FOR WETTER.WE_ROH;
CREATE OR REPLACE PUBLIC SYNONYM WE_ORT_V FOR WETTER.WE_ORT_V;
CREATE OR REPLACE PUBLIC SYNONYM WE_AUFZEICHNUNG_V FOR WETTER.WE_AUFZEICHNUNG_V;
CREATE OR REPLACE PUBLIC SYNONYM WETTER_API FOR WETTER.WETTER_API;
