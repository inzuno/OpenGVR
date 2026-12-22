import json, math, subprocess, os
from skyfield.api import load, wgs84, Star
ts = load.timescale(); eph = load('/tmp/eph/de421.bsp'); earth = eph['earth']
jdk = '/home/inzuno/opt/' + [x for x in os.listdir('/home/inzuno/opt') if x.startswith('jdk-21')][0]
# positions J2000 utilisées par l'appli (d3-celestial, d'après Hipparcos)
stars = {f['id']: f for f in json.load(open('/tmp/sky/stars.6.json'))['features']}
names = json.load(open('/tmp/sky/starnames.json'))
want = ['Sirius','Vega','Polaris','Betelgeuse','Capella','Arcturus','Rigel','Aldebaran','Deneb','Altair','Spica','Antares','Fomalhaut','Regulus']
ids = {}
for hip, n in names.items():
    if n.get('name') in want and int(hip) in stars:
        ids[n['name']] = stars[int(hip)]
lat, lon = 48.85, 2.35
obs = earth + wgs84.latlon(lat, lon)
for (y,mo,d,h) in [(2026,12,22,21),(2027,8,10,22)]:
    t = ts.utc(y,mo,d,h); ms = int(t.utc_datetime().timestamp()*1000)
    order = list(ids)
    args = [str(ms), str(lat), str(lon)]
    for n in order:
        ra, dec = ids[n]['geometry']['coordinates']
        args += [str(ra % 360), str(dec)]
    out = subprocess.run([jdk+'/bin/java','-cp','/tmp/eph/cls','org.opengvr.star.StarLocal']+args,capture_output=True,text=True).stdout.split('\n')
    print(f"--- {y}-{mo:02d}-{d:02d} {h}h TU, Paris")
    for n, line in zip(order, out):
        alt, az = map(float, line.split())
        ra, dec = ids[n]['geometry']['coordinates']
        s = Star(ra_hours=(ra % 360)/15, dec_degrees=dec)   # J2000, sans mouvement propre
        a2, z2, _ = obs.at(t).observe(s).apparent().altaz()
        a1, aa2 = math.radians(alt), a2.radians
        sep = math.degrees(math.acos(min(1, math.sin(a1)*math.sin(aa2)+math.cos(a1)*math.cos(aa2)*math.cos(math.radians(az-z2.degrees)))))*60
        print(f"  {n:10s} hauteur {alt:6.1f}°  écart {sep:5.2f}'")
