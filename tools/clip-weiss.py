# Macht aus einem Clip Einzelbilder auf reinweissem Grund (für «multiply» über weissen Flächen):
# Der hellgraue Hintergrund mit seinem Verlauf wird herausgerechnet, weiche Schatten bleiben.
# Aufruf: python3 weiss.py <video> <name> <sekunden> <fps> <x0,y0,x1,y1 in 1280x720> <breite> <qualität> [leer]
import glob, os, sys, subprocess, shutil
import numpy as np
from PIL import Image
from scipy import ndimage as ndi

video, name, secs, fps, box, W, Q = sys.argv[1], sys.argv[2], float(sys.argv[3]), float(sys.argv[4]), [int(v) for v in sys.argv[5].split(',')], int(sys.argv[6]), int(sys.argv[7])
plate_from_end = len(sys.argv) > 8 and sys.argv[8] == 'leer'
tmp = f'/home/claude/clip/tmp-{name}'; out = f'/home/claude/clip/{name}'
for d in (tmp, out):
    shutil.rmtree(d, ignore_errors=True); os.makedirs(d)
subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-i', video, '-t', str(secs), '-vf', f'fps={fps}', f'{tmp}/f%03d.png'], check=True)
files = sorted(glob.glob(f'{tmp}/f*.png'))
frames = [np.asarray(Image.open(f).convert('RGB')).astype(np.float32) for f in files]

if plate_from_end:
    # Am Ende des Clips ist die Bühne leer: das ist der Hintergrund
    subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-sseof', '-0.3', '-i', video, '-vf', 'fps=12', f'{tmp}/e%02d.png'], check=True)
    ends = [np.asarray(Image.open(f).convert('RGB')).astype(np.float32) for f in sorted(glob.glob(f'{tmp}/e*.png'))]
    plate = np.mean(ends, axis=0)
    plate = np.dstack([ndi.gaussian_filter(plate[..., c], 6) for c in range(3)])
else:
    # Hintergrund schätzen: alles Farbige oder Dunkle (über alle Bilder) ausblenden und durch die
    # übrigen Punkte eine glatte Fläche legen (der Verlauf des Studiolichts ist sanft)
    stack = np.stack(frames[:: max(1, len(frames) // 24)])
    mn = stack.min(axis=3); sat = stack.max(axis=3) - mn
    obj = ((sat > 14) | (mn < 205)).any(axis=0)
    obj = ndi.binary_dilation(obj, iterations=22)
    med = np.median(stack, axis=0)
    h, w = obj.shape
    yy, xx = np.mgrid[0:h, 0:w]
    xn, yn = xx / w * 2 - 1, yy / h * 2 - 1
    terms = lambda x, y: np.stack([x ** a * y ** b for a in range(5) for b in range(5 - a)], axis=-1)
    sel = (~obj)[::6, ::6]
    A = terms(xn[::6, ::6][sel], yn[::6, ::6][sel])
    T = terms(xn, yn)
    plate = np.dstack([T @ np.linalg.lstsq(A, med[::6, ::6, c][sel], rcond=None)[0] for c in range(3)])
    plate = np.clip(plate, 120, 255)
x0, y0, x1, y1 = box
total = 0
for i, a in enumerate(frames):
    n = np.clip(a / plate * 255.0 * 1.03, 0, 255)            # Hintergrund wird Weiss, Rauschen fällt weg
    im = Image.fromarray(n.astype(np.uint8), 'RGB').crop((x0, y0, x1, y1))
    im = im.resize((W, round(W * im.height / im.width)), Image.LANCZOS)
    p = f'{out}/f{i:03d}.webp'
    im.save(p, quality=Q, method=6)
    total += os.path.getsize(p)
shutil.rmtree(tmp)
print(name, len(frames), 'Bilder', im.size, total // 1024, 'KB gesamt,', round(total / 1024 / len(frames), 1), 'KB pro Bild')
