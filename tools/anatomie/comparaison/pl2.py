import sys; sys.path[:0]=['/tmp/cmp']; from pl import *
sp,v,idx,o=sys.argv[1],sys.argv[2].split(','),[int(i) for i in sys.argv[3].split(',')],sys.argv[4]; c=int(sys.argv[5]) if len(sys.argv)>5 else 3; Z=int(sys.argv[6]) if len(sys.argv)>6 else 330
R_=[x for x in races() if x[0]==sp]; L=[]
for i in idx:
    for w in v:
        if os.path.exists(f'{R}{sp}_{slug(R_[i][1])}_{w}.png'): L.append(paire(sp,R_[i][1],w,Z))
W,H=L[0].size; O=Image.new('RGB',(W*c,H*((len(L)+c-1)//c)))
for k,i in enumerate(L): O.paste(i,(W*(k%c),H*(k//c)))
O.save(o)
