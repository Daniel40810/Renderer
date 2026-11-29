#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
trawler_netz.py – Baumkurrenkutter aus „Trawler Boa Activity G“ (Werkbuch HalligHooge 189) als Netz für render.schwimmer.

Quelle: Sketchfab, ZapupaNekra, „Trawler Boa Activity G“ (CC BY 4.0, laut Beschreibung „from Fishing Planet“),
https://sketchfab.com/3d-models/trawler-boa-activity-g-f371d3fedf104d76bc4ffeb918a41af3
Die Daten bleiben lokal (HalligHooge\\daten, nicht im Repo).

Aufruf:  python trawler_netz.py <ZIP von Sketchfab> <Zielordner>
Ergebnis im Zielordner:
  trawler.netz        Netz (Little Endian): Kennung "TRAWLER1", int Materialien, int Scheitel, int Breite und Höhe des Atlas,
                      float Maßstab, dann je Material 8 float, je Scheitel 12 float (wie physics.auftrieb.Schiffbau)
  trawler_atlas.png   Atlas (sRGB, RGBA) mit Mip-Stufen in Packung: Stufe 0 oben links, die weiteren darunter nebeneinander
  LIZENZ.txt          Quelle und Namensnennung

Raum des Körpers wie Schiffbau: x vorn, y Backbord, z oben ab der Unterkante. Das Modell hat Z oben und den Bug bei −Y:
  x = −(Y − Y_MITTE)·s,  y = X·s,  z = (Z − Z_UNTEN)·s  mit s = MASSSTAB [G].
