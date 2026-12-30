"""So hai thu muc anh chup cung ten: in phan tram diem anh khac nhau. python so-anh.py CU MOI [thu muc ghi anh khac]"""
import glob, os, sys
from PIL import Image, ImageChops
cu, moi = sys.argv[1:3]
ra = sys.argv[3] if len(sys.argv) > 3 else None
hong = 0
ten = sorted(os.path.basename(f) for f in glob.glob(cu + '/*.png'))
if not ten: sys.exit('Khong co anh trong ' + cu)
for t in ten:
    f = os.path.join(moi, t)
    if not os.path.exists(f): print(t, 'THIEU'); hong += 1; continue
    a, b = Image.open(os.path.join(cu, t)).convert('RGB'), Image.open(f).convert('RGB')
    if a.size != b.size: print(t, 'KHAC CO', a.size, b.size); hong += 1; continue
    w, h = a.size; k = int(w * 0.09)                       # bo thanh trang thai (dong ho, pin) va thanh vuot
    d = ImageChops.difference(a.crop((0, k, w, h - k)), b.crop((0, k, w, h - k)))
    m = d.split(); m = ImageChops.lighter(ImageChops.lighter(m[0], m[1]), m[2]).point(lambda v: 255 if v > 24 else 0)
    p = 100 * m.histogram()[255] / (m.width * m.height)
    dau = '' if p <= 1 else '  <-- xem'
    hong += p > 1
    print(f'{t} {p:.2f}%{dau}')
    if ra and p > 1:
        os.makedirs(ra, exist_ok=True)
        s = Image.new('RGB', (w * 3, h)); s.paste(a, (0, 0)); s.paste(b, (w, 0)); s.paste(m.convert('RGB'), (w * 2, k)); s.save(os.path.join(ra, t))
sys.exit(1 if hong else 0)
