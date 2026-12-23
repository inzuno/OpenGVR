# gen.py : pilote ComfyUI (Qwen-Image-Edit 2511 en 4 étapes, ou FLUX.2 klein). Fonctions edit() et texte().
import json, urllib.request, time, os, shutil, uuid, sys
U = 'http://127.0.0.1:8190'; APP = os.path.expanduser('~/comfy-gen/app')
def lance(g):
    r = json.load(urllib.request.urlopen(urllib.request.Request(U + '/prompt', json.dumps({'prompt': g}).encode(), {'Content-Type': 'application/json'}))); i = r['prompt_id']
    while True:
        h = json.load(urllib.request.urlopen(f'{U}/history/{i}'))
        if i in h:
            st = h[i]['status']
            if st['status_str'] != 'success': raise RuntimeError(str(st)[-900:])
            return [os.path.join(APP, 'output', m['subfolder'], m['filename']) for o in h[i]['outputs'].values() for m in o.get('images', [])]
        time.sleep(.5)
def entree(p): n = uuid.uuid4().hex[:10] + '.png'; shutil.copy(p, f'{APP}/input/{n}'); return n
def edit(images, prompt, sortie, seed=1, w=None, h=None, denoise=1., steps=4):
    g = {'u': {'class_type': 'UNETLoader', 'inputs': {'unet_name': 'qwen_image_edit_2511_fp8mixed.safetensors', 'weight_dtype': 'default'}}, 'lo': {'class_type': 'LoraLoaderModelOnly', 'inputs': {'model': ['u', 0], 'lora_name': 'qwen-edit-2511-4steps.safetensors', 'strength_model': 1.}},
         'ms': {'class_type': 'ModelSamplingAuraFlow', 'inputs': {'model': ['lo', 0], 'shift': 3.1}}, 'c': {'class_type': 'CLIPLoader', 'inputs': {'clip_name': 'qwen_2.5_vl_7b_fp8_scaled.safetensors', 'type': 'qwen_image'}}, 'v': {'class_type': 'VAELoader', 'inputs': {'vae_name': 'qwen_image_vae.safetensors'}}}
    p = {'clip': ['c', 0], 'vae': ['v', 0], 'prompt': prompt}
    for k, im in enumerate(images[:3]): g[f'i{k}'] = {'class_type': 'LoadImage', 'inputs': {'image': entree(im)}}; p[f'image{k+1}'] = [f'i{k}', 0]
    g['pos'] = {'class_type': 'TextEncodeQwenImageEditPlus', 'inputs': p}; g['neg'] = {'class_type': 'ConditioningZeroOut', 'inputs': {'conditioning': ['pos', 0]}}
    g['mr'] = {'class_type': 'FluxKontextMultiReferenceLatentMethod', 'inputs': {'conditioning': ['pos', 0], 'reference_latents_method': 'index_timestep_zero'}}
    if w: g['la'] = {'class_type': 'EmptySD3LatentImage', 'inputs': {'width': w, 'height': h, 'batch_size': 1}}
    else: g['la'] = {'class_type': 'VAEEncode', 'inputs': {'pixels': ['i0', 0], 'vae': ['v', 0]}}
    g['k'] = {'class_type': 'KSampler', 'inputs': {'model': ['ms', 0], 'positive': ['mr', 0], 'negative': ['neg', 0], 'latent_image': ['la', 0], 'seed': seed, 'steps': steps, 'cfg': 1., 'sampler_name': 'euler', 'scheduler': 'simple', 'denoise': denoise}}
    g['d'] = {'class_type': 'VAEDecode', 'inputs': {'samples': ['k', 0], 'vae': ['v', 0]}}; g['s'] = {'class_type': 'SaveImage', 'inputs': {'images': ['d', 0], 'filename_prefix': 'gen'}}
    f = lance(g)[0]; shutil.move(f, sortie); return sortie
