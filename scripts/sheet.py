"""Puts test screenshots side by side: python scripts/sheet.py out.png name name ..."""
import sys
from PIL import Image
out, names = sys.argv[1], sys.argv[2:]
n = min(6, len(names)); rows = -(-len(names) // n)
s = Image.new("RGB", (n * 330, rows * 712), "#888")
for i, f in enumerate(names):
    s.paste(Image.open(f"runs/screens/{f}.png").convert("RGB").resize((322, 698), Image.LANCZOS), ((i % n) * 330 + 4, (i // n) * 712 + 6))
s.save(out)
