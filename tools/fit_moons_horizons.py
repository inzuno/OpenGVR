# Ajuste les orbites circulaires des grandes lunes (Bodies.MOONS) sur JPL Horizons (2025-2028).
# Usage : python3 fit_moons_horizons.py  (numpy ; écrit /tmp/jpl/moons.json)
import json, math, urllib.request, urllib.parse
import numpy as np
moons = [('io','501','599',1.769138),('europe','502','599',3.551181),('ganymede','503','599',7.154553),
         ('callisto','504','599',16.689018),('titan','606','699',15.945421),('encelade','602','699',1.370218),
         ('triton','801','899',5.876854),('charon','901','999',6.387221)]
def horizons(cmd, center, start, stop, step):
    q = {'format':'json','COMMAND':f"'{cmd}'",'OBJ_DATA':'NO','MAKE_EPHEM':'YES','EPHEM_TYPE':'VECTORS',
         'CENTER':f"'500@{center}'",'START_TIME':f"'{start}'",'STOP_TIME':f"'{stop}'",'STEP_SIZE':f"'{step}'",
         'REF_PLANE':'FRAME','VEC_TABLE':'1','OUT_UNITS':'KM-D','CSV_FORMAT':'YES','REF_SYSTEM':'ICRF'}
    url = 'https://ssd.jpl.nasa.gov/api/horizons.api?' + urllib.parse.urlencode(q)
    r = json.load(urllib.request.urlopen(url, timeout=60))['result']
    data = r[r.index('$$SOE')+5:r.index('$$EOE')].strip().split('\n')
    out = []
    for l in data:
        f = [x.strip() for x in l.split(',')]
        out.append((float(f[0]), float(f[2]), float(f[3]), float(f[4])))
    return np.array(out)
res = {}
for name, cmd, center, P in moons:
    stepmin = max(10, int(P*1440/10))
    d = horizons(cmd, center, '2025-01-01', '2028-12-31', f'{stepmin} m')
    jd, r = d[:,0], d[:,1:4]
    h = np.cross(r[:-1], r[1:]).sum(0); n = h/np.linalg.norm(h)
    zq = np.array([0,0,1.0]); q = np.cross(zq, n); q /= np.linalg.norm(q); w = np.cross(n, q)
    th = np.unwrap(np.arctan2(r@w, r@q))
    t = jd - 2451545.0
    A = np.vstack([np.ones_like(t), t]).T
    c, *_ = np.linalg.lstsq(A, th, rcond=None)
    a = np.linalg.norm(r, axis=1).mean()
    resid = np.degrees(th - A@c)
    ra = math.degrees(math.atan2(n[1], n[0])) % 360; dec = math.degrees(math.asin(n[2]))
    res[name] = dict(center=center, poleRa=ra, poleDec=dec, a=a, L0=math.degrees(c[0]) % 360, rate=math.degrees(c[1]))
    print(f"{name:9s} pôle {ra:8.3f} {dec:7.3f}  a {a:10.0f} km  L0 {math.degrees(c[0])%360:8.3f}  vitesse {math.degrees(c[1]):12.7f}°/j  résidu max {abs(resid).max():5.2f}°")
json.dump(res, open('/tmp/jpl/moons.json','w'), indent=1)
