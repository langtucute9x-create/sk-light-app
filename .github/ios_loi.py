"""In loi dung va bai thu hong ra ghi chu, de xem duoc khong can dang nhap GitHub. Moi buoc GitHub nhan toi da 10 ghi chu."""
import glob, re, xml.etree.ElementTree as X
def bao(s): print('::error::' + s[:3000].replace('%', '%25').replace('\r', '').replace('\n', '%0A'))
ds = []
for f in glob.glob('**/build/test-results/**/*.xml', recursive=True):
    for t in X.parse(f).getroot().iter('testcase'):
        l = t.find('failure')
        if l is not None: ds.append(t.get('classname') + '.' + t.get('name') + '\n' + (l.text or l.get('message') or '')[:700])
for k in range(0, min(len(ds), 24), 4): bao('\n\n'.join(ds[k:k + 4]))
try: L = open('gradle.log', encoding='utf-8', errors='replace').read().split('\n')
except OSError: L = []
k = [i for i, x in enumerate(L) if re.search(r'^e: |FAILED|went wrong|Undefined symbols|^ld: |Exception|error:|BUILD FAILED|PhaseScript', x)]
if k: bao('\n'.join(x[:300] for i in k[:16] for x in L[i:i + 4]))
bao('\n'.join(x[:300] for x in L[-45:]))
