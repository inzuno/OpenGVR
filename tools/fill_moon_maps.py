#!/usr/bin/env python3
"""Complète les cartes d'astres là où aucune sonde n'a rien photographié, et les recentre.

Zones manquantes : teinte interpolée sur la sphère depuis les bords connus, plus le relief de morceaux de
la vraie surface, déplacés par rotation de la sphère (donc sans étirement aux pôles). Surface IMAGINÉE.
Recentrage : l'appli attend la longitude 0 au centre de l'image ; les cartes d'Europe, Ganymède, Titan,
Encelade et Pluton ont la longitude 180 au centre (vérifié sur Pwyll, Osiris, Dunyazad, Spoutnik...).

Usage : fill_moon_maps.py <sources> <sortie> [astres...]
Sources : cartes d'origine (git show 82c8117:star/src/main/assets/planetes/europe.jpg...) et
pluton_nasa.jpg (NASA PIA19956) ; pluton.jpg = sortie de make_pluto_fill.py. Ne pas relancer sur des cartes déjà traitées. (numpy, scipy, Pillow)"""
import os
import sys
import numpy as np
from PIL import Image
from scipy import ndimage as nd

W, H = 2048, 1024
CENTRE_180 = {'europe', 'ganymede', 'titan', 'encelade', 'pluton'}
LON, LAT = np.meshgrid((np.arange(W) + .5) / W * 2 * np.pi - np.pi, np.pi / 2 - (np.arange(H) + .5) / H * np.pi)
P = np.stack([np.cos(LAT) * np.cos(LON), np.cos(LAT) * np.sin(LON), np.sin(LAT)], -1).astype(np.float32)
MODE = ('nearest', 'wrap')


def blur(x, s):
    return nd.gaussian_filter(x.astype(np.float32), (s, s) + (0,) * (x.ndim - 2), mode=MODE + ('nearest',) * (x.ndim - 2))


def big(m, size):
    """Garde les taches d'au moins size pixels (carte doublée pour la jointure)."""
    l, n = nd.label(np.hstack([m, m]))
    c = np.bincount(l.ravel())
    c[0] = 0
    k = (c >= size)[l]
    return k[:, :W] | k[:, W:]


def holes(name, a):
    mx = a.max(2)
    if name == 'pluton':
        m = big(nd.binary_opening(a.sum(2) <= 12, iterations=3), 3000)
    else:
        m = big(nd.binary_opening(mx < 9, iterations=2), 150) if name != 'encelade' else np.zeros((H, W), bool)
    if name in ('charon', 'titan', 'europe'):   # aplats gris de remplissage
        g = a.mean(2)
        sd = np.sqrt(np.maximum(nd.uniform_filter(g * g, 9, mode=MODE) - nd.uniform_filter(g, 9, mode=MODE) ** 2, 0))
        m |= nd.binary_dilation(big(sd < .35, 1500), iterations=4)
    if name == 'ganymede':   # liserés noirs trop fins pour l'ouverture, aux pôles
        m |= (mx < 25) & (abs(LAT) > np.radians(80))
    if m.any():
        m = nd.binary_dilation(m, iterations=22 if name == 'pluton' else 6)   # Pluton : bord bleui de la photo
    e = {'callisto': 5, 'ganymede': 2}.get(name, 0)   # couture à la jointure
    if e:
        m[:, :e] = m[:, -e:] = True
    return m


def frame(c, ang):
    """Repère orthonormé (3x3, lignes) d'axe c, tourné de ang."""
    u = np.cross(c, [0, 0, 1.] if abs(c[2]) < .9 else [1., 0, 0])
    u /= np.linalg.norm(u)
    v = np.cross(c, u)
    return np.stack([c, np.cos(ang) * u + np.sin(ang) * v, -np.sin(ang) * u + np.cos(ang) * v])


