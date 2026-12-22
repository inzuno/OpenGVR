#!/usr/bin/env python3
"""Complète la carte de Pluton (NASA PIA19956) là où New Horizons n'a rien photographié : morceaux de
vraie surface recopiés et ramenés à une teinte locale imaginée (bande équatoriale sombre).
Usage : placer PIA19956.jpg dans /tmp/moons, sortie /tmp/plgen/pluton2.jpg (numpy, Pillow)."""
import numpy as np
from PIL import Image, ImageFilter
W, H = 2048, 1024
rng = np.random.default_rng(3)
a = np.asarray(Image.open('/tmp/moons/PIA19956.jpg').convert('RGB').resize((W, H), Image.LANCZOS)).astype(np.float32)
m0 = Image.fromarray(((a.sum(2) > 12) * 255).astype(np.uint8))
# Fermeture (bouche les trous sombres de Cthulhu), puis léger rognage du bord flou
known = np.asarray(m0.filter(ImageFilter.MaxFilter(9)).filter(ImageFilter.MinFilter(9)).filter(ImageFilter.MinFilter(5))) > 128
# Sources : carrés entièrement photographiés, aux latitudes peu déformées
S = 112
kin = np.asarray(Image.fromarray((known * 255).astype(np.uint8)).filter(ImageFilter.MinFilter(S + 1 if S % 2 == 0 else S))) > 128
lat_ok = np.zeros((H, W), bool)
lat_ok[int(H * 0.22):int(H * 0.62)] = True
cand = np.argwhere(kin & lat_ok)
# Ni le cœur blanc ni Cthulhu : morceaux de teinte moyenne et peu contrastés
lum = Image.fromarray(np.clip(a.sum(2) / 3, 0, 255).astype(np.uint8))
lm = np.asarray(lum.filter(ImageFilter.BoxBlur(S // 2))).astype(np.float32)
l2 = np.asarray(Image.fromarray(np.clip((a.sum(2) / 3) ** 2 / 255, 0, 255).astype(np.uint8)).filter(ImageFilter.BoxBlur(S // 2))).astype(np.float32) * 255
sd = np.sqrt(np.maximum(l2 - lm ** 2, 0))
lc = lm[cand[:, 0], cand[:, 1]]
sc = sd[cand[:, 0], cand[:, 1]]
cand = cand[(lc > np.percentile(lc, 20)) & (lc < np.percentile(lc, 80)) & (sc < np.percentile(sc, 70))]
# Fenêtre douce
yy, xx = np.mgrid[0:S, 0:S]
g = np.exp(-(((yy - S / 2) / (S * 0.32)) ** 2 + ((xx - S / 2) / (S * 0.32)) ** 2)).astype(np.float32)
# Variations à grande échelle (régions sombres et claires), cohérentes sur la sphère
lon = (np.arange(W) + 0.5) / W * 2 * np.pi
lat = np.pi / 2 - (np.arange(H) + 0.5) / H * np.pi
LON, LAT = np.meshgrid(lon, lat)
P = np.stack([np.cos(LAT) * np.cos(LON), np.cos(LAT) * np.sin(LON), np.sin(LAT)], -1).astype(np.float32)
def noise(freq, n=16):
    v = np.zeros((H, W), np.float32)
    for _ in range(n):
        k = rng.normal(size=3).astype(np.float32); k /= np.linalg.norm(k)
        v += np.cos(P @ (k * freq) + rng.uniform(0, 6.283))
    return v / np.sqrt(n / 2)
f = noise(2.5) + 0.5 * noise(5)
f = (f - f.mean()) / f.std()
# Bande équatoriale plus sombre et rougeâtre (comme Cthulhu), plus claire vers les latitudes moyennes
eq = np.exp(-(np.degrees(LAT) / 22) ** 2)
dark = np.clip(0.5 * eq + 0.35 * f, -0.4, 1)[..., None]
kk = a[known]
mid = np.median(kk[(kk.sum(1) > np.percentile(kk.sum(1), 25)) & (kk.sum(1) < np.percentile(kk.sum(1), 75))], 0)
redd = np.array([0.62, 0.42, 0.34]) / 0.5 * mid.mean() / 1.0
target = mid * (1 - 0.5 * np.clip(dark, 0, 1)) + 0.0
target = target * (1 - np.clip(dark, 0, 1)) + (mid * np.array([1.0, 0.72, 0.6]) * 0.6) * np.clip(dark, 0, 1)
target = target + mid * 0.18 * np.clip(-dark, 0, 1)
fill = target.astype(np.float32).copy()
cover = np.zeros((H, W), np.float32)
step = S // 2
pos = [(y0 + rng.integers(-step // 3, step // 3), x0 + rng.integers(-step // 3, step // 3))
       for y0 in range(-S // 2, H, step) for x0 in range(0, W, step)]
rng.shuffle(pos)
g = np.clip((g - 0.1) / 0.6, 0, 1) ** 0.7
for y, x in pos:
    cy, cx = cand[rng.integers(len(cand))]
    src = a[cy - S // 2:cy - S // 2 + S, cx - S // 2:cx - S // 2 + S]
    if src.shape[:2] != (S, S):
        continue
    if rng.random() < 0.5:
        src = src[:, ::-1]
    # Morceau ramené à la teinte locale, contraste adouci
    ys0, xs0 = slice(max(0, y), min(H, y + S)), (np.arange(x, x + S)) % W
    if ys0.stop <= ys0.start:
        continue
    tl = target[ys0][:, xs0].reshape(-1, 3).mean(0)
    src = (src - src.reshape(-1, 3).mean(0)) * 0.75 + tl
    ys = slice(max(0, y), min(H, y + S))
    if ys.stop <= ys.start:
        continue
    sy = slice(ys.start - y, ys.stop - y)
    xs = (np.arange(x, x + S)) % W
    al = g[sy][..., None]
    reg = fill[ys][:, xs]
    fill[ys, :][:, xs] = reg * (1 - al) + src[sy] * al
    c = cover[ys][:, xs]
    cover[ys, :][:, xs] = np.maximum(c, g[sy])
# Raccord avec la photo : fondu sur ~20 px dans la zone inconnue
kb = np.asarray(Image.fromarray((known * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(8))).astype(np.float32) / 255
w = np.where(known, np.clip((kb - 0.5) * 2.2, 0, 1), 0.0)[..., None]
out = a * w + fill * (1 - w)
Image.fromarray(np.clip(out, 0, 255).astype(np.uint8)).save('/tmp/plgen/pluton2.jpg', quality=90)
Image.fromarray(np.clip(out, 0, 255).astype(np.uint8)).resize((800, 400)).save('/tmp/plgen/apercu2.jpg')
