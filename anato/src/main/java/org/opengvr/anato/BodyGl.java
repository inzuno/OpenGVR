package org.opengvr.anato;

import static android.opengl.GLES30.*;

import org.opengvr.core.gl.GlUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** Rendu du corps : une seule paire de tampons, les réglages de chaque structure dans une petite texture. */
final class BodyGl {
    private static final int ROW = 256;          // structures par ligne de la texture (4 points chacune)
    /**
     * Paupières du chat, taillées sur le globe : positif dans l'ouverture en amande (direction du regard au centre,
     * e.x vers l'extérieur de la tête). uLid : ouverture, inclinaison du coin externe, 1 si la peau est montrée.
     */
    private static final String LID = "uniform vec3 uLid;float lid(vec2 e){float c=cos(uLid.y),n=sin(uLid.y);e=vec2(c*e.x+n*e.y,c*e.y-n*e.x);float t=clamp(e.x/.60,-1.,1.),k=1.-t*t;" +
            "return min(uLid.x*.80*pow(k,.62)*(1.-.10*t)-e.y,e.y+uLid.x*1.08*pow(k,.85))-max(0.,abs(e.x)-.60);}\n";
    private static final String VS = "#version 300 es\n%l" +
            "layout(location=0) in vec3 aP;layout(location=1) in highp uint aI;layout(location=2) in vec2 aN;layout(location=3) in float aZ;layout(location=4) in float aE;layout(location=5) in vec3 aR;out vec3 vR;\n" +
            "uniform mat4 uVP;uniform highp sampler2D uPar;uniform highp int uPass;out vec3 vP,vN;flat out vec4 vC;flat out vec4 vA;flat out vec3 vO;flat out float vV;out float vZ,vE;\n" +
            "void main(){vZ=aZ;vE=aE;vR=aR;int i=int(aI);ivec2 q=ivec2((i%256)*4,i/256);vec4 a=texelFetch(uPar,q,0),b=texelFetch(uPar,q+ivec2(1,0),0);vC=texelFetch(uPar,q+ivec2(2,0),0);vA=texelFetch(uPar,q+ivec2(3,0),0);" +
            "vO=a.xyz+b.xyz*.5;vP=a.xyz+aP*b.xyz;vec3 n=vec3(aN,1.-abs(aN.x)-abs(aN.y));if(n.z<0.)n.xy=(1.-abs(n.yx))*vec2(n.x>=0.?1.:-1.,n.y>=0.?1.:-1.);vN=normalize(n);" +
            // La paupière dépasse un peu du globe
            "if(uLid.z>.5&&vA.w>9.5&&vA.w<10.5){vec3 D=normalize(vP-vO),A=normalize(vA.xyz),h=normalize(cross(vec3(0.,1.,0.),A));if(dot(D,A)>.05){vec2 e=vec2(dot(D,h)*sign(vO.x),dot(D,cross(A,h)));vP+=(vP-vO)*.075*smoothstep(.0,-.10,lid(e))*smoothstep(1.,.86,length(e));}}" +
            "vV=uPass==1?b.w:a.w;gl_Position=vV<=0.?vec4(2.,2.,2.,1.):uVP*vec4(vP,1.);}\n";
    /** Robe du chat : motif selon la position (mètres réels), extrémités (e), dessous plus clair. */
    /**
     * Robe du chien, d'après la position d'origine du sommet (r, mètres) : la robe suit donc le corps de chaque race.
     * uRobe : masque, blanc, cuir montré, 1 si c'est un chien. Motifs : 20 uni, 21 noir et feu, 22 manteau, 23 moucheté,
     * 24 merle, 25 bringé, 26 taches sur blanc, 27 dessus foncé et dessous clair.
     */
    private static final String ROBE = "in vec3 vR;uniform vec4 uRobe;uniform vec3 uNose;" +
            "float bout(vec3 r){return length((r-vec3(0.,.672,.4605))/vec3(.0235,.0155,.0225));}float museau(vec3 r){return smoothstep(1.03,.93,bout(r));}" +
            "vec3 robe(vec3 N){vec3 r=vR;int k=int(uCoat.x+.5);float n=vn(r*26.),m=vn(r*9.+3.),a=abs(r.x),q=.5*(n-.5)+.7*(m-.5);" +
            "float hd=smoothstep(.255,.30,r.z)*smoothstep(.55,.62,r.y),leg=smoothstep(.34,.24,r.y),ear=smoothstep(.732,.750,r.y)*smoothstep(.345,.325,r.z)*smoothstep(.038,.052,a),mz=hd*smoothstep(.365,.400,r.z+.25*(.66-r.y)),tl=smoothstep(-.315,-.34,r.z)*smoothstep(.24,.30,r.y);" +
            "float ventre=max(smoothstep(-.35,-.8,N.y)*smoothstep(.45,.41,r.y)*(1.-tl),0.);vec3 c=uK0;" +
            // Poitrail : distance en avant d'un plan incliné, de la gorge au sternum
            "float av=r.z-(.185+(r.y-.40)*.30),tor=smoothstep(.36,.40,r.y)*smoothstep(.70,.62,r.y);" +
            "if(k==20){c=mix(uK0,uK1,.45*m+.25*(n-.5));" +
            // Poil long : poitrail, joues, ventre et arrière des cuisses plus clairs, dos plus soutenu
            "float cl=max(max(smoothstep(-.03,.03,av+.02*(n-.5))*tor*.9,ventre),max(mz*smoothstep(.672,.655,r.y)*.8,hd*smoothstep(.672,.635,r.y)*.7));cl=max(cl,smoothstep(-.29,-.33,r.z)*smoothstep(.50,.46,r.y)*smoothstep(.30,.36,r.y)*(1.-tl)*.7);cl=max(cl,tl*step(N.y,0.)*.6);c=mix(c,uK2,cl*clamp(uCoat.z*.42-.05,0.,.72));c*=1.-.12*smoothstep(.4,1.2,uCoat.z)*smoothstep(.50,.54,r.y)*(1.-hd)*(1.-cl);}" +
            "else if(k==21){float t=max(smoothstep(.0085,.0045,length(vec2(a-.0175,(r.y-.7205)*1.25))+.002*(n-.5))*step(.33,r.z),hd*smoothstep(.33,.37,r.z)*smoothstep(.013,.004,r.y-(.672+(.44-r.z)*.10)));" +
            "t=max(t,.9*smoothstep(.034,.014,length(vec2(a-.036,(r.y-.415)*1.2+(a-.036)*.7))+.012*(n-.5)+.010*(m-.5))*smoothstep(.17,.20,r.z));t=max(t,smoothstep(.25,.19,r.y+.03*(n-.5)));t=max(t,tor*smoothstep(-.01,.012,av)*smoothstep(.62,.64,r.y)*.8);t=max(t,leg*smoothstep(.02,.05,(r.z>-.1?.080:.085)-a+.015*(n-.5))*smoothstep(.36,.3,r.y));t=max(t,ventre*.6);t=max(t,smoothstep(-.31,-.335,r.z)*smoothstep(.012,.004,a)*smoothstep(.51,.49,r.y)*smoothstep(.40,.43,r.y)*(1.-tl));c=mix(uK0,uK1,t);}" +
            "else if(k==22){float s=smoothstep(.395,.440,r.y+.05*q+.10*max(0.,r.z-.12)*-1.)*smoothstep(.70,.60,r.y+max(0.,r.z-.2)*.9);s=max(s,smoothstep(.02,.05,-av)*smoothstep(.52,.56,r.y)*(1.-hd));s=max(s*(1.-hd),tl*step(0.,N.y+.35));s=max(s,step(.5,uRobe.x)*hd*smoothstep(.672,.700,r.y-.35*max(0.,a-.030))*.92);s*=.90+.2*(n-.5);c=mix(mix(uK1,uK1*.86,m),uK0,clamp(s,0.,1.));c=mix(c,uK2,.55*max(ventre,smoothstep(.14,.06,r.y)));}" +
            "else if(k==23){float s=0.;vec3 g=r*27.+vec3(.7*m);vec3 i0=floor(g);for(int j=0;j<8;j++){vec3 b=i0+vec3(j&1,(j>>1)&1,j>>2);float h=fract(sin(dot(b,vec3(127.1,311.7,74.7)))*43758.5453),h2=fract(h*57.31);vec3 ce=b+.5+.42*(vec3(h,h2,fract(h2*91.7))-.5);s=max(s,step(.30,h)*smoothstep(.33+.12*h2,.25+.12*h2,length(g+vec3(-.0)-ce+.08*(n-.5))));}c=mix(uK0,uK1,max(s,ear*.75));}" +
            "else if(k==24){float s=smoothstep(.56,.62,vn(r*34.+7.)*.62+vn(r*78.)*.38);c=mix(uK0*(.88+.3*n),uK1,s);float t=max(leg*smoothstep(.27,.19,r.y+.02*(n-.5)),hd*smoothstep(.685,.665,r.y)*smoothstep(.60,.62,r.y));t=max(t,smoothstep(.0085,.0045,length(vec2(a-.0175,(r.y-.7205)*1.25)))*step(.33,r.z)*hd);c=mix(c,uK2,t*.9);}" +
            "else if(k==25){float w=smoothstep(.25,.75,sin((r.z*.9+r.y*.25)*430.+9.*vn(r*30.)+5.*vn(r*12.)));w=mix(w,smoothstep(.25,.75,sin(r.y*300.+4.*n)),leg);w*=smoothstep(.25,.60,vn(r*vec3(52.,40.,60.)+5.));c=mix(uK0,uK1,w*.72*(.6+.6*n));}" +
            "else if(k==26){float b=uRobe.y,s=smoothstep(.385,.43,r.y+.05*q)*(1.-smoothstep(-.085,-.055,av+.05*q));s=max(s,smoothstep(-.29,-.33,r.z)*smoothstep(.26,.32,r.y+.03*q));float tr=vn(r*vec3(6.,7.,5.5)+uK0.r*9.+uK1.g*13.)*.85+n*.15,T=mix(.88,.40,b);s*=1.-smoothstep(T-.02,T+.02,tr);s*=1.-smoothstep(-.52,-.56,r.z);" +
            "float e=hd*smoothstep(.010,.018,a+.006*(n-.5)-max(0.,r.z-.40)*.25)*smoothstep(.415,.385,r.z+.02*(n-.5))*smoothstep(.635,.655,r.y);s=max(s*(1.-hd),max(e,ear));c=mix(uK2,mix(uK0,uK1,smoothstep(.455,.495,r.y+.03*q)*(1.-hd)*(1.-ear)),s);}" +
            "else{float ro=smoothstep(.1,.3,uK0.r-uK0.b);float s=smoothstep(.40,.455,r.y+.04*q+.055*ro)*(1.-smoothstep(-.03,.03,av-.035*ro)*.95);s=max(s*(1.-hd),max(tl*step(-.45,N.y),0.));" +
            "float t=hd*smoothstep(.004,.016,r.y+.016*ro-(.700-.32*max(0.,r.z-.36)+.35*max(0.,a-.030)));t=max(t,hd*smoothstep(.345,.315,r.z+.35*(.70-r.y))*.95);t=max(t,ear);s=max(s,t);s=mix(s,.55*s,leg);c=mix(uK2,mix(uK0,uK1,.5*m),clamp(s,0.,1.));float br=hd*smoothstep(.0085,.004,length(vec2(a-.0175,(r.y-.7215)*1.2)))*step(.335,r.z);c=mix(c,uK2,br*(uRobe.y>.3?0.:.38));}" +
            // Masque foncé, puis bord des lèvres et tour de l'œil
            "if(uRobe.x>0.){float z=hd*smoothstep(.36-.02*uRobe.x,.405,r.z+.25*(.68-r.y)+.012*(n-.5));z=max(z,hd*smoothstep(.026,.012,length(vec3(a-.026,r.y-.704,r.z-.365)))*.75);z=max(z,ear*.7*step(.6,uRobe.x));c=mix(c,vec3(.10,.085,.08),z*min(1.,uRobe.x*1.05)*.93);}" +
            // Blanc : liste, museau, poitrail, collier, pieds, bout de la queue
            "float w=k==26?0.:uRobe.y;if(w>0.){float b=hd*smoothstep(.003,-.003,a-(.003+.007*w+max(0.,r.z-.385)*(.2+.8*w))+.006*(n-.5))*smoothstep(.31,.34,r.z)*smoothstep(.55,.62,w)*(1.-ear);b=max(b,mz*smoothstep(.695,.68,r.y)*smoothstep(.55,.62,w)*smoothstep(.385,.405,r.z+.01*n));" +
            "b=max(b,tor*(1.-mz)*(1.-hd*smoothstep(.605,.63,r.y))*smoothstep(-.006,.014,av+.04*q+.05*(w-.5))*smoothstep(.43+.32*w,.38+.32*w,r.y)*smoothstep(.006,-.006,a+.03*(m-.5)+.02*(n-.5)-(w>.7?.07:mix(.046,.012,smoothstep(.43,.56,r.y))*(.55+w))));b=max(b,step(.75,w)*smoothstep(-.085,-.068,av+.035*q)*smoothstep(.44,.475,r.y+.02*(n-.5))*smoothstep(.29,.255,r.z)*(1.-ear));" +
            "b=max(b,smoothstep(.02,-.02,r.y-(.03+.20*w*w)+.05*(n-.5)));b=max(b,smoothstep(.3,.5,w)*smoothstep(-.60,-.63,r.z+.02*(n-.5)));b=max(b,ventre*smoothstep(.2,.4,w));c=mix(c,vec3(.95,.93,.89),b);}" +
            "c*=1.-.13*ear;c=mix(vec3(dot(c,vec3(.35,.5,.15))),c,.87);return c;}\n";
    private static final String COAT = "uniform vec3 uK0,uK1,uK2,uIris;uniform vec4 uCoat;uniform float uUnit;\n" +
            "%r" +
            "float tache(vec3 r,vec3 c,vec3 s,float q){return smoothstep(1.06,.90,length((r-c)/s)+q);}vec3 coat(vec3 P,vec3 N,float e){if(uRobe.w>.5)return robe(N);vec3 r=vR;int k=int(uCoat.x+.5);vec3 c=uK0;float n=vn(r*70.),leg=smoothstep(.15,.12,r.y),hd=smoothstep(.17,.2,r.z)*smoothstep(.15,.18,r.y);" +
            "float tl=smoothstep(-.155,-.17,r.z)*smoothstep(.09,.1,r.y)*smoothstep(.6,.85,e)*step(-.012,r.x);float w=0.;" +
            "if(k==1||k==5){c*=mix(.80,1.10,smoothstep(.24,.15,r.y+.02*n));float f=k==1?1.:.55,q=k==1?.15:-.1,q2=k==1?.62:.35;float a=r.z*f*290.+5.*(n-.5)+r.y*18.*sin(r.z*30.);" +
            "if(k==5)a=r.z*95.+4.*vn(r*26.)*3.14+sin(r.y*70.)*2.4;w=smoothstep(q,q2,sin(a));w=mix(w,smoothstep(q,q2,sin(r.y*f*310.+3.*(n-.5))),max(leg,0.));w=mix(w,smoothstep(q,q2,sin((r.y*.75-r.z*.66)*300.)),tl);w*=(.68+.34*vn(r*230.))*(.82+.32*vn(r*28.));" +
            "w=max(w,smoothstep(.0085,.004,abs(r.x))*smoothstep(.235,.25,r.y)*smoothstep(-.12,-.08,r.z)*(1.-hd));}" +
            "else if(k==2||k==7){bool ro=k==7;vec3 g=r*(ro?vec3(38.,46.,30.):vec3(50.,58.,44.))+vec3(.8*n,.7*vn(r*50.+9.),.6*n);vec3 i0=floor(g-.5);float s=0.,co=0.;for(int j=0;j<8;j++){vec3 b=i0+vec3(j&1,(j>>1)&1,j>>2);float h=fract(sin(dot(b,vec3(127.1,311.7,74.7)))*43758.5453),h2=fract(h*57.31);" +
            "float d=length(g-b-.5-.34*(vec3(h,h2,fract(h2*91.7))-.5))+.16*(vn(r*210.)-.5);if(ro){float t=.40+.10*h2;s=max(s,smoothstep(t,t-.05,d)*smoothstep(t-.22,t-.16,d+.10*step(.62,vn(r*120.+h*9.))));co=max(co,smoothstep(t,t-.06,d));}else s=max(s,smoothstep(.34+.08*h2,.27+.08*h2,d));}" +
            "c=mix(c,c*.72,co*.8*(1.-hd));w=s*(1.-leg*.6);w=max(w,smoothstep(.35,.7,sin(r.y*300.+2.*n))*leg*smoothstep(.035,.06,r.y));w=max(w,smoothstep(.2,.6,sin((r.y*.75-r.z*.66)*260.))*tl);w=max(w*(1.-hd),0.);}" +
            "else if(k==3){w=.22+.5*vn(r*620.)*vn(r*260.)+.3*smoothstep(.24,.26,r.y)*(1.-hd);w=max(w,.8*smoothstep(-.235,-.255,r.z));}" +
            "else if(k==4){w=smoothstep(.12,.70,e+.25*(n-.5));c*=1.-.10*smoothstep(.2,.26,r.y);}" +
            // Van : blanc, taches de chaque côté d'une bande sur le front, croupe et queue colorées
            "else if(k==6){float m=0.,q=0.;if(r.z>-.15&&r.y>.2)q=.30*(vn(r*170.+4.)-.5)+.14*(vn(r*420.)-.5);" +
            "if(hd>0.){m=max(tache(r,vec3(-.0150,.270,.216),vec3(.0100,.020,.034),q),max(tache(r,vec3(-.024,.258,.228),vec3(.0125,.016,.016),q),tache(r,vec3(-.034,.246,.229),vec3(.0135,.021,.021),q)));" +
            "m=max(m,max(tache(r,vec3(.0135,.271,.214),vec3(.0050,.020,.025),q),tache(r,vec3(.021,.262,.226),vec3(.0065,.009,.009),q)));m*=smoothstep(.289,.281,r.y)*hd;}" +
            "m=max(m,tache(r,vec3(-.002,.264,-.105),vec3(.022,.03,.026),q));w=smoothstep(.1,.75,sin(r.y*300.-r.z*240.+4.*n))*.65+.25*vn(r*230.);c=mix(uK2,mix(uK0,uK1,w),m);" +
            // Queue plus claire, bout blanc
            "float qu=smoothstep(-.150,-.160,r.z+.008*(n-.5))*smoothstep(.09,.1,r.y)*smoothstep(.62,.85,e)*step(-.012,r.x);vec3 cr=mix(uK0,vec3(.93,.77,.55),.62+.3*(vn(r*200.)-.5));c=mix(c,mix(cr,uK2,smoothstep(.074,.082,r.x+.006*(n-.5))),qu);w=0.;}" +
            "else w=.35*vn(r*40.);" +
            "float fa=0.,cl=0.;if(k==1||k==2||k==5||k==7||k==3){float a=abs(r.x),q=k==3?.35:1.;fa=hd*smoothstep(.188,.206,r.z);float mm=smoothstep(.30,.80,sin(a*900.+1.1+.9*n))*smoothstep(.2485,.256,r.y+.10*max(0.,a-.010))*smoothstep(.021,.017,a),jo=smoothstep(.42,.80,sin((r.y*.95+r.z*.42)*640.+2.*n))*smoothstep(.0245,.030,a)*smoothstep(.252,.246,r.y);" +
            "float ox=length(vec2((a-.0185)*.95,r.y-.2415));w=mix(w,max(mm,jo)*(.62+.4*vn(r*230.))*q,fa);w=max(w,fa*q*.8*smoothstep(.0016,.0006,abs(r.y-.2405-.25*(a-.027)))*smoothstep(.026,.029,a));cl=fa*max(smoothstep(.2305,.2235,r.y-.10*max(0.,a-.012))*smoothstep(.222,.232,r.z),.34*smoothstep(.0150,.0095,ox));}" +
            "c=mix(c,uK1,clamp(w,0.,1.));c=mix(c,uK2,cl);if(k!=0&&k!=4&&k!=6){float u=max(smoothstep(-.25,-.75,N.y)*(1.-leg*.6),hd*smoothstep(.222,.208,r.y));c=mix(c,uK2,u*.8);}" +
            "if(uCoat.y>0.){float l=.03+uCoat.y*.10+.03*(n-.5);float b=smoothstep(l+.006,l-.006,r.y);b=max(b,smoothstep(.0,-.5,N.y+.35*(n-.5))*step(.25,uCoat.y)*(1.-hd));b=max(b,hd*smoothstep(.014,.008,abs(r.x)-max(0.,.225-r.y)*.8)*step(.42,uCoat.y));c=mix(c,vec3(.95,.93,.9),b*step(tl,.5));}return c;}\n";
    /** Peau, cheveux et yeux humains : images plaquées. uTex : 1 peau, 2 poils, 3 yeux. */
    private static final String VT = "#version 300 es\n" +
            "layout(location=0) in vec3 aP;layout(location=1) in highp uint aI;layout(location=2) in vec2 aN;layout(location=5) in vec2 aT;uniform mat4 uVP;uniform highp sampler2D uPar;out vec3 vP,vN;out vec2 vT;flat out float vV,vS;\n" +
            "void main(){int i=int(aI);ivec2 q=ivec2((i%256)*4,i/256);vec4 a=texelFetch(uPar,q,0),b=texelFetch(uPar,q+ivec2(1,0),0);vS=texelFetch(uPar,q+ivec2(2,0),0).a;vP=a.xyz+aP*b.xyz;" +
            "vec3 n=vec3(aN,1.-abs(aN.x)-abs(aN.y));if(n.z<0.)n.xy=(1.-abs(n.yx))*vec2(n.x>=0.?1.:-1.,n.y>=0.?1.:-1.);vN=normalize(n);vT=vec2(aT.x,1.-aT.y);vV=a.w;gl_Position=vV<=0.?vec4(2.,2.,2.,1.):uVP*vec4(vP,1.);}\n";
    private static final String FT = "#version 300 es\nprecision highp float;in vec3 vP,vN;in vec2 vT;flat in float vV,vS;out vec4 o;uniform vec3 uEye,uKey,uFill;uniform vec4 uCut;uniform float uT;uniform highp int uTex;uniform sampler2D uImg,uN;\n" +
            "float vn(vec3 x){vec3 i=floor(x),f=x-i;f=f*f*(3.-2.*f);vec2 u=i.xy+vec2(37.,17.)*i.z+f.xy;vec2 r=textureLod(uN,(u+.5)/256.,0.).xy;return mix(r.x,r.y,f.z);}\n" +
            "void main(){vec4 q=texture(uImg,vT);float al=1.;if(uTex==2){float w=fwidth(q.a)+.02;al=clamp((q.a-.38)/w+.5,0.,1.);if(al<.06)discard;}if(dot(uCut.xyz,vP)>uCut.w||vV<1.&&vn(vP*90.)>vV*1.1)discard;" +
            "vec3 V=normalize(uEye-vP),N=normalize(vN),b=q.rgb*q.rgb;float d=length(uEye-vP);if(!gl_FrontFacing&&uTex==1&&dot(uCut.xyz,uCut.xyz)>.5){o=vec4(.80,.52,.42,1.);return;}if(dot(N,V)<0.)N=-N;" +
            "float gl=.20,sh=18.,wr=.34;vec3 ss=vec3(.13,.036,.018);" +
            // Peau : pores et petites variations, visibles de près seulement
            "if(uTex==1){float near=clamp(1.5-d*1.3,0.,1.);float f=vn(vP*1500.),g=vn(vP*620.);b*=1.+near*(.10*(f-.5)+.08*(g-.5));N=normalize(N+(vec3(f,vn(vP*1500.+7.),vn(vP*1500.+13.))-.5)*.16*near);}" +
            "else if(uTex==3){gl=1.5;sh=150.;wr=.2;ss=vec3(0.);b*=.62+.38*smoothstep(-.6,.5,dot(N,normalize(uKey-vec3(0.,.8,0.)*0.)));}else ss=b*.10;" +
            "float nk=dot(N,uKey),kd=max(0.,(nk+wr)/(1.+wr)),fd=max(0.,(dot(N,uFill)+wr)/(1.+wr));vec3 H=normalize(uKey+V);float sp;" +
            // Cheveux : reflet étiré en travers de la mèche
            "if(uTex==2){vec3 px=dFdx(vP),py=dFdy(vP);vec2 tx=dFdx(vT),ty=dFdy(vT);vec3 T=normalize(py*tx.x-px*ty.x+1e-6);float th=dot(T,H),s=sqrt(max(0.,1.-th*th));sp=pow(s,70.)*.45*kd*(.4+q.g)+pow(s,14.)*.05;}else sp=pow(max(dot(N,H),0.),sh)*gl;" +
            "float fr=pow(1.-max(dot(N,V),0.),4.);vec3 c=b*(vec3(1.18,1.12,1.03)*kd+vec3(.28,.33,.42)*fd+mix(vec3(.11,.085,.08),vec3(.17,.19,.23),N.y*.5+.5))+ss*(1.-abs(nk))*b*3.+vec3(1.,.97,.92)*sp*.42*(uTex==2?b*4.+.05:vec3(1.))+vec3(.5,.45,.45)*fr*.05;" +
            "c=mix(c,vec3(1.,.72,.2)*(.35+.9*kd),vS*(.35+.10*sin(uT*4.)));c=c/(1.+max(c.r,max(c.g,c.b))*.18);o=vec4(sqrt(max(c,0.)),al);}\n";

