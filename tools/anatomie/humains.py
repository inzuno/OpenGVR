# Génère les versions réalistes des vues de peau (homme, femme vêtus). Usage : humains.py [motif] [graine]
import sys, os, glob, time; sys.path.insert(0, os.path.expanduser('~/comfy-gen')); from gen import *
O = os.path.expanduser('~/dev/anatomie-src/build/ia'); mot = sys.argv[1] if len(sys.argv) > 1 else ''; gr = int(sys.argv[2]) if len(sys.argv) > 2 else 7
G = 'Keep exactly the same shape, pose, framing, camera angle, proportions and plain grey background. Perfectly flat even diffuse frontal lighting, shadowless, low contrast, neutral white balance, sharp focus.'
def prompt(n):
    h = n[0] == 'm'; q = 'an adult man' if h else 'an adult woman'; v = 'wearing plain grey sports shorts' if h else 'wearing a plain grey sports top and grey sports shorts'
    if 'tete' in n: return f'Turn this 3D render into an ultra realistic studio portrait photograph of {q}. Clean-shaven, natural healthy skin with visible pores, fine texture and subtle colour variation, natural lips, realistic {"short brown hair, soft brown eyebrows, brown eyes" if h else "brown hair tied in a ponytail, soft brown eyebrows, green eyes, no makeup"}. {G}'
    if 'nuque' in n: return f'Turn this 3D render into an ultra realistic photograph of the back of the head, neck and shoulders of {q} with brown hair. Natural skin with visible pores and fine texture. {G}'
    if 'main' in n: return f'Turn this 3D render into an ultra realistic photograph of the hand and forearm of {q}. Natural skin with fine lines, knuckle creases, subtle veins and natural fingernails. {G}'
    p = 'torso and arms' if 'buste' in n else 'legs and feet' if 'jambes' in n else 'arm'
    return f'Turn this 3D render into an ultra realistic medical reference photograph of the {p} of {q} {v}. Natural skin with visible pores, fine texture, light freckles and subtle colour variation. {G}'
for p in sorted(glob.glob(O + '/*.png')):
    n = os.path.basename(p)[:-4]
    if n.endswith('_gen') or mot not in n: continue
    t = time.time(); edit([p], prompt(n), f'{O}/{n}_gen.png', seed=gr, denoise=float(os.environ.get('DN', 1)), steps=int(os.environ.get('ST', 4))); print(n, round(time.time() - t, 1), 's', flush=True)
print('FINI')
