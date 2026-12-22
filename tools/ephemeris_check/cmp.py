import subprocess, sys, math
from skyfield.api import load
ts = load.timescale(); eph = load('/tmp/eph/de421.bsp')
earth = eph['earth']
names = ['sun','moon','mercury','venus','mars','jupiter barycenter','saturn barycenter','uranus barycenter','neptune barycenter','pluto barycenter']
fr = ['Soleil','Lune','Mercure','Vénus','Mars','Jupiter','Saturne','Uranus','Neptune','Pluton']
java = subprocess.run
for (y,mo,d,h) in [(2026,12,22,21),(2025,3,1,0),(2030,7,15,12),(2020,1,1,0)]:
    t = ts.utc(y,mo,d,h)
    ms = int((t.utc_datetime().timestamp())*1000)
    out = subprocess.run(['/home/inzuno/opt/'+[x for x in __import__('os').listdir('/home/inzuno/opt') if x.startswith('jdk-21')][0]+'/bin/java','-cp','/tmp/eph/cls','org.opengvr.star.EphTest',str(ms)],capture_output=True,text=True).stdout.split('\n')
    print(f"--- {y}-{mo:02d}-{d:02d} {h}h TU : écart en minutes d'arc")
    worst=0
    for i,n in enumerate(names):
        ra,dec,dist = map(float,out[i].split()[1:])
        # astrométrique J2000 (sans aberration/nutation), comme nos données d'étoiles
        a = earth.at(t).observe(eph[n])
        r2,d2,_ = a.radec()
        ra2, dec2 = r2.hours*15, d2.degrees
        dra = (ra-ra2+180)%360-180
        sep = math.degrees(math.acos(min(1, math.sin(math.radians(dec))*math.sin(math.radians(dec2)) + math.cos(math.radians(dec))*math.cos(math.radians(dec2))*math.cos(math.radians(dra)))))*60
        worst=max(worst,sep)
        print(f"  {fr[i]:8s} {sep:7.2f}'")