    /** Pelage en coquilles : la peau est redessinée plusieurs fois, de plus en plus loin, et n'y laisse que des poils. */
    private static final String VF = "#version 300 es\n" +
            "layout(location=0) in vec3 aP;layout(location=1) in highp uint aI;layout(location=2) in vec2 aN;layout(location=3) in float aZ;layout(location=4) in float aE;layout(location=5) in vec3 aR;out vec3 vR;uniform vec4 uPoil;uniform float uDroite;\n" +
            "uniform mat4 uVP;uniform highp sampler2D uPar;uniform float uH,uLen,uLong;out vec3 vP,vB,vN;out float vL,vE;flat out float vV,vS;\n" +
            "void main(){int i=int(aI);ivec2 q=ivec2((i%256)*4,i/256);vec4 a=texelFetch(uPar,q,0),b=texelFetch(uPar,q+ivec2(1,0),0);vS=texelFetch(uPar,q+ivec2(2,0),0).a;vB=a.xyz+aP*b.xyz;" +
            "vec3 n=vec3(aN,1.-abs(aN.x)-abs(aN.y));if(n.z<0.)n.xy=(1.-abs(n.yx))*vec2(n.x>=0.?1.:-1.,n.y>=0.?1.:-1.);vN=normalize(n);float zl=aZ*1.5;vR=aR;if(!(uPoil.w>.5))zl*=mix(1.,.42,smoothstep(.170,.195,aR.z)*smoothstep(.235,.258,aR.y));if(uPoil.w>.5){float g=smoothstep(.02,.2,aZ),a=abs(aR.x),or=smoothstep(.735,.755,aR.y)*smoothstep(.345,.325,aR.z);float av=smoothstep(.33,.37,aR.z)*smoothstep(.6,.64,aR.y);zl=mix(zl,g*1.05*(1.-.45*av),uPoil.z);zl=mix(max(zl,g*or*uLong*1.15),min(zl,mix(zl,g*.22,or)),uDroite);float ar=smoothstep(.15,.65,-vN.z)*smoothstep(.10,.16,aR.y)*smoothstep(.40,.33,aR.y),ve=smoothstep(.3,.8,-vN.y)*smoothstep(.42,.38,aR.y)*smoothstep(.30,.34,aR.y),qu=smoothstep(-.33,-.38,aR.z)*smoothstep(.27,.31,aR.y)*step(a,.03);zl=max(zl,g*uLong*1.5*max(ar*.85,ve));zl*=1.+qu*uLong*(aR.y<.52?.6:.3);zl+=uPoil.x*g*.9*max(smoothstep(.365,.40,aR.z)*smoothstep(.695,.675,aR.y),smoothstep(.016,.008,length(vec2(a-.020,aR.y-.7235)))*smoothstep(.33,.35,aR.z)*.5);zl*=mix(1.,smoothstep(.013,.036,length(vec3(a-.026,aR.y-.702,aR.z-.363))),.45+.58*uLong);}vL=zl*mix(1.,smoothstep(.1,1.,zl),uLong)*uLen*(1.+uLong*1.1*smoothstep(.75,1.3,zl));vE=aE;vV=a.w;" +
            "vec3 g=vec3(0.,-.55,-.85);g-=vN*dot(g,vN);vP=vB+(vN*uH*(1.-.35*uH)+g*uH*uH*.75)*vL;gl_Position=vV<=0.?vec4(2.,2.,2.,1.):uVP*vec4(vP,1.);}\n";
    private static final String FF = "#version 300 es\nprecision highp float;in vec3 vP,vB,vN;in float vL,vE;flat in float vV,vS;out vec4 o;uniform vec3 uEye,uKey,uFill;uniform vec4 uCut;uniform float uH,uT,uFine;uniform vec4 uPoil;\n" +
            "uniform sampler2D uN;float vn(vec3 x){vec3 i=floor(x),f=x-i;f=f*f*(3.-2.*f);vec2 u=i.xy+vec2(37.,17.)*i.z+f.xy;vec2 r=textureLod(uN,(u+.5)/256.,0.).xy;return mix(r.x,r.y,f.z);}\n%c" +
            "void main(){if(vL<mix(.0012,.0004,uPoil.w)||dot(uCut.xyz,vP)>uCut.w)discard;float fq=mix(420.,330.,smoothstep(.012,.07,vL))*uFine;vec3 gd=normalize(vec3(0.,-.55,-.85)-normalize(vN)*dot(vec3(0.,-.55,-.85),normalize(vN))+1e-4),qb=vB-gd*dot(vB,gd)*.72*(1.-uPoil.y);if(uPoil.y>0.)qb+=(vec3(vn(vB*95.),vn(vB*95.+7.),vn(vB*95.+13.))-.5)*.030*uPoil.y;float t=vn(qb*fq)*.62+vn(qb*fq*2.3+9.)*.38;if(t<.30+.42*uH*uH+.06*uH)discard;" +
            "if(vV<1.&&vn(vB*90.)>vV*1.1)discard;vec3 V=normalize(uEye-vP),N=normalize(vN),c=coat(vB,N,vE);c*=c;c*=(.5+.6*uH)*(.82+.36*t);" +
            // Poil : lumière étalée le long de la mèche, reflet doux, contour clair
            "vec3 T=normalize(vec3(0.,-.55,-.85)-N*dot(vec3(0.,-.55,-.85),N)*.4+N*.35);float nk=dot(N,uKey),kd=max(0.,(nk+.35)/1.35),fd=max(0.,(dot(N,uFill)+.35)/1.35);vec3 H=normalize(uKey+V);float th=dot(T,H),sp=pow(sqrt(max(0.,1.-th*th)),26.)*kd;float fr=pow(1.-max(dot(N,V),0.),3.);" +
            "vec3 l=c*(vec3(1.18,1.12,1.03)*kd+vec3(.28,.33,.42)*fd+mix(vec3(.10,.085,.08),vec3(.17,.19,.23),N.y*.5+.5))+sp*.10*(.10+c*1.2)+fr*uH*(.02+c*.55);{float ra=clamp(1.15-uCoat.z*1.5,0.,1.),lo=clamp(uCoat.z-.7,0.,1.);l=l*mix(1.,.62+.62*kd,.75)+(ra*.16*pow(max(dot(N,H),0.),14.)+lo*.42*pow(sqrt(max(0.,1.-th*th)),60.)*kd)*(.09+c*1.7);}l=mix(l,vec3(1.,.72,.2)*(.35+.9*kd),vS*(.35+.10*sin(uT*4.)));" +
            "l=l/(1.+max(l.r,max(l.g,l.b))*.18);o=vec4(sqrt(max(l,0.)),1.);}\n";

