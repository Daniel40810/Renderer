"""
pferd_netz.py – Kaltblut für com.dan.physics.gespann aus „Low Poly Horse“ (twin97, Blend Swap 78140, CC0).

HalligHooge Werkbuch 178/179, K1 (F283 A): liest die .blend direkt (Format 2.7x, ohne Blender; Paket
blender-asset-tracer: pip install blender-asset-tracer), formt das Warmblut zum Kaltblut um, legt den Schweif in die
hängende Ruhelage, unterteilt einmal nach Catmull-Clark (mit den Gewichten) und schreibt pferd.netz:

  Kopf   "PFRD", int Version (1), int Knochen, int Ecken, int Dreiecke, float Widerristhöhe (m)
  je Knochen: short Länge + UTF-8 Name, int Eltern (-1), float[3] Kopf, float[3] Spitze, float[3] Bezug der Rolle (z-Achse)
  je Ecke:   float[3] Lage, float[3] Normale, byte[4] Knochen, float[4] Gewichte (Summe 1)
  je Dreieck: int[3] Ecken (gegen den Uhrzeigersinn von außen)

Raum des Körpers wie physics.auftrieb.Schiffbau: x vorn, y links, z oben, in m; z = 0 am Boden unter den Hufen, x = 0 in der
Mitte zwischen Vorder- und Hinterhufen. Aufruf:  python pferd_netz.py lowPolyHorse.blend ../../src/com/dan/physics/gespann/pferd.netz
"""
import sys, struct, pathlib
import numpy as np
from blender_asset_tracer import blendfile

WIDERRIST = 1.65          # m, Kaltblut (Rheinisch-Deutsches Kaltblut, Belgier 1,58–1,70) [G]
RUMPF_BREIT, RUMPF_TIEF = 1.40, 1.12     # Rumpf quer und hoch um die Wirbelsäule [G]
HALS_DICK = 1.40                          # Hals quer zur Achse [G]
KOPF_DICK = 1.10
BEIN_DICK, FESSEL_DICK = 1.55, 1.85       # Röhre und Fessel mit Behang [G]
BEIN_KUERZER, BAUCH = 0.86, -0.90         # Höhen unter BAUCH (Einheiten der Datei) gestaucht [G]
SCHWEIF_SENKEN = np.radians(62)           # Schweif aus der Waagerechten nach unten [G]

RUMPF = {'main', 'spine', 'spine.001', 'chest.l', 'chest.r', 'back', 'hip.l', 'hip.r', 'butt'}
HALS = {'neck', 'neck.001', 'neck.002', 'neck.003'}
KOPF = {'head', 'lip', 'jaw', 'ear.l', 'ear.r'}
BEINE = {s: [f'{n}.{s}' for n in ('frontShoulder', 'frontUpperLeg', 'frontCalf', 'frontAnkle')] +
            [f'{n}.{s}' for n in ('shoulder', 'thigh', 'backCalf', 'backAnkle')] for s in 'lr'}
FESSEL = {'frontAnkle.l', 'frontAnkle.r', 'backAnkle.l', 'backAnkle.r', 'frontCalf.l', 'frontCalf.r', 'backCalf.l', 'backCalf.r'}
SCHWEIF = ['tail', 'tail.001', 'tail.002', 'tail.003']
STEUER = ('frontLegIK', 'backLegIK', 'tailIK', 'pole')


