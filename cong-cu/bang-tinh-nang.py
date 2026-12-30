"""Bảng tính năng: trang "Tính năng" của file Excel là gốc, docs/tinh-nang.tsv là bản chép cho máy dựng đọc.
  python cong-cu/bang-tinh-nang.py xuat [excel]   ghi lại docs/tinh-nang.tsv theo Excel
  python cong-cu/bang-tinh-nang.py so   [excel]   thoát 1 và in dòng lệch khi hai bên khác nhau
"""
import pathlib, sys
import openpyxl
if hasattr(sys.stdout, 'reconfigure'): sys.stdout.reconfigure(encoding='utf-8')
TSV = pathlib.Path(__file__).resolve().parent.parent / 'docs' / 'tinh-nang.tsv'
DAU = 'Tính năng\tCH Play\tApp Store\tAPK\tCòn phải làm'

def doc(excel):
    s = openpyxl.load_workbook(excel, read_only=True)['Tính năng']
    ra = [DAU]
    for r in s.iter_rows(min_row=5, values_only=True):
        if not r[0] or not r[1]: continue                      # dòng tên nhóm
        o = [str(x or '').strip() for x in (r[0], r[1], r[2], r[3], r[5])]
        assert not any('\t' in x or '\n' in x for x in o), o
        ra.append('\t'.join(o))
    return ra

viec = sys.argv[1] if len(sys.argv) > 1 else ''
excel = sys.argv[2] if len(sys.argv) > 2 else 'S:/canbus/tong quan app sklight.xlsx'
if viec == 'xuat':
    ra = doc(excel); TSV.write_text('\n'.join(ra) + '\n', encoding='utf-8', newline='\n'); print(len(ra) - 1, 'tính năng')
elif viec == 'so':
    a, b = doc(excel), TSV.read_text(encoding='utf-8').splitlines()
    lech = [('Excel: ' + x) for x in a if x not in b] + [('Bản chép: ' + x) for x in b if x not in a]
    print('\n'.join(lech) if lech else f'khớp, {len(a) - 1} tính năng'); sys.exit(1 if lech else 0)
else: sys.exit(__doc__)