    /** Sans aucun « discard » quand rien ne se fond et qu'aucune coupe n'est active : la carte graphique écarte alors ce qui est caché. */
    private static final String FS = "#version 300 es\n%s\nprecision highp float;\n" +
            "in vec3 vP,vN;flat in vec4 vC;flat in vec4 vA;flat in vec3 vO;flat in float vV;in float vZ,vE;out vec4 o;uniform vec3 uEye,uKey,uFill;uniform vec4 uCut;uniform float uT,uDim;uniform highp int uPass;\n" +
            "uniform sampler2D uN;float vn(vec3 x){vec3 i=floor(x),f=x-i;f=f*f*(3.-2.*f);vec2 u=i.xy+vec2(37.,17.)*i.z+f.xy;vec2 r=textureLod(uN,(u+.5)/256.,0.).xy;return mix(r.x,r.y,f.z);}\n%c" +
            "void main(){\n#ifdef TROUS\nif(dot(uCut.xyz,vP)>uCut.w)discard;\n#endif\nvec3 V=normalize(uEye-vP);float d=length(uEye-vP);vec3 N=normalize(vN);bool back=!gl_FrontFacing;" +
            "\n#ifdef TROUS\nif(vV<1.&&uPass==0){float n=vn(vP*90.)*.65+vn(vP*260.)*.35;if(n>vV*1.1)discard;}\n#endif\n" +
            "if(uPass==2){float r=pow(1.-abs(dot(N,V)),1.5);float a=.16+.5*r;o=vec4(vec3(1.,.74,.25)*a,a);return;}vec3 b=vC.rgb*vC.rgb;int k=int(vA.w+.5);" +
            "if(uPass==1&&k==8){float r=pow(1.-abs(dot(N,V)),1.6);float a=(.24+.62*r)*vV;vec3 c=coat(vP,N,vE);c=mix(c,vec3(1.),.10+.25*r)*(.72+.38*max(0.,dot(N,uKey)));o=vec4(min(c,1.)*a,a);return;}" +
            "if(uPass==1){float r=pow(1.-abs(dot(N,V)),2.2);float a=(.05+.5*r)*vV;o=vec4(sqrt(b)*a*1.1,a);return;}" +
            // Coupe : l'intérieur des volumes est montré en aplat, un peu plus clair
            "if(back&&dot(uCut.xyz,uCut.xyz)<.5){N=-N;back=false;}if(!back&&dot(N,V)<-.2)N=-N;if(back){float g=vn(vP*420.);vec3 c=b*(1.05+.25*g)+.03;c=mix(c,vec3(1.,.8,.3),vC.a*.45);o=vec4(sqrt(c),1.);return;}" +
            "float z=smoothstep(.35,.65,vZ);if(k>=8)z=0.;if(uRobe.w>.5&&k==4&&vR.z>.32&&vR.y<.70){z=0.;b=mix(b,uNose*uNose+.006,smoothstep(.3,.8,vZ));}if(z>0.){vec3 s2=k==1?vec3(.70,.63,.53):k==2?vec3(.47,.60,.67):vec3(.80,.70,.52);b=mix(b,s2,z);if(z>.5&&(k==1||k==2))k=6;}float near=clamp(1.6-d*1.1,0.,1.);float gl=.35,sh=30.,wrap=.15;vec3 sss=vec3(0.);" +
            "if(k==1){vec3 ax=vA.xyz;vec3 q=vP-ax*dot(vP,ax);float f=vn(q*760.+ax*dot(vP,ax)*26.);float f2=vn(q*230.+ax*dot(vP,ax)*9.);b*=.74+.38*f2+.34*(f-.5)*(.4+.6*near);b=mix(b,b*vec3(1.35,1.2,1.15)+.02,smoothstep(.62,.9,f)*.4);gl=.34;sh=26.;wrap=.25;sss=vec3(.10,.012,.008);}" +
            "else if(k==2){float f=vn(vP*170.)*.6+vn(vP*620.)*.4;b*=.80+.34*f;b=mix(b,b*vec3(.86,.72,.55),smoothstep(.55,.85,vn(vP*42.))*.45);gl=.13;sh=14.;wrap=.12;}" +
            "else if(k==3){float f=vn(vP*900.);b*=.93+.1*vn(vP*36.)+.08*(f-.5)*near;gl=.16;sh=16.;wrap=.32;sss=vec3(.11,.03,.016);if(uRobe.w>.5&&vR.z>.4){vec3 c=coat(vP,N,1.);float p=museau(vR),h=smoothstep(.0011,.0004,abs(vR.x))*step(vR.y,.671)*step(.45,vR.z);b=mix(c*c*.9,uNose*uNose*(1.-.5*h),p);gl=mix(.03,.55,p);sh=mix(16.,34.,p);sss*=1.-p;}else if(uRobe.w<.5&&uLid.z>.5&&vR.z>.2&&vR.y>.19){vec2 g=(vP.xy-vO.xy)/uUnit;float hw=mix(.0012,.0060,smoothstep(-.0045,.0012,g.y));float p=smoothstep(.0009,-.0003,abs(g.x)-hw)*smoothstep(.0030,.0018,g.y+abs(g.x)*.12);" +
            "vec3 c=coat(vP,N,1.);c=c*c*.92;b=mix(mix(c,b,.18*smoothstep(.75,.9,min(c.g,c.b))),b*(1.-.55*smoothstep(.0009,.0002,abs(g.x))*step(g.y,.0002)),p);gl=mix(.03,.5,p);}}" +
            "else if(k==4){float f=vn(vP*130.);b*=.86+.24*f;N=normalize(N+(vec3(vn(vP*380.),vn(vP*380.+7.),vn(vP*380.+13.))-.5)*.16*near);gl=.75;sh=60.;wrap=.22;sss=b*.12;}" +
            "else if(k==5){gl=.55;sh=44.;wrap=.2;b*=.9+.16*vn(vP*300.);}" +
            "else if(k==6){vec3 ax=vA.xyz;vec3 q=vP-ax*dot(vP,ax);b*=.86+.24*vn(q*640.+ax*dot(vP,ax)*30.);gl=.3;sh=24.;}" +
            "else if(k==7){float f=vn(vP*240.);b*=.8+.36*f;N=normalize(N+(vec3(f,vn(vP*240.+5.),vn(vP*240.+9.))-.5)*.35);gl=.45;sh=30.;wrap=.3;sss=vec3(.06,.04,.01);}" +
            "else if(k==8){float f=max(uRobe.w>.5?smoothstep(.02,.14,vZ):smoothstep(.03,.09,vZ),uRobe.w>.5?max(step(vR.y,.715),uRobe.z):step(vR.y,.255))*step(.02,uCoat.z);vec3 c=coat(vP,N,vE);c*=c;vec3 skin=uCoat.z<.02?c*(.9+.2*vn(vP*36.)):mix(vec3(.62,.34,.30),c*.6+vec3(.03),.52);if(uRobe.w>.5&&uCoat.z>.02){float hr=vn(vec3(vR.x*260.,vR.y*26.,vR.z*60.)),pr=smoothstep(.742,.785,vR.y);skin=mix(vec3(.17,.105,.092)*(.55+.55*pr),c*.62+vec3(.010),.42+.30*smoothstep(.45,.75,hr)*(1.-.4*pr));}" +
            // Chat nu : plis de la peau
            "if(uCoat.z<.05){float w=vn(vP*vec3(26.,70.,46.)+vn(vP*20.)*2.);N=normalize(N+(vec3(w,vn(vP*70.+5.),vn(vP*54.+9.))-.5)*.34*(1.-vE*.5));skin*=.86+.22*w;}b=mix(skin,c*mix(.9,.62,smoothstep(.1,.4,vZ)),f);gl=mix(.22,.03,f);sh=16.;wrap=.32;sss=vec3(.10,.03,.018)*(1.-f);if(uCoat.w<.5){float w=vn(vP*60.),y=vn(vP*240.);b=vec3(.50,.27,.215)*(.82+.22*w+.10*y);gl=.30;sh=22.;sss=vec3(.11,.03,.018);}if(uRobe.w>.5)b*=.80+.40*vn(vP*vec3(420.,640.,420.)*(1.-.5*step(near,.3)));if(uRobe.w>.5&&vR.z>.33){float p=museau(vR),l=smoothstep(.05,.0,vZ)*smoothstep(.675,.66,vR.y)*smoothstep(1.35,1.7,bout(vR));b=mix(b,uNose*uNose+.004,max(p,l*.85));gl=mix(gl,.5,p);}}" +
            "else if(k==9){gl=.2;sh=20.;wrap=.5;}" +
            "else if(k==10){vec3 D=normalize(vP-vO),A=normalize(vA.xyz),h=normalize(cross(vec3(0.,1.,0.),A)),u=cross(A,h);float a=dot(D,A),q=length(D-A*a);vec2 e=vec2(dot(D,h),dot(D,u));if(a>0.&&q<.72){vec3 uI=mix(vec3(dot(uIris,vec3(.3,.55,.15))),uIris,.74)*.92;float ray=vn(vec3(atan(e.y,e.x)*9.,q*6.,1.));b=uI*uI*(.55+.7*ray)*(1.25-.7*smoothstep(.45,.72,q));b=mix(b,uI*uI*vec3(1.35,1.15,.7),smoothstep(.36,.2,q)*.5);" +
            "float p=length(e/(uRobe.w>.5?vec2(.27):vec2(.29,.42)));b=mix(vec3(.004),b,smoothstep(.92,1.06,p));b=mix(b,vec3(.01),smoothstep(.66,.72,q));}else if(a>0.)b=mix(vec3(.02,.012,.01),b,smoothstep(.78,1.,q));gl=1.6;sh=190.;wrap=.15;if(uLid.z>.5){float L=a<=0.?-1.:lid(vec2(e.x*sign(vO.x),e.y));" +
            // Ombre de la paupière du haut, coin interne rosé, bord sombre et humide, puis le poil ras
            "float w=smoothstep(.0,.16,L+.10*step(e.y,0.));b*=.35+.65*w;float cn=smoothstep(-.43,-.55,e.x*sign(vO.x))*step(0.,L);b=mix(b,vec3(.42,.16,.14),cn);" +
            "if(L<0.){float r=smoothstep(-.10,-.065,L),up=step(0.,e.y);vec3 f=coat(vP,N,1.);f*=f;f*=.66+.5*vn(vP*vec3(420.,900.,420.));vec3 cl=coat(vP,vec3(0.,-1.,0.),0.);f=mix(f,mix(f,cl*cl,.55)*1.12,smoothstep(-.30,-.10,L)*(1.-step(3.5,uCoat.x)*step(uCoat.x,4.5)));f*=1.-.45*up*smoothstep(.035,.0,abs(L+.21));vec3 k2=coat(vP,vec3(0.,1.,0.),0.);b=mix(f,mix(vec3(.022,.014,.012),vec3(.34,.17,.15),smoothstep(.80,.93,min(k2.g,k2.b))),r);gl=mix(.03,.4,r);sh=mix(16.,60.,r);wrap=.34;}}}" +
            "float nk=dot(N,uKey),nf=dot(N,uFill);float kd=max(0.,(nk+wrap)/(1.+wrap)),fd=max(0.,(nf+wrap)/(1.+wrap));" +
            "vec3 H=normalize(uKey+V);float sp=pow(max(dot(N,H),0.),sh)*gl;float fr=pow(1.-max(dot(N,V),0.),4.);" +
            "vec3 c=b*(vec3(1.18,1.12,1.03)*kd+vec3(.28,.33,.42)*fd+mix(vec3(.10,.085,.08),vec3(.17,.19,.23),N.y*.5+.5))+sss*(1.-abs(nk))*.8+vec3(1.,.97,.92)*sp*.42+vec3(.5,.6,.75)*fr*(.08+gl*.22);" +
            "c=mix(c,vec3(1.,.72,.2)*(.35+.9*kd)+vec3(.9,.7,.3)*fr,vC.a*(.42+.10*sin(uT*4.)));" +
            "c*=uDim;c=c/(1.+max(c.r,max(c.g,c.b))*.18);o=vec4(sqrt(max(c,0.)),1.);}\n";