def fill(name, a, m, rng, old=None):
    known = ~m
    k = known.astype(np.float32)
    S = 26
    low = blur(a * k[..., None], S) / np.maximum(blur(k, S), 1e-3)[..., None]
    hf = a - low
    # Teinte : moyenne pondérée par la distance sur la sphère
    ys, xs = np.nonzero(known)
    p = np.cos(LAT[ys, xs])
    pick = rng.choice(len(ys), 5000, p=p / p.sum())
    sp, sc = P[ys[pick], xs[pick]], blur(a * k[..., None], 6)[ys[pick], xs[pick]] / np.maximum(blur(k, 6)[ys[pick], xs[pick]], .05)[:, None]
    q = P[2::4, 2::4].reshape(-1, 3)
    base = np.empty((len(q), 3), np.float32)
    for i in range(0, len(q), 4096):
        ang = np.arccos(np.clip(q[i:i + 4096] @ sp.T, -1, 1))
        w = 1 / (ang + .03) ** 3
        base[i:i + 4096] = (w @ sc) / w.sum(1, keepdims=True)
    base = nd.zoom(base.reshape(H // 4, W // 4, 3), (4, 4, 1), order=1, mode='nearest', grid_mode=True)
    base = blur(base, 5)
    if old is not None:
        # Grandes teintes du remplissage de make_pluto_fill.py, raccordées à celles du bord de la photo
        h = nd.binary_erosion(m, iterations=34, border_value=1).astype(np.float32)
        lo = blur(old * h[..., None], 34) / np.maximum(blur(h, 34), 1e-4)[..., None]
        dist = nd.distance_transform_edt(np.hstack([m] * 3))[:, W:2 * W]
        t = np.exp(-(dist / 60) ** 2)[..., None]
        base = base * t + lo * (1 - t)
    # Relief : calottes prises dans les zones nettes et entièrement connues
    R = np.radians(11)
    sharp = np.sqrt(blur((hf.mean(2) * k) ** 2, 30))
    far = nd.distance_transform_edt(np.hstack([known] * 3))[:, W:2 * W] > np.degrees(R) / 180 * H * 1.6
    ok = far & (abs(LAT) < np.radians(48))
    if ok.sum() < 2000:
        ok = far
    v = sharp[ok]
    ok &= (sharp >= np.percentile(v, 45)) & (sharp <= np.percentile(v, 88))
    cy, cx = np.nonzero(ok)
    n = 1400
    i = np.arange(n) + .5
    z = 1 - 2 * i / n
    t = np.pi * (1 + 5 ** .5) * i
    F = np.stack([np.sqrt(1 - z * z) * np.cos(t), np.sqrt(1 - z * z) * np.sin(t), z], -1)
    need = nd.binary_dilation(m, iterations=14)
    acc = np.zeros((H, W, 3), np.float32)
    w2 = np.zeros((H, W), np.float32)
    for c in F:
        d = P @ c.astype(np.float32)
        yy, xx = np.nonzero((d > np.cos(R)) & need)
        if not len(yy):
            continue
        j = rng.integers(len(cy))
        M = frame(c, 0).T @ frame(P[cy[j], cx[j]].astype(float), rng.uniform(-.5, .5))
        s = P[yy, xx] @ M
        sx = (np.arctan2(s[:, 1], s[:, 0]) + np.pi) / (2 * np.pi) * W - .5
        sy = (np.pi / 2 - np.arcsin(np.clip(s[:, 2], -1, 1))) / np.pi * H - .5
        w = np.clip(1 - np.arccos(np.clip(d[yy, xx], -1, 1)) / R, 0, 1)
        w = (w * w * (3 - 2 * w)) ** 1.5
        for ch in range(3):
            acc[yy, xx, ch] += w * nd.map_coordinates(hf[..., ch], [sy, sx], order=1, mode='grid-wrap')
        w2[yy, xx] += w * w
    synth = base + acc / np.sqrt(np.maximum(w2, 1e-6))[..., None] * (.5 if old is not None else 1)
    return join(a, synth, known, k, 16 if old is not None else 2 if m.mean() < .012 else 9)


def join(a, synth, known, k, b):
    al = np.where(known, np.clip((blur(k, b) - .5) * 2.1, 0, 1), 0)[..., None]
    al = al * al * (3 - 2 * al)
    return a * al + synth * (1 - al)


src, out = sys.argv[1:3]
for name in sys.argv[3:] or ('triton', 'charon', 'callisto', 'ganymede', 'europe', 'titan', 'encelade', 'pluton'):
    im = Image.open(os.path.join(src, 'pluton_nasa.jpg' if name == 'pluton' else name + '.jpg')).convert('RGB')
    a = np.asarray(im.resize((W, H), Image.LANCZOS) if im.size != (W, H) else im).astype(np.float32)
    if name == 'charon':   # mouchetures grises (remplissage) dans la tache sombre du pôle nord
        n = H // 7
        g = a[:n].mean(2)
        med = nd.median_filter(np.pad(g, ((0, 0), (30, 30)), 'wrap'), 61, mode='nearest')[:, 30:-30]
        t = nd.binary_dilation((g > med + 18) & (med < 45), iterations=3)
        a[:n][t] = med[t][:, None]
    m = holes(name, a)
    old = None
    if name == 'pluton':
        old = np.asarray(Image.open(os.path.join(src, 'pluton.jpg')).convert('RGB')).astype(np.float32)
    if m.any():
        a = fill(name, a, m, np.random.default_rng(7), old)
    if name in CENTRE_180:
        a = np.roll(a, W // 2, 1)
        m = np.roll(m, W // 2, 1)
    r = Image.fromarray(np.clip(a + .5, 0, 255).astype(np.uint8))
    r.save(os.path.join(out, name + '.jpg'), quality=90)
    os.makedirs(os.path.join(out, 'mini'), exist_ok=True)
    r.resize((512, 256), Image.LANCZOS).save(os.path.join(out, 'mini', name + '.jpg'), quality=85)
    Image.fromarray(m).save(os.path.join(out, name + '_masque.png'))
    print(name, 'rempli : %.1f %% de la sphère' % (100 * (m * np.cos(LAT)).sum() / np.cos(LAT).sum()), flush=True)