def lies(pfad):
    bf = blendfile.open_cached(pathlib.Path(pfad))
    nm = lambda b: b.get((b'id', b'name'), as_str=True)[2:]
    obs = {nm(o): o for o in bf.find_blocks_from_code(b'OB')}
    order = []
    def walk(b):
        while b is not None:
            order.append(b)
            walk(b.get_pointer((b'childbase', b'first')))
            b = b.get_pointer(b'next')
    walk(obs['Armature'].get_pointer(b'data').get_pointer((b'bonebase', b'first')))
    idx = {b.addr_old: i for i, b in enumerate(order)}
    knochen = []
    for b in order:
        p = b.get_pointer(b'parent')
        m = np.array(b.get(b'arm_mat'), float).reshape(4, 4)
        knochen.append(dict(name=b.get(b'name', as_str=True), eltern=idx[p.addr_old] if p is not None else -1,
                            kopf=np.array(b.get(b'arm_head'), float), spitze=np.array(b.get(b'arm_tail'), float),
                            z=m[2, :3].copy()))
    gruppen = []
    g = obs['Cylinder'].get_pointer((b'defbase', b'first'))
    while g is not None:
        gruppen.append(g.get(b'name', as_str=True)); g = g.get_pointer(b'next')
    me = [m for m in bf.find_blocks_from_code(b'ME') if nm(m) == 'Cylinder'][0]
    nv, npoly = me.get(b'totvert'), me.get(b'totpoly')
    mv, mp, ml, dv = (me.get_pointer(k) for k in (b'mvert', b'mpoly', b'mloop', b'dvert'))
    V = np.array([mv.get(b'co', array_index=i) for i in range(nv)], float)
    loops = [ml.get(b'v', array_index=i) for i in range(me.get(b'totloop'))]
    F = [loops[mp.get(b'loopstart', array_index=i):][:mp.get(b'totloop', array_index=i)] for i in range(npoly)]
    W = np.zeros((nv, len(gruppen)))
    for i in range(nv):
        tw, a = dv.get(b'totweight', array_index=i), dv.get(b'dw', array_index=i)
        if tw and a:
            blk = bf.dereference_pointer(a)
            for k in range(tw):
                W[i, blk.get(b'def_nr', array_index=k)] += blk.get(b'weight', array_index=k)
    return knochen, gruppen, V, F, W


def auf_strecke(p, a, b):
    """Fußpunkt von p auf der Strecke a-b (Zeilen)."""
    ab = b - a
    t = np.clip(((p - a) @ ab) / max(ab @ ab, 1e-12), 0, 1)
    return a + np.outer(t, ab) if p.ndim == 2 else a + t * ab


def umformen(knochen, gruppen, V, W):
    """Warmblut → Kaltblut. Ecken: je Knochen eine Verformung, nach den Gewichten gemischt; Gelenke mit derselben Regel."""
    kn = {k['name']: k for k in knochen}
    # Gewichte auf Knochen (ohne die Gruppe „Group“), normiert
    G = {g: W[:, i] for i, g in enumerate(gruppen) if g in kn}
    summe = sum(G.values()) + 1e-12
    G = {g: w / summe for g, w in G.items()}
    # Wirbelsäule als Linienzug in (y, z) für den Rumpf
    wirbel = np.array(sorted({tuple(kn[n][e][1:]) for n in ('spine', 'spine.001', 'back', 'butt') for e in ('kopf', 'spitze')}))
    def wirbel_z(y): return np.interp(y, wirbel[:, 0], wirbel[:, 1])
    def rumpf(p):
        q = p.copy()
        q[..., 0] *= RUMPF_BREIT
        zc = wirbel_z(p[..., 1]); q[..., 2] = zc + (p[..., 2] - zc) * RUMPF_TIEF
        return q
    # Beine rücken mit dem Rumpf nach außen: um die Verschiebung ihres oberen Gelenks
    wurzel = {'frontShoulder': 'frontShoulder', 'shoulder': 'shoulder'}
    def bein_schub(name):
        seite = name.split('.')[-1]
        vorn = name.startswith(('frontShoulder', 'frontUpperLeg', 'frontCalf', 'frontAnkle'))
        w = kn[('frontShoulder.' if vorn else 'shoulder.') + seite]['kopf']
        return rumpf(w) - w
    def radial(p, k, f, f_unten=None):
        a, b = kn[k]['kopf'], kn[k]['spitze']
        fp = auf_strecke(p, a, b)
        if f_unten is not None:      # Fessel: zur Spitze hin stärker (Behang)
            ab = b - a; t = np.clip(((p - a) @ ab) / (ab @ ab), 0, 1)
            f = f + (f_unten - f) * np.clip((t - 0.35) / 0.65, 0, 1)
            f = f[:, None]
        return fp + (p - fp) * f
    neu = np.zeros_like(V)
    ohne = summe < 1e-6                       # Ecken ohne Knochen bleiben, wie sie sind
    for g, w in G.items():
        if not w.any(): continue
        if g in RUMPF: q = rumpf(V)
        elif g in HALS: q = radial(V, g, HALS_DICK)
        elif g in KOPF: q = radial(V, 'head', KOPF_DICK) if g == 'head' else V.copy()
        elif g in SCHWEIF: q = V.copy()
        else:
            s = bein_schub(g)
            fu = FESSEL_DICK if g.startswith(('frontAnkle', 'backAnkle')) else (BEIN_DICK * 1.08 if g in FESSEL else None)
            q = radial(V, g, BEIN_DICK, fu) + s
        neu += w[:, None] * q
    neu[ohne] = V[ohne]
    # Gelenke
    for k in knochen:
        n = k['name']
        if n.startswith(STEUER): continue
        for e in ('kopf', 'spitze'):
            p = k[e]
            if n in RUMPF and not n.startswith(('chest', 'hip')): k[e] = rumpf(p)
            elif n.startswith(('chest', 'hip')): k[e] = rumpf(p) if e == 'kopf' else p + bein_schub(('frontShoulder.' if n.startswith('chest') else 'shoulder.') + n[-1])
            elif any(n in v for v in BEINE.values()): k[e] = p + bein_schub(n)
    return neu