    private int prog, vao, tex, pFur, pTex;
    private final int[] images = new int[2];
    private final java.util.ArrayList<int[]> skins = new java.util.ArrayList<>();
    private final int[] progs = new int[2];
    private boolean fading;
    private final int[] buf = new int[3];
    private int uVP, uPar, uPass, uEye, uKey, uFill, uCut, uT, uDim;
    private Model model;
    private FloatBuffer par;
    private int rows;
    private boolean needPar;
    private final java.util.ArrayList<int[]> solid = new java.util.ArrayList<>(), clear = new java.util.ArrayList<>(), fur = new java.util.ArrayList<>();
    /** Nombre de coquilles du pelage. */
    int shells = OLD ? 7 : 16;
    float time, dim = 1;
    private int shownSelected = -2;

    void init() {
        all[0] = all[1] = null;
        pTex = GlUtil.program(VT, FT);
        noise();
        vao = 0;
        model = null;
    }

    /** Ombrages compilés à part pour le chien : son calcul de robe ne doit pas ralentir le chat ni l'humain. */
    private final int[][] all = new int[2][];

    private void species(boolean dog) {
        int k = dog ? 1 : 0;
        if (all[k] == null) {
            String coat = COAT.replace("%r", dog ? ROBE : "in vec3 vR;uniform vec4 uRobe;uniform vec3 uNose;float bout(vec3 r){return 9.;}float museau(vec3 r){return 0.;}vec3 robe(vec3 N){return N;}\n");
            String fs = only(FS.replace("%c", coat + LID), dog), vs = VS.replace("%l", LID);
            all[k] = new int[]{GlUtil.program(vs, fs.replace("%s", "")), GlUtil.program(vs, fs.replace("%s", "#define TROUS")), GlUtil.program(only(VF, dog), only(FF.replace("%c", coat), dog))};
        }
        progs[0] = all[k][0];
        progs[1] = all[k][1];
        pFur = all[k][2];
    }

