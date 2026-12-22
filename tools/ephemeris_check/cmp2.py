import subprocess, math, os
from skyfield.api import load, wgs84
ts = load.timescale(); eph = load('/tmp/eph/de421.bsp'); earth = eph['earth']
jdk = '/home/inzuno/opt/' + [x for x in os.listdir('/home/inzuno/opt') if x.startswith('jdk-21')][0]
names = ['sun','moon','mercury','venus','mars','jupiter barycenter','saturn barycenter','uranus barycenter','neptune barycenter','pluto barycenter']
fr = ['Soleil','Lune','Mercure','Vénus','Mars','Jupiter','Saturne','Uranus','Neptune','Pluton']
lat, lon = 48.85, 2.35
for (y,mo,d,h) in [(2026,12,22,21),(2027,6,1,3)]:
    t = ts.utc(y,mo,d,h); ms = int(t.utc_datetime().timestamp()*1000)
    out = subprocess.run([jdk+'/bin/java','-cp','/tmp/eph/cls','org.opengvr.star.EphLocal',str(ms),str(lat),str(lon)],capture_output=True,text=True).stdout.split('\n')
    obs = earth + wgs84.latlon(lat, lon)
    print(f"--- {y}-{mo:02d}-{d:02d} {h}h TU, Paris : écart (minutes d'arc)")
    for i,n in enumerate(names):
        alt, az = map(float, out[i].split()[1:])
        # apparent (précession/nutation/aberration), sans réfraction : ce que l'on voit
        al2, az2, _ = obs.at(t).observe(eph[n]).apparent().altaz()
        a1, a2 = math.radians(alt), al2.radians
        dz = math.radians(az - az2.degrees)
        sep = math.degrees(math.acos(min(1, math.sin(a1)*math.sin(a2)+math.cos(a1)*math.cos(a2)*math.cos(dz))))*60
        print(f"  {fr[i]:8s} hauteur {alt:6.1f}°  écart {sep:6.2f}'")
