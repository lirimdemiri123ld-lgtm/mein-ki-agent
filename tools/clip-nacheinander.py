# Kühlschrank-Clip: im Original fliegen Milch und Eier gleichzeitig heraus.
# Hier wird der Schluss neu gesetzt: zuerst die Milch (Eier bleiben stehen), danach die Eier (Milch steht schon in der Tür).
# Aufruf: python3 tools/clip-nacheinander.py <ordner-original> <ordner-neu>
import sys, numpy as np
from PIL import Image, ImageFilter
src, dst = sys.argv[1], sys.argv[2]
load = lambda k: np.asarray(Image.open(f'{src}/f{k:03d}.webp').convert('RGBA')).astype(np.float32)
def save(a, k): Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), 'RGBA').save(f'{dst}/f{k:03d}.webp', quality=82, method=4)
H, W = load(0).shape[:2]
yy, xx = np.mgrid[0:H, 0:W]
def eier_seite(f):
    # Bereich, in dem sich nur die Eier bewegen (links unten); die Milch ist ab Bild 51 rechts oben davon
    grenze = 240 if f <= 52 else 228
    m = (xx >= 356) & (xx <= 648) & (yy >= 182) & (yy <= 404) & ((xx < 515) | (yy > grenze)) & ~((((xx - 322) / 80.0) ** 2 + ((yy - 367) / 70.0) ** 2) < 1)   # der Salatkopf links unten bewegt sich selbst: nicht anfassen
    return np.asarray(Image.fromarray((m * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.6))).astype(np.float32)[..., None] / 255
ende = load(61)
# Ruhebild für die Eier-Seite: oben aus Bild 45 (Milch noch weit links), unten aus Bild 50 (Salatkopf schon an seinem Platz)
unten = np.clip((yy - 244) / 12.0, 0, 1).astype(np.float32)[..., None]
ruhe = load(45) * (1 - unten) + load(50) * unten
n = 0
for k in range(0, 51): save(load(k), n); n += 1
for f in range(51, 62):   # Milch fliegt, Eier stehen
    a, m = load(f), eier_seite(f); save(a * (1 - m) + ruhe * m, n); n += 1
for f in range(51, 62):   # Eier fliegen, Milch steht
    a, m = load(f), eier_seite(f); save(ende * (1 - m) + a * m, n); n += 1
print(n, 'Bilder')