Teile: Rumpf, Aufbau und Masten (trawler_base) immer; Bäume, Takelage und Netze (trawler_nets_op) nur beim Fischen; die fünf
Positionslichter der Datei entfallen (die Lichter zeichnet render.schwimmer.Lichterbild).
Materialien: Art 6 Textur (Albedo aus dem Atlas), Art 7 Textur mit Durchsicht (Netz). Albedo R, G = Ursprung der Stufe 0 im
Atlas (Anteil), B = Größe der Stufe 0 (Anteil der Breite); Glanz; Wert 7 (b.w) = Teil (1: nur beim Fischen).
Beide Teile nehmen die grüne Textur Image_0 (dieselbe Aufteilung wie die blaue Image_1; F308 A: grün).
"""
import io
import struct
import sys
import zipfile
import xml.etree.ElementTree as ET

import numpy as np
from PIL import Image

MASSSTAB = 0.5          # [G] Rumpf 44,5 → 22,3 m, Breite 12,6 → 6,3 m (Eurokutter)
Y_MITTE = 1.25          # Mitte der Wasserlinie (Bug bei −20, Heck bei +22,5)
Z_UNTEN = -5.0          # Unterkante des Rumpfs mittschiffs (die Kielschräge achtern reicht bis −6)
HULL = 2048             # F310 A
NETZ = 1024
NS = {'c': 'http://www.collada.org/2005/11/COLLADASchema'}


def lies_zip(pfad):
    z = zipfile.ZipFile(pfad)
    innen = [n for n in z.namelist() if n.lower().endswith('.zip')]
    if innen:
        z = zipfile.ZipFile(io.BytesIO(z.read(innen[0])))
    dae = [n for n in z.namelist() if n.lower().endswith('.dae')][0]
    bilder = {n.split('/')[-1]: z.read(n) for n in z.namelist() if n.lower().endswith('.png')}
    return z.read(dae), bilder


def srgb_zu_linear(c):
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def linear_zu_srgb(c):
    c = np.clip(c, 0, 1)
    return np.where(c <= 0.0031308, c * 12.92, 1.055 * np.power(c, 1 / 2.4) - 0.055)


def stufen(img, groesse):
    """Mip-Stufen (Liste von float-Arrays RGBA, Farbe linear gemittelt, Alpha linear)."""
    a = np.asarray(img.convert('RGBA').resize((groesse, groesse), Image.LANCZOS), dtype=np.float64) / 255.0
    lin = np.concatenate([srgb_zu_linear(a[..., :3]), a[..., 3:]], axis=2)
    l = [lin]
    while l[-1].shape[0] > 1:
        p = l[-1]
        h = p.shape[0] // 2
        # Farbe nach Alpha gewichtet mitteln, damit durchsichtige Stellen nicht abfärben
        q = p.reshape(h, 2, h, 2, 4)
        al = q[..., 3:]
        w = al.sum(axis=(1, 3))
        col = (q[..., :3] * al).sum(axis=(1, 3)) / np.maximum(w, 1e-6)
        col = np.where(w > 1e-6, col, q[..., :3].mean(axis=(1, 3)))
        l.append(np.concatenate([col, al.mean(axis=(1, 3))], axis=2))
    return l


def packe(atlas, ls, x0, y0):
    s = ls[0].shape[0]
    for i, p in enumerate(ls):
        if i == 0:
            x, y = x0, y0
        else:
            x, y = x0 + int(round(s * (1 - 2.0 ** (1 - i)))), y0 + s
        n = p.shape[0]
        atlas[y:y + n, x:x + n] = p


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(1)
    dae, bilder = lies_zip(sys.argv[1])
    ziel = sys.argv[2]
    import os
    os.makedirs(ziel, exist_ok=True)
    root = ET.fromstring(dae)
    # Atlas 3072 × 3072: Rumpf (2048, Stufen darunter) links, Netz (1024) rechts
    W, H = HULL + NETZ, HULL + HULL // 2
    atlas = np.zeros((H, W, 4))
    packe(atlas, stufen(Image.open(io.BytesIO(bilder['Image_0.001.png'])), HULL), 0, 0)
    packe(atlas, stufen(Image.open(io.BytesIO(bilder['Image_2.001.png'])), NETZ), HULL, 0)
    rgb = linear_zu_srgb(atlas[..., :3])
    out = np.concatenate([rgb, np.clip(atlas[..., 3:], 0, 1)], axis=2)
    Image.fromarray((out * 255 + 0.5).astype(np.uint8), 'RGBA').save(os.path.join(ziel, 'trawler_atlas.png'), optimize=True)

    # Materialien: 0 Rumpf (Textur), 1 Bäume und Takelage (Textur, nur fischend), 2 Netz (Durchsicht, nur fischend)
    def mat(x0, y0, s, art, glanz, teil):
        return [x0 / W, y0 / H, s / W, art, glanz, 0, 0, teil]
    mats = [mat(0, 0, HULL, 6, 0.15, 0), mat(0, 0, HULL, 6, 0.12, 1), mat(HULL, 0, NETZ, 7, 0.0, 1)]
    welches = {'Trawler_green_mat-material': 0, 'Trawler_blue_mat_001-material': 1, 'FV_fishing_net_mat_001-material': 2}

    sch = []
    zahl = {0: 0, 1: 0, 2: 0}
    for g in root.findall('.//c:geometry', NS):
        m = g.find('c:mesh', NS)
        srcs = {s.get('id'): s for s in m.findall('c:source', NS)}
        vid = m.find('c:vertices', NS)
        pos = np.array(srcs[vid.find('c:input', NS).get('source')[1:]].find('c:float_array', NS).text.split(), float).reshape(-1, 3)
        for p in m.findall('c:triangles', NS):
            mi = welches.get(p.get('material'))
            if mi is None:
                continue                                                   # Positionslichter
            inp = p.findall('c:input', NS)
            st = max(int(i.get('offset')) for i in inp) + 1
            idx = np.array(p.find('c:p', NS).text.split(), int).reshape(-1, st)
            off = {i.get('semantic'): i for i in inp}
            P = pos[idx[:, int(off['VERTEX'].get('offset'))]]
            if 'NORMAL' in off:
                nr = np.array(srcs[off['NORMAL'].get('source')[1:]].find('c:float_array', NS).text.split(), float).reshape(-1, 3)
                N = nr[idx[:, int(off['NORMAL'].get('offset'))]]
            else:
                N = np.zeros_like(P)
            uv = np.array(srcs[off['TEXCOORD'].get('source')[1:]].find('c:float_array', NS).text.split(), float).reshape(-1, 2)
            U = uv[idx[:, int(off['TEXCOORD'].get('offset'))]]
            # in den Raum des Körpers
            x = -(P[:, 1] - Y_MITTE) * MASSSTAB
            y = P[:, 0] * MASSSTAB
            z = (P[:, 2] - Z_UNTEN) * MASSSTAB
            nx, ny, nz = -N[:, 1], N[:, 0], N[:, 2]
            # Spiegelung? x = −Y und y = X ist eine Drehung (Determinante +1): der Umlauf bleibt
            n = len(x)
            for i in range(n):
                sch.extend([x[i], y[i], z[i], mi, nx[i], ny[i], nz[i], 0.0, U[i, 0], U[i, 1], 0.0, 0.0])
            zahl[mi] += n // 3
    sch = np.array(sch, dtype='<f4')
    mats = np.array(mats, dtype='<f4').ravel()
    with open(os.path.join(ziel, 'trawler.netz'), 'wb') as f:
        f.write(b'TRAWLER1')
        f.write(struct.pack('<iiiif', len(mats) // 8, len(sch) // 12, W, H, MASSSTAB))
        f.write(mats.tobytes())
        f.write(sch.tobytes())
    xyz = sch.reshape(-1, 12)[:, :3]
    with open(os.path.join(ziel, 'LIZENZ.txt'), 'w', encoding='utf-8') as f:
        f.write('Modell: "Trawler Boa Activity G" von ZapupaNekra (https://sketchfab.com/ZapupaNekra),\n'
                'https://sketchfab.com/3d-models/trawler-boa-activity-g-f371d3fedf104d76bc4ffeb918a41af3\n'
                'Lizenz: Creative Commons Attribution 4.0 (CC BY 4.0), https://creativecommons.org/licenses/by/4.0/\n'
                'Geändert: auf 50 % verkleinert, Positionslichter entfernt, Texturen auf 2048 bzw. 1024 Bildpunkte verkleinert und\n'
                'mit Mip-Stufen in einen Atlas gepackt, die blaue Textur der Bäume durch die grüne ersetzt (Werkbuch HalligHooge 189).\n'
                'Laut Beschreibung auf Sketchfab stammt das Modell aus dem Spiel "Fishing Planet"; die Daten bleiben lokal.\n')
    print('Netz: %d Dreiecke (Rumpf %d, Bäume und Takelage %d, Netz %d), Atlas %d × %d' % (len(sch) // 36, zahl[0], zahl[1], zahl[2], W, H))
    print('Kasten im Körper: x %.2f … %.2f, y %.2f … %.2f, z %.2f … %.2f m' % (
        xyz[:, 0].min(), xyz[:, 0].max(), xyz[:, 1].min(), xyz[:, 1].max(), xyz[:, 2].min(), xyz[:, 2].max()))


if __name__ == '__main__':
    main()
