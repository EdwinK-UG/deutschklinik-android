#!/usr/bin/env python3
"""tools/side.py OUT.png a.png b.png …: puts pictures next to each other (website left, app right)."""
import sys
from PIL import Image
out, *names = sys.argv[1:]
ims = [Image.open(n).convert('RGB') for n in names]
h = min(1000, max(i.height for i in ims)); ims = [i.resize((round(i.width * h / i.height), h)) for i in ims]
o = Image.new('RGB', (sum(i.width for i in ims) + 12 * (len(ims) - 1), h), '#808080'); x = 0
for i in ims: o.paste(i, (x, 0)); x += i.width + 12
o.save(out)