def beine_stauchen(P):
    q = P.copy()
    z = q[..., 2]
    q[..., 2] = np.where(z < BAUCH, BAUCH + (z - BAUCH) * BEIN_KUERZER, z)
    return q


def schweif_senken(knochen, V, W, gruppen):
    kn = {k['name']: k for k in knochen}
    o = kn['tail']['kopf'].copy()
    c, s = np.cos(SCHWEIF_SENKEN), np.sin(SCHWEIF_SENKEN)
    def dreh(p):          # um die x-Achse durch o, nach unten (Schweif zeigt nach +y)
        d = p - o
        return o + np.stack([d[..., 0], c * d[..., 1] + s * d[..., 2], -s * d[..., 1] + c * d[..., 2]], -1)
    w = sum(W[:, gruppen.index(n)] for n in SCHWEIF if n in gruppen)
    tot = W[:, [i for i, g in enumerate(gruppen) if g != 'Group']].sum(1) + 1e-12
    a = np.clip(w / tot, 0, 1)[:, None]
    V = V * (1 - a) + dreh(V) * a
    for n in SCHWEIF:
        kn[n]['kopf'], kn[n]['spitze'] = dreh(kn[n]['kopf']), dreh(kn[n]['spitze'])
        kn[n]['z'] = dreh(o + kn[n]['z']) - o
    return V


