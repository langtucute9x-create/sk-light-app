"""Mo SK Light tren may ao iPhone o tung trang (.github/anh-ios.txt), chup, ghep thanh mot tam nho.
Moi dong: <trang>[:<trang con>][@<px cuon>][!] ; dau ! = khong Demo (chua noi hop)."""
import json, os, re, subprocess, time
from PIL import Image
E = os.environ; os.makedirs('anh', exist_ok=True)
sim = lambda *a, **k: subprocess.run(['xcrun', 'simctl', *a], check=k.pop('check', True), capture_output=True, text=True, **k).stdout
ds = [x for r, l in json.loads(sim('list', 'devices', 'available', '-j'))['devices'].items() if 'iOS' in r for x in l if x['name'].startswith('iPhone')]
print([d['name'] for d in ds])
def hang(n):
    n = n['name']
    return 3 if 'Pro Max' in n else 2 if ('Plus' in n or 'Air' in n) else 0 if ('SE' in n or 'mini' in n) else 1
ds.sort(key=lambda d: (hang(d), d['name'])); may = ds[-1] if E['MAY'] == 'lon' else ds[0]
print('may:', may['name']); I = may['udid']
sim('boot', I, check=False); sim('bootstatus', I, '-b')
if E.get('CHU'): sim('ui', I, 'content_size', E['CHU'])
sim('privacy', I, 'grant', 'bluetooth', 'vn.sklight.app', check=False)
sim('install', I, 'SKLight.app')
sim('io', I, 'screenshot', 'nha.png'); nho = lambda f: Image.open(f).convert('RGB').resize((24, 48)).tobytes(); NHA = nho('nha.png')
def o_nha(f): return sum(abs(x - y) for x, y in zip(nho(f), NHA)) / len(NHA) < 12      # chup trung man hinh chinh cua iPhone
def trang(f): b = nho(f)[24 * 3 * 8:]; return max(b) - min(b) < 6      # man hinh mo app, chua ve gi
hong = []; ims = []
for k, d in enumerate(l.strip() for l in open('.github/anh-ios.txt') if l.strip() and l[0] != '#'):
    t, c, demo = re.match(r'([\d:]+)(?:@(\d+))?(!?)$', d).groups()
    v = dict(os.environ, SIMCTL_CHILD_SKL_TRANG=t, SIMCTL_CHILD_SKL_CUON=c or '0', SIMCTL_CHILD_SKL_DEMO='0' if demo else '1', SIMCTL_CHILD_SKL_TOI=E['TOI'], SIMCTL_CHILD_SKL_NGANG=E.get('NGANG') or '0')
    pid = sim('launch', '--terminate-running-process', I, 'vn.sklight.app', env=v).split()[-1]
    time.sleep(9 if k == 0 else 4.5)
    f = 'anh/%02d-%s.png' % (k, re.sub(r'\W', '_', d)); sim('io', I, 'screenshot', f)
    t0 = time.time()
    if o_nha(f) or trang(f):                 # mo cham: ghi lai app dang lam gi va may co nghen khong
        t1 = time.time(); subprocess.run(['sample', pid, '1', '-file', 'sample.txt'], capture_output=True)
        L = open('sample.txt', errors='replace').read().split('Call graph:')[-1].split('Total number')[0].splitlines() if os.path.exists('sample.txt') else ['khong lay duoc']
        ps = subprocess.run(['ps', '-Ao', 'pcpu,time,comm', '-r'], capture_output=True, text=True).stdout.splitlines()[:9]
        app = subprocess.run(['ps', '-o', 'pid,state,time,etime,pcpu', '-p', pid], capture_output=True, text=True).stdout
        x = '%s | %s | tai may %s / %d nhan | sample %.0fs\n%s\n%s\n%s' % (d, 'man chinh' if o_nha(f) else 'trang', os.getloadavg(), os.cpu_count(), time.time() - t1, app, '\n'.join(q[-90:] for q in ps), '\n'.join(q[:170] for q in L[:70]))
        print('::notice title=dung::' + x[:9000].replace('%', '%25').replace('\n', '%0A'))
    while (o_nha(f) or trang(f)) and time.time() - t0 < 30: time.sleep(2); sim('io', I, 'screenshot', f)
    if time.time() - t0 > 2: print('::notice title=cham::%s hien sau %.0f giay' % (d, 4.5 + time.time() - t0))
    if o_nha(f) or trang(f): hong.append(d + ' (30 giay khong len hinh)')
    if subprocess.run(['ps', '-p', pid], capture_output=True).returncode: hong.append(d)
    im = Image.open(f).convert('RGB')
    if E.get('NGANG') and im.width < im.height: im = im.rotate(90, expand=True)
    im.thumbnail((640, 640) if im.width > im.height else (330, 720)); ims.append(im)
w, h = max(i.width for i in ims) + 6, max(i.height for i in ims) + 6; n = 2 if w > 400 else 5
to = Image.new('RGB', (w * n, h * -(-len(ims) // n)), 'white')
for k, im in enumerate(ims): to.paste(im, (k % n * w, k // n * h))
for q in range(70, 8, -4):
    to.save('nho.avif', quality=q, speed=4)
    if os.path.getsize('nho.avif') < 125000: break
print('tam ghep', to.size, 'chat luong', q, os.path.getsize('nho.avif'))
if hong: print('::error::App bi sap o trang: ' + ', '.join(hong)); raise SystemExit(1)
