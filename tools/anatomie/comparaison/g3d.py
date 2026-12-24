# Photo -> forme 3D (TRELLIS.2 dans ComfyUI), sans texture. Sortie : /tmp/cmp/glb/<espèce>_<race>.glb
import sys,os,time,json,urllib.request,urllib.parse; sys.path[:0]=['/tmp/cmp','~/comfy-gen']
from gen import U,entree; from ref2 import races,slug,R; from ref3 import envoi
def graphe(img,nom,faces=120000):
    N=lambda c,**k:{'class_type':c,'inputs':k}
    K=lambda m,p,n,l,seed,steps,sch:N('KSampler',model=m,positive=p,negative=n,latent_image=l,seed=seed,steps=steps,cfg=7.5,sampler_name='euler',scheduler=sch,denoise=1.)
    return {'im':N('LoadImage',image=img),'bg':N('LoadBackgroundRemovalModel',bg_removal_name='birefnet.safetensors'),'ma':N('RemoveBackground',bg_removal_model=['bg',0],image=['im',0]),
     'cr':N('ImageCropToMask',images=['im',0],masks=['ma',0],width=1024,height=1024,pad_factor=1.1,grow_mask=0,background='#000000'),'cv':N('CLIPVisionLoader',clip_name='dino_v3_L_naf_fp32.safetensors'),'co':N('Trellis2Conditioning',clip_vision_model=['cv',0],image=['cr',0]),
     'un':N('UNETLoader',unet_name='trellis_2_int8_convrot.safetensors',weight_dtype='default'),'va':N('VAELoader',vae_name='trellis_2_shape_vae_bf16.safetensors'),
     'c1':N('CFGOverride',model=['un',0],cfg=1.,start_percent=.667,end_percent=1.),'r1':N('RescaleCFG',model=['c1',0],multiplier=.7),'s1':N('ModelSamplingSD3',model=['r1',0],shift=5.),'l1':N('EmptyTrellis2LatentStructure',batch_size=1),
     'k1':K(['s1',0],['co',0],['co',1],['l1',0],56,12,'normal'),'st':N('VaeDecodeStructureTrellis2',samples=['k1',0],vae=['va',0],resolution='32'),
     'c2':N('CFGOverride',model=['un',0],cfg=1.,start_percent=.769,end_percent=1.),'r2':N('RescaleCFG',model=['c2',0],multiplier=.5),'sh':N('Trellis2ShapeStage',positive=['co',0],negative=['co',1],voxel=['st',0]),'k2':K(['r2',0],['sh',0],['sh',1],['sh',2],42,20,'normal'),
     'up':N('Trellis2UpsampleStage',positive=['sh',0],negative=['sh',1],shape_latent=['k2',0],vae=['va',0],target_resolution=1024),'k3':K(['r2',0],['up',0],['up',1],['up',2],42,12,'simple'),
     'de':N('VaeDecodeShapeTrellis',samples=['k3',0],vae=['va',0]),'dc':N('DecimateMesh',mesh=['de',0],target_face_count=faces,placement_mode='midpoint'),'gl':N('MeshToFile3D',mesh=['dc',0]),'sa':N('Save3DAdvanced',model_3d=['gl',0],filename_prefix='3d/opengvr/'+nom,viewport_state='',width=1024,height=1024)}
def fichiers(o):
    if isinstance(o,dict):
        if 'filename' in o: yield o
        for v in o.values(): yield from fichiers(v)
    elif isinstance(o,list):
        for v in o: yield from fichiers(v)
def fait(image,nom,sortie):
    if os.path.exists(sortie): return
    t=time.time(); O=envoi(graphe(entree(image),nom)); L=[f for f in fichiers(O) if str(f['filename']).endswith(('.glb','.obj'))]
    if not L: raise RuntimeError('pas de fichier : '+json.dumps(O)[:500])
    f=L[0]; open(sortie,'wb').write(urllib.request.urlopen(U+'/api/view?'+urllib.parse.urlencode({'filename':f['filename'],'subfolder':f.get('subfolder',''),'type':f.get('type','output')})).read()); print(nom,round(time.time()-t),'s',os.path.getsize(sortie)//1000,'ko',flush=True)
if __name__=='__main__':
    os.makedirs('/tmp/cmp/glb',exist_ok=True); only=sys.argv[1:]
    for sp,n,d in races():
        s=f'{sp}_{slug(n)}'
        if only and s not in only: continue
        try: fait(R+s+'_corps34.png',s,f'/tmp/cmp/glb/{s}.glb')
        except Exception as e:
            b=e.read().decode()[:1200] if hasattr(e,'read') else ''; print('échec',s,str(e)[:600],b,flush=True)
            if only: break
    print('fini',flush=True)
