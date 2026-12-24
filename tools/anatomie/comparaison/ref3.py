# Par lots : tous les textes sont encodés avant la première image (la « négative » commune, ignorée à cfg 1, dépend de tous)
import sys,os,json,time,urllib.request; sys.path[:0]=['/tmp/cmp','~/comfy-gen']
import gen; from gen import U,LORA,VAE,entree,recup; from ref2 import races,slug,vues,FOND,R
def envoi(g):
    i=json.load(urllib.request.urlopen(urllib.request.Request(U+'/api/prompt',json.dumps({'prompt':g}).encode(),{'Content-Type':'application/json'})))['prompt_id']
    while True:
        try: h=json.load(urllib.request.urlopen(f'{U}/api/history/{i}',timeout=30))
        except Exception: time.sleep(5); continue
        if i in h:
            if h[i]['status']['status_str']!='success': raise RuntimeError(str(h[i]['status'])[-600:])
            return h[i]['outputs']
        time.sleep(1)
def lot(T):    # T : (images, consigne, sortie, largeur, hauteur)
    g={'u':{'class_type':'UNETLoader','inputs':{'unet_name':'qwen_image_edit_2511_fp8mixed.safetensors','weight_dtype':'default'}},'lo':{'class_type':'LoraLoaderModelOnly','inputs':{'model':['u',0],'lora_name':LORA,'strength_model':1.}},'ms':{'class_type':'ModelSamplingAuraFlow','inputs':{'model':['lo',0],'shift':3.1}},'c':{'class_type':'CLIPLoader','inputs':{'clip_name':'qwen_2.5_vl_7b_fp8_scaled.safetensors','type':'qwen_image'}},'v':{'class_type':'VAELoader','inputs':{'vae_name':VAE}}}
    up={}; neg=None
    for k,(im,p,o,w,h) in enumerate(T):
        e={'clip':['c',0],'vae':['v',0],'prompt':p}
        for j,x in enumerate(im):
            if x not in up: up[x]=f'i{len(up)}'; g[up[x]]={'class_type':'LoadImage','inputs':{'image':entree(x)}}
            e[f'image{j+1}']=[up[x],0]
        g[f'p{k}']={'class_type':'TextEncodeQwenImageEditPlus','inputs':e}; g[f'z{k}']={'class_type':'ConditioningZeroOut','inputs':{'conditioning':[f'p{k}',0]}}
        if neg is None: neg=f'z{k}'
        else: g[f'n{k}']={'class_type':'ConditioningCombine','inputs':{'conditioning_1':[neg,0],'conditioning_2':[f'z{k}',0]}}; neg=f'n{k}'
    for k,(im,p,o,w,h) in enumerate(T):
        g[f'm{k}']={'class_type':'FluxKontextMultiReferenceLatentMethod','inputs':{'conditioning':[f'p{k}',0],'reference_latents_method':'index_timestep_zero'}}; g[f'l{k}']={'class_type':'EmptySD3LatentImage','inputs':{'width':w,'height':h,'batch_size':1}}
        g[f'k{k}']={'class_type':'KSampler','inputs':{'model':['ms',0],'positive':[f'm{k}',0],'negative':[neg,0],'latent_image':[f'l{k}',0],'seed':7,'steps':4,'cfg':1.,'sampler_name':'euler','scheduler':'simple','denoise':1.}}
        g[f'd{k}']={'class_type':'VAEDecode','inputs':{'samples':[f'k{k}',0],'vae':['v',0]}}; g[f's{k}']={'class_type':'PreviewImage','inputs':{'images':[f'd{k}',0]}}
    O=envoi(g)
    for k,t in enumerate(T): recup(O[f's{k}']['images'][0],t[2])
def tout(T,n):
    T=[t for t in T if not os.path.exists(t[2])]
    for i in range(0,len(T),n):
        t=time.time()
        for e in range(4):
            try: lot(T[i:i+n]); break
            except Exception as x: print('échec',str(x)[:400],flush=True); time.sleep(15)
        print(f'{min(i+n,len(T))}/{len(T)} {time.time()-t:.0f} s pour {len(T[i:i+n])}',flush=True)
if __name__=='__main__':
    A,B=[],[]
    for sp,n,d in races():
        an='dog' if sp=='chien' else 'cat'; mo=', mouth slightly open' if an=='dog' else ''; b=R+f'{sp}_{slug(n)}_'
        for v in vues(f'{d} {an}',mo):
            if v[1] is None: A.append(([],f'Realistic studio photograph of an adult {d} {an}, full body, standing on four legs, three-quarter front view facing left, whole body including tail and paws visible, eye-level camera{mo}'+FOND,b+'corps34.png',1024,832))
            else: B.append(([b+'corps34.png'],v[1].format(FOND),b+v[0]+'.png',v[2],v[3]))
    print('corps',len(A),flush=True); tout(A,12); print('vues',len(B),flush=True); tout(B,12); print('fini',flush=True)