def catmull_clark(V, F, A):
    """Eine Stufe Catmull-Clark für reine Vierecke; A: Merkmale je Ecke (werden wie die Lage gemittelt)."""
    F = np.array(F)
    X = np.hstack([V, A])
    nv, nf = len(V), len(F)
    fp = X[F].mean(1)
    kanten = {}
    for fi, f in enumerate(F):
        for k in range(4):
            a, b = f[k], f[(k + 1) % 4]
            kanten.setdefault((min(a, b), max(a, b)), []).append(fi)
    kl = list(kanten.keys()); ki = {e: i for i, e in enumerate(kl)}
    ep = np.zeros((len(kl), X.shape[1]))
    for i, (a, b) in enumerate(kl):
        fs = kanten[(a, b)]
        ep[i] = (X[a] + X[b] + fp[fs].sum(0)) / (2 + len(fs)) if len(fs) == 2 else (X[a] + X[b]) / 2
    # Eckpunkte
    nachbar_f = [[] for _ in range(nv)]; nachbar_e = [[] for _ in range(nv)]
    for fi, f in enumerate(F):
        for v in f: nachbar_f[v].append(fi)
    for (a, b) in kl:
        nachbar_e[a].append((a, b)); nachbar_e[b].append((a, b))
    vp = X.copy()
    for v in range(nv):
        es = nachbar_e[v]; rand = [e for e in es if len(kanten[e]) == 1]
        if rand:                                  # Rand: nur die beiden Nachbarn auf dem Rand
            nb = [e[0] if e[1] == v else e[1] for e in rand]
            vp[v] = 0.75 * X[v] + 0.125 * (X[nb[0]] + X[nb[-1]])
            continue
        n = len(es)
        Fm = fp[nachbar_f[v]].mean(0)
        R = np.mean([(X[a] + X[b]) / 2 for a, b in es], 0)
        vp[v] = (Fm + 2 * R + (n - 3) * X[v]) / n
    neu = np.vstack([vp, ep, fp])
    E0, F0 = nv, nv + len(kl)
    Q = []
    for fi, f in enumerate(F):
        for k in range(4):
            a, b, z = f[k], f[(k + 1) % 4], f[(k + 3) % 4]
            Q.append([a, E0 + ki[(min(a, b), max(a, b))], F0 + fi, E0 + ki[(min(z, a), max(z, a))]])
    return neu[:, :3], Q, neu[:, 3:]


def normalen(V, T):
    N = np.zeros_like(V)
    n = np.cross(V[T[:, 1]] - V[T[:, 0]], V[T[:, 2]] - V[T[:, 0]])
    for k in range(3): np.add.at(N, T[:, k], n)
    return N / np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-12)


def bauch_von_beinen_loesen(knochen, gruppen, V, W):
    """Die Datei hängt die Mitte des Bauchs zum Teil an Ober- und Unterarm und an die Oberschenkel beider Seiten; beim
    Gehen schwingen die Seiten gegeneinander und zerren den Bauch. Gewichte der Beinglieder (ohne Schulterblatt und
    Becken) nach dem Abstand zur Mitte auf der eigenen Seite ausblenden: 0 innerhalb 25 %, voll ab 60 % des seitlichen Abstands der Beine [G]."""
    kn = {k['name']: k for k in knochen}
    xl = abs(kn['frontShoulder.l']['kopf'][0])
    W = W.copy()
    for s in 'lr':
        ax = V[:, 0] if s == 'l' else -V[:, 0]           # auf der eigenen Seite (links: x > 0 in der Datei)
        t = np.clip((ax - 0.25 * xl) / (0.35 * xl), 0, 1)
        f = t * t * (3 - 2 * t)
        for g in BEINE[s]:
            if g in gruppen:
                j = gruppen.index(g)
                weg = W[:, j] * (1 - f)
                W[:, j] -= weg
                # das Abgenommene trägt der Rumpf: vorn die Brustwirbel (spine), hinten die Lende (back)
                W[:, gruppen.index('spine')] += np.where(V[:, 1] < kn['back']['kopf'][1], weg, 0)
                W[:, gruppen.index('back')] += np.where(V[:, 1] >= kn['back']['kopf'][1], weg, 0)
    return W


