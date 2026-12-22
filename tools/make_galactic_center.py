#!/usr/bin/env python3
"""
Ciel vu depuis le centre de la Voie lactée (près de Sagittarius A*) pour BlasterGVR : carte
équirectangulaire en coordonnées galactiques (même projection que voie_lactee.jpg).

Personne n'a jamais vu ce ciel : c'est une reconstitution d'après ce que l'on sait de la région.
- On est au cœur du bulbe : le ciel entier baigne dans la lueur de milliards d'étoiles, plus forte
  vers le plan de la galaxie ;
- le disque galactique se voit par la tranche, comme une bande qui fait tout le tour du ciel,
  coupée de nuages de poussière sombres ;
- l'amas d'étoiles nucléaire (des millions d'étoiles dans quelques années-lumière) donne des
  milliers d'étoiles plus brillantes que Sirius chez nous : surtout des géantes rouges, et
  quelques jeunes étoiles bleues très lumineuses.

Usage : make_galactic_center.py <sortie.jpg>   (nécessite numpy et Pillow)
"""
import sys
import numpy as np
from PIL import Image

W, H = 4096, 2048
rng = np.random.default_rng(7)
lon = (np.arange(W) + 0.5) / W * 2 * np.pi
lat = np.pi / 2 - (np.arange(H) + 0.5) / H * np.pi
LON, LAT = np.meshgrid(lon, lat)
P = np.stack([np.cos(LAT) * np.cos(LON), np.cos(LAT) * np.sin(LON), np.sin(LAT)], -1).astype(np.float32)


def noise(freq, n=20):
    v = np.zeros((H, W), np.float32)
    for _ in range(n):
        k = rng.normal(size=3).astype(np.float32)
        k /= np.linalg.norm(k)
        v += np.cos(P @ (k * freq) + rng.uniform(0, 6.283)).astype(np.float32)
    return v / np.sqrt(n / 2)


def fbm(f0, octaves, pers=0.55):
    v = sum(noise(f0 * 2 ** o) * pers ** o for o in range(octaves))
    return (v - v.mean()) / v.std()


b = np.abs(LAT)
deg = np.degrees(b)
# Lueur du bulbe : partout, plus forte vers le plan
glow = 0.10 + 0.22 * np.exp(-deg / 22) + 0.35 * np.exp(-(deg / 6) ** 2)
# Bande du disque, irrégulière
band = np.exp(-(deg / (5.5 + 2.0 * fbm(3, 3))) ** 2) * (0.55 + 0.25 * fbm(6, 5))
# Poussière : filaments sombres le long du plan (et quelques-uns plus haut)
dust_n = fbm(5, 6, 0.6)
dust = np.clip(dust_n * 0.9 + 0.2, 0, 1) * (np.exp(-(deg / 7) ** 2) * 0.85 + 0.15)
mottle = 1 + 0.18 * fbm(8, 5)
lum = (glow + band) * mottle * (1 - 0.8 * dust)
# Teinte : lumière d'étoiles vieilles (jaune orangé), rougie par la poussière
img = np.empty((H, W, 3), np.float32)
redden = np.clip(dust * 1.2, 0, 1)
img[..., 0] = lum * (1.00)
img[..., 1] = lum * (0.78 - 0.18 * redden)
img[..., 2] = lum * (0.52 - 0.25 * redden)
img *= 185

# Étoiles : beaucoup, et de nombreuses très brillantes (amas nucléaire)
N = 90000
z = rng.uniform(-1, 1, N)
ph = rng.uniform(0, 2 * np.pi, N)
# Un peu plus d'étoiles vers le plan
z = np.sign(z) * np.abs(z) ** 1.4
sx = ((ph / (2 * np.pi)) * W).astype(int) % W
sy = np.clip(((0.5 - np.arcsin(z) / np.pi) * H).astype(int), 0, H - 1)
mag = rng.exponential(1.0, N)  # 0 = très brillante
kind = rng.uniform(0, 1, N)
col = np.where(kind[:, None] < 0.07, [0.75, 0.85, 1.0],
               np.where(kind[:, None] < 0.55, [1.0, 0.72, 0.45], [1.0, 0.9, 0.75]))
for i in np.argsort(-mag):
    a = 255 * np.exp(-mag[i] * 1.1) + 25
    r = 0 if mag[i] > 0.6 else (1 if mag[i] > 0.15 else 2)
    x, y = sx[i], sy[i]
    for dy in range(-r, r + 1):
        for dx in range(-r, r + 1):
            f = np.exp(-(dx * dx + dy * dy) / max(0.5, r * 0.9))
            yy, xx = y + dy, (x + dx) % W
            if 0 <= yy < H:
                img[yy, xx] = np.maximum(img[yy, xx], np.array(col[i]) * a * f)
Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).save(sys.argv[1], quality=88)
