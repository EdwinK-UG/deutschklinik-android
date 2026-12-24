"""Turns the simple, fill-only brand SVGs into Android vector drawables.

usage: svg_to_vector.py in.svg out.xml width_dp [fill-override]
"""
import re, sys

src, out, width = sys.argv[1], sys.argv[2], float(sys.argv[3])
override = sys.argv[4] if len(sys.argv) > 4 else None
svg = open(src, encoding="utf-8").read()
x, y, w, h = map(float, re.search(r'viewBox="([^"]+)"', svg).group(1).split())
paths = []
for tag in re.findall(r"<path\b[^>]*>", svg):
    d = re.search(r'\bd="([^"]+)"', tag).group(1)
    fill = override or re.search(r'fill="([^"]+)"', tag).group(1)
    rule = "evenOdd" if "evenodd" in tag else "nonZero"
    paths.append(f'        <path android:fillColor="{fill}" android:fillType="{rule}" android:pathData="{d}"/>')
xml = f'''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{width:g}dp" android:height="{width * h / w:.2f}dp"
    android:viewportWidth="{w:g}" android:viewportHeight="{h:g}">
    <group android:translateX="{-x:g}" android:translateY="{-y:g}">
{chr(10).join(paths)}
    </group>
</vector>
'''
open(out, "w", encoding="utf-8").write(xml)