    private static String only(String s, boolean dog) {
        return s.replace("uRobe.w>.5", dog ? "true" : "false").replace("uRobe.w<.5", dog ? "false" : "true").replace("uPoil.w>.5", dog ? "true" : "false").replace("uPoil.y>0.", dog ? "uPoil.y>0." : "false");
    }

    private void use(int p) {
        prog = p;
        glUseProgram(p);
        uVP = glGetUniformLocation(prog, "uVP");
        uPar = glGetUniformLocation(prog, "uPar");
        uPass = glGetUniformLocation(prog, "uPass");
        uEye = glGetUniformLocation(prog, "uEye");
        uKey = glGetUniformLocation(prog, "uKey");
        uFill = glGetUniformLocation(prog, "uFill");
        uCut = glGetUniformLocation(prog, "uCut");
        uT = glGetUniformLocation(prog, "uT");
        uDim = glGetUniformLocation(prog, "uDim");
        glUniform1i(glGetUniformLocation(prog, "uN"), 3);
        Race r = model == null ? null : model.body.race;
        // Tête ronde : yeux ronds et droits ; tête en triangle : yeux en amande, plus inclinés
        float k = r == null ? 0 : Math.max(0, Math.min(1, (r.head - 0.84f) / 0.33f));
        glUniform3f(glGetUniformLocation(prog, "uLid"), 0.39f + 0.09f * k, 0.38f - 0.20f * k, r != null && model.coated() ? 1 : 0);
        glUniform4f(glGetUniformLocation(prog, "uRobe"), r == null ? 0 : r.mask, r == null ? 0 : r.white, r != null && (r.fold > 0.4f || r.fold < 0) ? 1 : 0, r != null && r.dog ? 1 : 0);
        if (r == null) return;
        if (r.dog) glUniform3f(glGetUniformLocation(prog, "uLid"), 0.45f, 0.16f, model.coated() ? 1 : 0);
        rgb("uNose", r.nose);
        glUniform4f(glGetUniformLocation(prog, "uPoil"), r.beard, r.curl, r.even, r.dog ? 1 : 0);
        // Oreille droite : poil ras, la pointe reste nette ; oreille tombante : franges
        glUniform1f(glGetUniformLocation(prog, "uDroite"), r.fold <= 0 ? 1 : 0);
        rgb("uK0", r.colors[0]);
        rgb("uK1", r.colors[1]);
        rgb("uK2", r.colors[2]);
        rgb("uIris", r.eyes);
        glUniform4f(glGetUniformLocation(prog, "uCoat"), r.pattern, r.white, r.fur, model.coated() ? 1 : 0);
        glUniform1f(glGetUniformLocation(prog, "uUnit"), r.unit() * r.size);
    }

