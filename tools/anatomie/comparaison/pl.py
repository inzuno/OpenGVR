import sys; sys.path[:0]=['/tmp/cmp','~/comfy-gen']
from ref2 import races,slug,R; from PIL import Image,ImageDraw; import os
def app(sp,n,v):
    L=[x[1] for x in races() if x[0]==sp]; return f'/tmp/cmp/app/{3 if sp=="chien" else 2}_{L.index(n):02d}_{v}.jpg'
def coupe(im):   # détoure le sujet sur le fond sombre de l'appli
    import numpy as np; a=np.asarray(im.convert('RGB')).astype(int); m=np.abs(a-a[3,3]).sum(-1)>40; y,x=np.where(m)
    if len(y)<500: return im
    x0,x1,y0,y1=x.min(),x.max(),y.min(),y.max(); c=max(x1-x0,y1-y0)*.53; cx,cy=(x0+x1)/2,(y0+y1)/2; return im.crop((int(cx-c),int(cy-c),int(cx+c),int(cy+c)))
def paire(sp,n,v,c=330):
    a=Image.open(app(sp,n,v)).convert('RGB'); a=coupe(a) if not v.startswith('tete') else a; b=Image.open(f'{R}{sp}_{slug(n)}_{v}.png').convert('RGB'); O=Image.new('RGB',(2*c,c),(20,20,20))
    for k,i in enumerate((a,b)): i=i.copy(); i.thumbnail((c,c)); O.paste(i,(k*c+(c-i.width)//2,(c-i.height)//2))
    ImageDraw.Draw(O).text((6,4),n+' '+v,fill=(255,255,0)); return O
if __name__=='__main__':
    sp,v,a,b,o=sys.argv[1],sys.argv[2].split(','),int(sys.argv[3]),int(sys.argv[4]),sys.argv[5]; L=[paire(sp,n[1],w) for n in [x for x in races() if x[0]==sp][a:b] for w in v]; c=int(sys.argv[6]) if len(sys.argv)>6 else 3; W,H=L[0].size; O=Image.new('RGB',(W*c,H*((len(L)+c-1)//c)))
    for k,i in enumerate(L): O.paste(i,(W*(k%c),H*(k//c)))
    O.save(o)
