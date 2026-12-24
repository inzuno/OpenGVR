# Compare les proportions de chaque race (forme 3D) à celles du chien déformé de l'appli, et ajuste p (pattes), c (carrure), w (cou), a (longueur)
import sys,json,pickle,os,numpy as np,trimesh; sys.path[:0]=['/tmp/cmp','~/dev/anatomie-src/outils']
from ref2 import races,slug
A=pickle.load(open('~/dev/anatomie-src/build/chien_c.pkl','rb')); S=[x for x in A if x['sys']==0 and x['kind'] in (8,3)]; V0=np.concatenate([x['V'] for x in S]); o=np.cumsum([0]+[len(x['V']) for x in S]); F0=np.concatenate([x['F']+o[i] for i,x in enumerate(S)])
st=lambda a,b,v:(lambda t:t*t*(3-2*t))(np.clip((v-a)/(b-a),0,1))
def warp(V,s):    # port de Race.warpDog, sans oreilles, museau ni queue
    g=lambda k,d=1.:s.get(k,d); x,y,z=V.T.copy(); wt=0; hm=np.where(z<.2,0,st(.235,.30,z)*st(.55,.62,y)); side=np.where(x<0,-1,1); H=g('l'); x=x*(1+(H-1)*hm); y=y+(y-.655)*(H-1)*hm; z=z+(z-.285)*(H-1)*hm
    n=g('w'); k=st(0,.20,(z-.15)*.5+(y-.47)*.87)*st(.1,.2,z)*(z>.1); y=y-(1-n)*.16*k; z=z+(1-n)*.045*k
    cut=(1-g('p'))*.30; limb=st(.36,.30,y); ax=np.where(z>-.05,.060,.080); ox=np.abs(x)-ax; B=g('c'); th=1+(B-1)*1.3; bx=x*(1+(B-1)*(1-hm)); lx=side*(ax*B+ox*th); x=bx+(lx-bx)*limb*st(.012,.03,np.abs(x))
    z=np.where((z>-.05)&(z<.3),z+(z-.150)*(th-1)*limb*st(.02,.07,y),z); y=y-np.where((z>-.32)&(z<.26),(B-1)*.16*st(.50,.37,y)*st(.25,.34,y)*st(-.32,-.2,z)*st(.26,.18,z),0)
    y=y-cut*np.clip((y-.05)/.29,0,1); z=np.where(z<-.25,z+.125*st(.44,.06,y)*st(-.25,-.36,z),z); z=z+(g('a')-1)*np.clip(z,-.28,.2); return np.c_[x,np.maximum(y,0),z]
def mesure(V,F,sens=1):
    P=V[F]; r=np.random.default_rng(0); a=np.linalg.norm(np.cross(P[:,1]-P[:,0],P[:,2]-P[:,0]),axis=1); i=r.choice(len(P),120000,p=a/a.sum()); u=r.random((120000,2)); u=np.where(u.sum(1)[:,None]>1,1-u,u); Q=P[i,0]+(P[i,1]-P[i,0])*u[:,:1]+(P[i,2]-P[i,0])*u[:,1:]; Q[:,2]*=sens
    Q[:,1]-=np.percentile(Q[:,1],.05); H0=np.percentile(Q[:,1],99); Q[:,0]-=np.median(Q[Q[:,1]>.3*H0,0]); x,y,z=Q.T; low=z[y<.08*H0]; m=(np.percentile(low,3)+np.percentile(low,97))/2; fz=np.median(low[low>m]); bz=np.median(low[low<=m]); L=fz-bz
    ga=np.percentile(y[(np.abs(z-(fz-.12*L))<.05*L)],99.3); md=(np.abs(z-(fz-.32*L))<.06*L)&(np.abs(x)<.06*L); po=np.percentile(y[md],1.); tr=(np.abs(z-(fz-.32*L))<.08*L)&(y>po+.05*ga); la=np.percentile(np.abs(x[tr]),97)*2
    cr=(z>fz)&(np.abs(x)<.05*ga); return dict(L=L/ga,P=po/ga,W=la/ga,S=np.percentile(y[cr],99.5)/ga,N=(np.percentile(z,99.95)-fz)/ga)
def cible(n):
    m=trimesh.load(f'/tmp/cmp/glb/{n}.glb',force='mesh'); V,F=np.array(m.vertices,float),np.array(m.faces); c=[mesure(V,F,s) for s in (1,-1)]; return max(c,key=lambda q:q['N']+q['S'])
def une(r):
    from scipy.optimize import least_squares
    lo,hi=[.35,.85,.2,.84],[1.1,1.55,1.1,1.2]; s=dict(r['s']); t=cible('chien_'+slug(r['n'])); poil=.0015+.027*s.get('v',.5); K=['p','c','w','a']; k0=[s.get(k,1.) for k in K]; x0=np.clip(k0,np.array(lo)+.01,np.array(hi)-.01)
    def err(q):
        m=mesure(warp(V0,{**s,**dict(zip(K,q))}),F0); h=poil/1.3*1.2; return [3*(m['P']-h*1.2-t['P']),2*(m['W']+2*h-t['W']),1.2*(m['S']-t['S']),1.5*(m['L']-t['L'])]+[e*(a-b) for e,a,b in zip((.6,.45,.35,.5),q,x0)]
    q=least_squares(err,x0,diff_step=.03,bounds=(lo,hi),max_nfev=8).x; return r['n'],{k:round(float(a+.65*np.clip(b-a,-.25,.25)),2) for k,a,b in zip(K,k0,q)}
if __name__=='__main__':
    print('base',{k:round(v,2) for k,v in mesure(warp(V0,{}),F0).items()})
    A_='~/dev/opengvr/OpenGVR/anato/src/main/assets/races_chien.json'; R_=[r for r in json.load(open(A_)) if r['n']!='Chien du pharaon']
    from multiprocessing import get_context
    with get_context('fork').Pool(12) as p: out=dict(p.map(une,R_,chunksize=1))
    json.dump(out,open('/tmp/cmp/cale.json','w'),ensure_ascii=False); print(out)