    private void rgb(String n, int c) {
        glUniform3f(glGetUniformLocation(prog, n), ((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f);
    }

    /** Texture de bruit (deux tranches voisines dans R et V), attachée pour de bon à l'unité 3. */
    private static void noise() {
        java.util.Random r = new java.util.Random(12);
        byte[] v = new byte[65536], px = new byte[131072];
        r.nextBytes(v);
        for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) {
            px[(y * 256 + x) * 2] = v[y * 256 + x];
            px[(y * 256 + x) * 2 + 1] = v[((y + 17) & 255) * 256 + ((x + 37) & 255)];
        }
        ByteBuffer b = ByteBuffer.allocateDirect(px.length).order(ByteOrder.nativeOrder());
        b.put(px).position(0);
        int[] t = new int[1];
        glGenTextures(1, t, 0);
        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, t[0]);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RG8, 256, 256, 0, GL_RG, GL_UNSIGNED_BYTE, b);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glActiveTexture(GL_TEXTURE0);
    }

    void set(Model m) {
        if (m == model) return;
        int[] id = new int[1];
        if (vao != 0) {
            glDeleteVertexArrays(1, new int[]{vao}, 0);
            glDeleteBuffers(3, buf, 0);
            if (images[0] != 0) glDeleteTextures(2, images, 0);
            images[0] = images[1] = 0;
            glDeleteTextures(1, new int[]{tex}, 0);
            vao = 0;
        }
        model = m;
        if (m == null) return;
        Body b = m.body;
        species(b.who == Body.DOG);
        glGenVertexArrays(1, id, 0);
        vao = id[0];
        glGenBuffers(3, buf, 0);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buf[0]);
        b.vertices.position(0);
        glBufferData(GL_ARRAY_BUFFER, b.nv * Body.STRIDE, b.vertices, GL_STATIC_DRAW);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buf[1]);
        b.indices.position(0);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, b.ni * 4, b.indices, GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_UNSIGNED_SHORT, true, Body.STRIDE, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribIPointer(1, 1, GL_UNSIGNED_SHORT, Body.STRIDE, 6);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 2, GL_BYTE, true, Body.STRIDE, 8);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 1, GL_UNSIGNED_BYTE, true, Body.STRIDE, 10);
        glEnableVertexAttribArray(4);
        glVertexAttribPointer(4, 1, GL_UNSIGNED_BYTE, true, Body.STRIDE, 11);
        if (b.uv != null) {
            glBindBuffer(GL_ARRAY_BUFFER, buf[2]);
            b.uv.position(0);
            glBufferData(GL_ARRAY_BUFFER, b.nv * 4, b.uv, GL_STATIC_DRAW);
            glEnableVertexAttribArray(5);
            glVertexAttribPointer(5, 2, GL_UNSIGNED_SHORT, true, 4, 0);
        }
        if (b.rest != null) {
            glBindBuffer(GL_ARRAY_BUFFER, buf[2]);
            b.rest.position(0);
            glBufferData(GL_ARRAY_BUFFER, b.nv * 8, b.rest, GL_STATIC_DRAW);
            glEnableVertexAttribArray(5);
            glVertexAttribPointer(5, 3, GL_SHORT, true, 8, 0);
        }
        glBindVertexArray(0);
        if (b.uv != null) {
            glGenTextures(2, images, 0);
            for (int k = 0; k < 2; k++) {
                glBindTexture(GL_TEXTURE_2D, images[k]);
                android.opengl.GLUtils.texImage2D(GL_TEXTURE_2D, 0, k == 0 ? b.skin : b.hair, 0);
                glGenerateMipmap(GL_TEXTURE_2D);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
                glTexParameterf(GL_TEXTURE_2D, 0x84FE, 4);      // filtrage anisotrope, ignoré s'il n'existe pas
            }
            glGetError();
        }
        rows = (b.parts.length + ROW - 1) / ROW;
        par = ByteBuffer.allocateDirect(rows * ROW * 4 * 16).order(ByteOrder.nativeOrder()).asFloatBuffer();
        glGenTextures(1, id, 0);
        tex = id[0];
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, ROW * 4, rows, 0, GL_RGBA, GL_FLOAT, null);
        needPar = true;
    }

    /** Une fois par image. */
    void update(float dt) {
        if (model == null) return;
        time = (time + dt) % 600;
        boolean moved = model.update(dt);
        if (!moved && !needPar && shownSelected == model.selected) return;
        needPar = false;
        shownSelected = model.selected;
        for (Body.Part p : model.body.parts) {
            int o = p.index * 16;
            for (int k = 0; k < 3; k++) {
                par.put(o + k, p.lo[k]);
                par.put(o + 4 + k, p.hi[k] - p.lo[k]);
                par.put(o + 8 + k, p.rgb[k]);
                par.put(o + 12 + k, p.axis[k]);
            }
            par.put(o + 3, model.vis[p.index]);
            par.put(o + 7, model.ghost[p.index]);
            par.put(o + 11, p.index == model.selected ? 1 : 0);
            par.put(o + 15, p.kind);
        }
        par.position(0);
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, ROW * 4, rows, GL_RGBA, GL_FLOAT, par);
        fading = false;
        for (float v : model.vis) fading |= v > 0 && v < 1;
    }

    /** Téléphones d'avant 2021 : on passe plus tôt aux maillages allégés. */
    static final boolean OLD = android.os.Build.VERSION.SDK_INT < 31;
    int triangles;

    int calls() {
        return solid.size() + clear.size();
    }

    /** Écart toléré à l'écran (pixels) avant de passer à un maillage plus fin. */
    float tolerance = OLD ? 1.3f : 0.6f;

    /**
     * Choisit ce qui sera tracé : hors de l'image, rien ; petit ou loin, la version allégée dont l'écart
     * ne se voit pas. scale : pixels pour un objet d'un mètre à un mètre ; margin : écart entre les yeux.
     */
    void cull(float[] vp, float[] eye, float scale, float margin) {
        if (model == null) return;
        float[][] pl = new float[4][4];
        for (int k = 0; k < 4; k++) {
            float s = (k & 1) == 0 ? 1 : -1, l = 0;
            for (int i = 0; i < 4; i++) pl[k][i] = vp[i * 4 + 3] + s * vp[i * 4 + k / 2];
            for (int i = 0; i < 3; i++) l += pl[k][i] * pl[k][i];
            l = (float) Math.sqrt(l);
            for (int i = 0; i < 4; i++) pl[k][i] /= l;
        }
        triangles = 0;
        skins.clear();
        runs(solid, model.vis, pl, eye, scale, margin, false);
        runs(clear, model.ghost, pl, eye, scale, margin, false);
        fur.clear();
        if (model.body.race != null && model.body.race.fur > 0.02f && model.coated()) runs(fur, model.vis, pl, eye, scale, margin, true);
    }

    private void runs(java.util.ArrayList<int[]> out, float[] v, float[][] pl, float[] eye, float scale, float margin, boolean furry) {
        out.clear();
        float tol = furry ? tolerance * 4 : tolerance;
        // Une liste par niveau : les structures voisines d'un même niveau se suivent et se tracent d'un coup
        int[][] cur = new int[3][];
        for (Body.Part p : model.body.parts) {
            if (v[p.index] <= 0 || furry && p.kind != Look.FUR) continue;
            float x = (p.lo[0] + p.hi[0]) / 2, y = (p.lo[1] + p.hi[1]) / 2, z = (p.lo[2] + p.hi[2]) / 2;
            float dx = p.hi[0] - x, dy = p.hi[1] - y, dz = p.hi[2] - z, r = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + margin;
            boolean in = true;
            for (float[] q : pl) in &= q[0] * x + q[1] * y + q[2] * z + q[3] > -r;
            if (!in) continue;
            x -= eye[0];
            y -= eye[1];
            z -= eye[2];
            float px = scale / Math.max(0.02f, (float) Math.sqrt(x * x + y * y + z * z) - r);
            if (r * 2 * px < 1.5f + tolerance) continue;
            int level = 0;
            for (int k = 0; k < (furry ? Math.min(1, p.lodError.length) : p.lodError.length); k++) if (p.lodError[k] * px < tol) level = k + 1;
            if (p.tex > 0 && out == solid && model.body.uv != null) {
                skins.add(new int[]{level == 0 ? p.i0 : p.lodStart[level - 1], 3 * (level == 0 ? p.tn : p.lodCount[level - 1]), p.tex});
                triangles += skins.get(skins.size() - 1)[1] / 3;
                continue;
            }
            int i0 = level == 0 ? p.i0 : p.lodStart[level - 1], n = 3 * (level == 0 ? p.tn : p.lodCount[level - 1]);
            triangles += furry ? n / 3 * shells : n / 3;
            int[] c = cur[level];
            if (c != null && c[0] + c[1] == i0) c[1] += n;
            else out.add(cur[level] = new int[]{i0, n});
        }
    }

    private void drawSkins(float[] vp, float[] eye, float[] key, float[] fill, float[] c) {
        int back = prog;
        glUseProgram(pTex);
        glUniformMatrix4fv(glGetUniformLocation(pTex, "uVP"), 1, false, vp, 0);
        glUniform3f(glGetUniformLocation(pTex, "uEye"), eye[0], eye[1], eye[2]);
        glUniform3f(glGetUniformLocation(pTex, "uKey"), key[0], key[1], key[2]);
        glUniform3f(glGetUniformLocation(pTex, "uFill"), fill[0], fill[1], fill[2]);
        glUniform4f(glGetUniformLocation(pTex, "uCut"), c == null ? 0 : c[0], c == null ? 0 : c[1], c == null ? 0 : c[2], c == null ? 1 : c[3]);
        glUniform1f(glGetUniformLocation(pTex, "uT"), time);
        glUniform1i(glGetUniformLocation(pTex, "uPar"), 0);
        glUniform1i(glGetUniformLocation(pTex, "uN"), 3);
        glUniform1i(glGetUniformLocation(pTex, "uImg"), 2);
        glActiveTexture(GL_TEXTURE2);
        // Bord des mèches adouci par l'anticrénelage, sans avoir à trier les triangles
        for (int[] s : skins) {
            glBindTexture(GL_TEXTURE_2D, images[s[2] == 1 ? 0 : 1]);
            glUniform1i(glGetUniformLocation(pTex, "uTex"), s[2]);
            if (s[2] == 2) glEnable(GL_SAMPLE_ALPHA_TO_COVERAGE);
            glDrawElements(GL_TRIANGLES, s[1], GL_UNSIGNED_INT, s[0] * 4);
            glDisable(GL_SAMPLE_ALPHA_TO_COVERAGE);
        }
        glActiveTexture(GL_TEXTURE0);
        glUseProgram(back);
    }

    /** vp et eye dans le repère du corps ; key, fill : directions des deux lumières. */
    void draw(float[] vp, float[] eye, float[] key, float[] fill) {
        if (model == null || vao == 0) return;
        use(progs[fading || model.cutAxis != 0 ? 1 : 0]);
        glUniformMatrix4fv(uVP, 1, false, vp, 0);
        glUniform3f(uEye, eye[0], eye[1], eye[2]);
        glUniform3f(uKey, key[0], key[1], key[2]);
        glUniform3f(uFill, fill[0], fill[1], fill[2]);
        float[] c = model.plane();
        if (c == null) glUniform4f(uCut, 0, 0, 0, 1);
        else glUniform4f(uCut, c[0], c[1], c[2], c[3]);
        glUniform1f(uT, time);
        glUniform1f(uDim, dim);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, tex);
        glUniform1i(uPar, 0);
        glBindVertexArray(vao);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glCullFace(GL_BACK);
        glUniform1i(uPass, 0);
        if (!fur.isEmpty()) {
            Race r = model.body.race;
            use(pFur);
            glUniformMatrix4fv(uVP, 1, false, vp, 0);
            glUniform3f(uEye, eye[0], eye[1], eye[2]);
            glUniform3f(uKey, key[0], key[1], key[2]);
            glUniform3f(uFill, fill[0], fill[1], fill[2]);
            if (c == null) glUniform4f(uCut, 0, 0, 0, 1);
            else glUniform4f(uCut, c[0], c[1], c[2], c[3]);
            glUniform1f(uT, time);
            glUniform1i(uPar, 0);
            glUniform1f(glGetUniformLocation(pFur, "uLen"), r.dog ? 0.0015f + 0.027f * r.fur : (0.006f + 0.016f * r.fur + 0.045f * Math.max(0, r.fur - 0.9f)) * r.size);
            // Poil long : la face garde un poil plus court que le corps
            glUniform1f(glGetUniformLocation(pFur, "uLong"), Math.max(0, Math.min(0.8f, (r.fur - 0.6f) / 1.4f)));
            glUniform1f(glGetUniformLocation(pFur, "uFine"), 1 / r.size);
            int uH = glGetUniformLocation(pFur, "uH"), n = r.fur < 0.6f ? Math.max(5, shells * 2 / 3) : shells;
            glEnable(GL_CULL_FACE);
            // De la pointe vers la racine : ce qui est caché par un poil déjà tracé n'est pas calculé
            for (int k = n; k >= 1; k--) {
                glUniform1f(uH, (float) k / n);
                for (int[] q : fur) glDrawElements(GL_TRIANGLES, q[1], GL_UNSIGNED_INT, q[0] * 4);
            }
            glDisable(GL_CULL_FACE);
            use(progs[fading || model.cutAxis != 0 ? 1 : 0]);
            glUniformMatrix4fv(uVP, 1, false, vp, 0);
            glUniform3f(uEye, eye[0], eye[1], eye[2]);
            glUniform3f(uKey, key[0], key[1], key[2]);
            glUniform3f(uFill, fill[0], fill[1], fill[2]);
            if (c == null) glUniform4f(uCut, 0, 0, 0, 1);
            else glUniform4f(uCut, c[0], c[1], c[2], c[3]);
            glUniform1f(uT, time);
            glUniform1f(uDim, dim);
            glUniform1i(uPar, 0);
        }
        // Après le pelage : la peau cachée par les poils n'est pas calculée
        glUniform1i(uPass, 0);
        for (int[] r : solid) glDrawElements(GL_TRIANGLES, r[1], GL_UNSIGNED_INT, r[0] * 4);
        if (!skins.isEmpty()) drawSkins(vp, eye, key, fill, c);
        // La structure choisie se devine à travers ce qui la cache
        int sel = model.selected;
        if (sel >= 0 && model.vis[sel] > 0.5f && model.isolated == null && model.body.parts[sel].kind != Look.FUR && model.body.parts[sel].tex == 0) {
            Body.Part p = model.body.parts[sel];
            glEnable(GL_BLEND);
            glEnable(GL_CULL_FACE);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            glDepthFunc(GL_GREATER);
            glUniform1i(uPass, 2);
            glDrawElements(GL_TRIANGLES, p.tn * 3, GL_UNSIGNED_INT, p.i0 * 4);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(true);
            glDisable(GL_BLEND);
        }
        if (!clear.isEmpty()) {
            glEnable(GL_BLEND);
            glEnable(GL_CULL_FACE);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            glUniform1i(uPass, 1);
            for (int[] r : clear) glDrawElements(GL_TRIANGLES, r[1], GL_UNSIGNED_INT, r[0] * 4);
            glDepthMask(true);
            glDisable(GL_BLEND);
        }
        glDisable(GL_CULL_FACE);
        glBindVertexArray(0);
    }

}
