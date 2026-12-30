"""Chan khi hai ban Android lech bang tinh nang. Dung: kiem_ban.py <full.apk> <play.apk> [aapt]. Ma 1 = lech."""
import subprocess, sys, zipfile
full, play = sys.argv[1:3]; aapt = sys.argv[3] if len(sys.argv) > 3 else 'aapt'
CHI_XE = ['BootReceiver', 'ScreenReader', 'DriverInService', 'MicEntryActivity', 'MicIconActivity', 'REQUEST_INSTALL_PACKAGES', 'PACKAGE_USAGE_STATS', 'RECEIVE_BOOT_COMPLETED', 'vn.sklight.driver',
          'assets/car3d.glb', 'assets/greet_def0.mp3', 'filament']
CA_HAI = ['NavListener', 'KeepService', 'SkCarService']
def chay(*a): return subprocess.run([aapt, 'dump', *a], capture_output=True, check=True).stdout.decode('utf-8', 'replace')
def doc(p):
    b = chay('badging', p)
    return b.split("versionCode='")[1].split("'")[0], chay('xmltree', p, 'AndroidManifest.xml') + '\n' + '\n'.join(zipfile.ZipFile(p).namelist())
(vf, cf), (vp, cp) = doc(full), doc(play)
loi = [f'ban CH Play con {x}' for x in CHI_XE if x in cp] + [f'ban APK thieu {x}' for x in CHI_XE if x not in cf]
loi += [f'ban {n} thieu {x}' for x in CA_HAI for n, c in (('APK', cf), ('CH Play', cp)) if x not in c]
if 'vn.sklight.plus' in cf + cp: loi.append('con noi toi SK Light Plus')
if vf != vp: loi.append(f'hai ban khac so phien ban: {vf} va {vp}')
for x in loi: print('::error::' + x)
print('khop' if not loi else f'{len(loi)} cho lech'); sys.exit(1 if loi else 0)