def bauen(pfad):
    knochen, gruppen, V, F, W = lies(pfad)
    W = bauch_von_beinen_loesen(knochen, gruppen, V, W)
    V = schweif_senken(knochen, V, W, gruppen)
    V = umformen(knochen, gruppen, V, W)
    V = beine_stauchen(V)
    for k in knochen:
        k['kopf'], k['spitze'] = beine_stauchen(k['kopf']), beine_stauchen(k['spitze'])
    V, Q, W = catmull_clark(V, F, W)
    W = bauch_von_beinen_loesen(knochen, gruppen, V, W)       # noch einmal: die Mittelung hat Reste in die Mitte getragen
    # in den Raum des Körpers: x vorn = −y, y links = +x, z oben; Boden, Mitte, Maßstab
    def raum(p): return np.stack([-p[..., 1], p[..., 0], p[..., 2]], -1)
    V = raum(V)
    for k in knochen:
        k['kopf'], k['spitze'], k['z'] = raum(k['kopf']), raum(k['spitze']), raum(k['z'])
    kn = {k['name']: k for k in knochen}
    boden = V[:, 2].min()
    hufe = [kn[n]['spitze'] for n in ('frontAnkle.l', 'frontAnkle.r', 'backAnkle.l', 'backAnkle.r')]
    mitte_x = np.mean([h[0] for h in hufe])
    # Widerrist: höchster Punkt der Rückenlinie über dem oberen Ende der Schulterblätter (± 0,1 Einheiten längs, nahe der Mitte)
    xs = kn['chest.l']['kopf'][0]
    ruecken = V[(np.abs(V[:, 0] - xs) < 0.1 / 0.37) & (np.abs(V[:, 1]) < 0.08 / 0.37)]
    m = WIDERRIST / (ruecken[:, 2].max() - boden)
    o = np.array([mitte_x, 0, boden])
    V = (V - o) * m
    for k in knochen:
        k['kopf'], k['spitze'] = (k['kopf'] - o) * m, (k['spitze'] - o) * m
        k['z'] = k['z'] / max(np.linalg.norm(k['z']), 1e-12)
    T = np.array([[q[0], q[1], q[2]] for q in Q] + [[q[0], q[2], q[3]] for q in Q])
    # Gewichte: Gruppen → Knochen, höchstens vier, normiert
    zuk = {g: i for i, g in enumerate(gruppen)}
    kidx = {k['name']: i for i, k in enumerate(knochen)}
    spalten = [(zuk[g], kidx[g]) for g in gruppen if g in kidx]
    WB = np.zeros((len(V), len(knochen)))
    for gi, bi in spalten: WB[:, bi] = W[:, gi]
    WB = np.maximum(WB, 0)
    top = np.argsort(-WB, 1)[:, :4]
    tw = np.take_along_axis(WB, top, 1)
    tw[tw < 0.02] = 0
    tw /= np.maximum(tw.sum(1, keepdims=True), 1e-12)
    N = normalen(V, T)
    # Außen? Normalen sollen vom Schwerpunkt der Querschnitte weg zeigen: prüfen über das Volumen (Vorzeichen)
    vol = np.einsum('ij,ij->i', V[T[:, 0]], np.cross(V[T[:, 1]], V[T[:, 2]])).sum() / 6
    if vol < 0:
        T = T[:, [0, 2, 1]]; N = -N
    return knochen, V, N, top, tw, T, abs(vol) * 1.0


def schreiben(datei, knochen, V, N, top, tw, T):
    with open(datei, 'wb') as f:
        f.write(b'PFRD'); f.write(struct.pack('<iiiif', 1, len(knochen), len(V), len(T), WIDERRIST))
        for k in knochen:
            n = k['name'].encode('utf-8')
            f.write(struct.pack('<h', len(n))); f.write(n)
            f.write(struct.pack('<i9f', k['eltern'], *k['kopf'], *k['spitze'], *k['z']))
        for i in range(len(V)):
            f.write(struct.pack('<6f4B4f', *V[i], *N[i], *top[i].astype(int), *tw[i]))
        f.write(np.asarray(T, '<i4').tobytes())


if __name__ == '__main__':
    kn, V, N, top, tw, T, vol = bauen(sys.argv[1])
    schreiben(sys.argv[2], kn, V, N, top, tw, T)
    print(f'pferd.netz: {len(kn)} Knochen, {len(V)} Ecken, {len(T)} Dreiecke; Länge {V[:,0].max()-V[:,0].min():.2f} m, '
          f'Breite {V[:,1].max()-V[:,1].min():.2f} m, Höhe {V[:,2].max():.2f} m, Volumen {vol:.3f} m³')
