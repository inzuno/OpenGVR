import sys,json,os,time; sys.path.insert(0,'~/comfy-gen'); from gen import edit
A='~/dev/opengvr/OpenGVR/anato/src/main/assets/'
D={'Labrador':'yellow Labrador retriever','Golden retriever':'golden retriever','Berger allemand':'black and tan German shepherd','Berger belge malinois':'Belgian Malinois, fawn with black mask','Border collie':'black and white rough coat Border collie','Berger australien':'blue merle Australian shepherd with tan and white','Husky sibérien':'grey and white Siberian husky with blue eyes','Beagle':'tricolor beagle','Teckel':'smooth black and tan standard dachshund','Bouledogue français':'brindle French bulldog with white chest','Bulldog anglais':'red and white English bulldog','Carlin':'fawn pug with black mask','Boxer':'fawn boxer with natural floppy ears, black mask, white chest','Rottweiler':'Rottweiler','Dobermann':'black and rust Doberman with natural floppy ears','Dogue allemand':'fawn Great Dane with natural floppy ears and black mask','Dalmatien':'Dalmatian','Caniche':'apricot miniature poodle in simple short even clip','Yorkshire terrier':'Yorkshire terrier with medium pet trim, steel blue and tan','Chihuahua':'smooth coat fawn Chihuahua','Cavalier King Charles':'Blenheim Cavalier King Charles spaniel','Cocker anglais':'golden English cocker spaniel','Jack Russell terrier':'smooth white and tan Jack Russell terrier','Shih tzu':'gold and white shih tzu with puppy cut','Loulou de Poméranie':'orange Pomeranian','Bichon frisé':'white bichon frise','Shiba':'red shiba inu','Akita':'red Japanese akita inu','Saint-Bernard':'Saint Bernard','Bouvier bernois':'Bernese mountain dog','Terre-Neuve':'black Newfoundland dog','Greyhound':'blue grey greyhound','Whippet':'brindle whippet with white chest','Chien du pharaon':'Pharaoh hound','Basset hound':'tricolor basset hound','Welsh corgi pembroke':'red and white Pembroke Welsh corgi','Staffordshire bull terrier':'blue Staffordshire bull terrier with white chest','Épagneul breton':'orange and white Brittany spaniel','Setter irlandais':'Irish red setter','Braque de Weimar':'Weimaraner'}
C={'Européen':'brown mackerel tabby European shorthair','Maine Coon':'brown tabby Maine Coon','Norvégien':'brown tabby and white Norwegian forest cat','Sibérien':'brown tabby Siberian cat','Ragdoll':'seal bicolor Ragdoll','Sacré de Birmanie':'seal point Birman with white gloves','Persan':'cream traditional doll face Persian cat with moderate muzzle','Exotic Shorthair':'red tabby exotic shorthair with moderate muzzle','British Shorthair':'blue British shorthair','Chartreux':'Chartreux','Bleu russe':'Russian blue','Siamois':'seal point modern Siamese','Oriental':'chocolate Oriental shorthair','Abyssin':'ruddy Abyssinian','Bengal':'brown rosetted Bengal','Savannah':'F2 Savannah','Sphynx':'pink Sphynx','Devon Rex':'grey Devon Rex','Cornish Rex':'cream white Cornish Rex','Scottish Fold':'silver tabby Scottish Fold','American Curl':'long-haired brown tabby American Curl','Munchkin':'classic red tabby and white Munchkin','Manx':'brown tabby tailless Manx','Burmese':'sable Burmese','Bombay':'black Bombay','Angora turc':'white Turkish Angora','Turc de Van':'Turkish Van, white with auburn head patches and auburn tail','Mau égyptien':'silver spotted Egyptian Mau','Singapura':'Singapura'}
os.environ.get('X'); import re,unicodedata
slug=lambda s:re.sub('[^a-z]+','_',unicodedata.normalize('NFKD',s.lower()).encode('ascii','ignore').decode())
FOND=', breed-typical proportions, natural fur, plain dark grey background, no text'
R='/tmp/cmp/vues/'
def vues(an,mo): return [('corps34',None),
 ('profil',f'The same {an}, full body, strict side profile view facing left, standing on four legs, whole body with tail and paws visible{mo}{{}}',1024,832),
 ('face',f'The same {an}, full body seen exactly from the front, standing on four legs, looking at the camera, paws visible{mo}{{}}',832,1024),
 ('dos',f'The same {an}, full body seen from behind in three-quarter rear view, standing on four legs, showing back, hips and tail{{}}',1024,832),
 ('teteface',f'The same {an}, head close-up portrait exactly from the front, both ears fully visible{mo}{{}}',832,832),
 ('tete34',f'The same {an}, head close-up portrait, three-quarter view facing left, both ears fully visible{mo}{{}}',832,832),
 ('teteprofil',f'The same {an}, head close-up portrait, strict side profile facing left, ear fully visible{mo}{{}}',832,832)]
def fait(im,p,o,w,h):
    if os.path.exists(o): return
    t=time.time()
    for k in range(4):
        try: edit(im,p,o,7,w,h); print(os.path.basename(o),round(time.time()-t),flush=True); return
        except Exception as e: print('échec',o,str(e)[:300],flush=True); time.sleep(15)
def races():
    L=[]
    for sp,T in (('chien',D),('chat',C)):
        N=[r['n'] for r in json.load(open(A+('races_chien.json' if sp=='chien' else 'races.json')))]; assert set(N)==set(T),set(N)^set(T); L+=[(sp,n,T[n]) for n in N]
    return L
if __name__=='__main__':
    L=races(); print(len(L),'races',flush=True)
    for sp,n,d in L:
        an='dog' if sp=='chien' else 'cat'; mo=', mouth slightly open' if an=='dog' else ''; b=R+f'{sp}_{slug(n)}_'
        for v in vues(f'{d} {an}',mo):
            if v[1] is None: fait([],f'Realistic studio photograph of an adult {d} {an}, full body, standing on four legs, three-quarter front view facing left, whole body including tail and paws visible, eye-level camera{mo}'+FOND,b+'corps34.png',1024,832)
            else: fait([b+'corps34.png'],v[1].format(FOND),b+v[0]+'.png',v[2],v[3])
    print('fini',flush=True)
