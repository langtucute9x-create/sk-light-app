"""In tam anh ghep ra ghi chu cua GitHub, moi buoc 10 dong."""
import base64, os, sys
k = int(sys.argv[1])
if os.path.exists('nho.avif'):
    b = base64.b64encode(open('nho.avif', 'rb').read()).decode(); l = [b[i:i + 3500] for i in range(0, len(b), 3500)]
    for i, x in list(enumerate(l))[k * 10:k * 10 + 10]: print('::notice title=anh-%02d/%d::%s' % (i, len(l), x))
