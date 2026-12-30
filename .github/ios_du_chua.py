"""Nhac nhung tinh nang iPhone phai co ma chua lam (CHUA_LAM trong TinhNang.kt). Chi nhac, chua chan."""
import re
s = open('shared/src/commonMain/kotlin/vn/sklight/app/TinhNang.kt', encoding='utf-8').read()
m = re.search(r'Ban\.IPHONE to setOf\((.*?)\n\)', s, re.S)
ds = [x.replace('\\"', '"') for x in re.findall(r'"((?:[^"\\]|\\.)*)"', m.group(1))] if m else []
print(f'::warning::iPhone con {len(ds)} tinh nang chua lam: ' + '; '.join(ds))
