"""עזר לבדיקת המסכים באמולטור נפרד (פורט 5596), בלי לגעת באמולטור של צ'אט אחר.

הפעלת האמולטור (ברקע), ואז המתנה ל-"Boot completed" ועוד דקה שהעומס ירד:
  "%LOCALAPPDATA%\\Android\\Sdk\\emulator\\emulator.exe" -avd Medium_Phone_API_36.1 -read-only -no-snapshot -no-window -no-audio -memory 2048 -cores 4 -port 5596
סגירה: adb -s emulator-5596 emu kill

דוגמה (מתיקיית tools, עם PYTHONUTF8=1):
  python -c "from emulator import *; prepare(); install(); tap('תרגול',True); shot('1'); print(texts())"
"""
import glob, os, re, shutil, subprocess, sys, tempfile, time
import xml.etree.ElementTree as T

ADB = os.path.expandvars(r'%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe')
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TMP = os.path.join(tempfile.gettempdir(), 'hazannetz-test')
os.makedirs(TMP, exist_ok=True)
sys.stdout.reconfigure(encoding='utf-8')


def adb(*a, raw=False):
    r = subprocess.run([ADB, '-s', 'emulator-5596', *a], capture_output=True, timeout=60)
    return r.stdout if raw else (r.stdout + r.stderr).decode('utf-8', 'replace')


def sh(*a): return adb('shell', *a)


def prepare():
    """מסך דלוק, בלי חלונות "לא מגיב", שעון ישראל, וניווט בלחצנים (מחוות הניווט משבשות גלילה במסך מוקטן)."""
    sh('settings', 'put', 'global', 'hide_error_dialogs', '1'); sh('svc', 'power', 'stayon', 'true'); sh('input', 'keyevent', '224')
    sh('cmd', 'alarm', 'set-timezone', 'Asia/Jerusalem')
    sh('cmd', 'overlay', 'enable-exclusive', '--category', 'com.android.internal.systemui.navbar.threebutton')


def install():
    p = os.path.join(TMP, 'test.apk'); shutil.copy(os.path.join(ROOT, 'HazanNetz.apk'), p)   # adb והנתיב בעברית לא תמיד מסתדרים
    print(adb('install', '-r', p).strip()[-20:]); sh('am', 'start', '-n', 'com.hazan.netz/.MainActivity'); time.sleep(4)


def shot(n):
    """צילום מסך אל TMP. עובד גם כש-texts נכשל."""
    p = os.path.join(TMP, n + '.png')
    with open(p, 'wb') as f: f.write(adb('exec-out', 'screencap', '-p', raw=True))
    return p


def nodes():
    for _ in range(4):
        x = adb('exec-out', 'uiautomator', 'dump', '/dev/tty', raw=True).decode('utf-8', 'replace'); i = x.find('<?xml'); j = x.rfind('</hierarchy>')
        if i >= 0 and j > 0:
            return [(n.get('text') or n.get('content-desc') or '', list(map(int, re.findall(r'\d+', n.get('bounds')))), n.get('class')) for n in T.fromstring(x[i:j + 12]).iter('node')]
        time.sleep(.5)
    raise SystemExit('אין תוכן מסך (המסך מתעדכן כל שנייה, או שהאמולטור עמוס): ' + x[:200])


def texts(): return [t for t, _, _ in nodes() if t]


def size():
    v = re.findall(r'(\d+)x(\d+)', sh('wm', 'size'))[-1]; return int(v[0]), int(v[1])


def tapxy(x, y): sh('input', 'tap', str(x), str(y))


def tap(s, exact=False, n=0, scroll=True):
    """לחיצה על טקסט, עם גלילה למטה אם הוא לא נראה."""
    for _ in range(9):
        m = [b for t, b, _ in nodes() if (t == s if exact else s in t) and b[3] - b[1] > 4]
        if len(m) > n: b = m[n]; tapxy((b[0] + b[2]) // 2, (b[1] + b[3]) // 2); time.sleep(.5); return
        if not scroll: break
        w, h = size(); sh('input', 'swipe', str(w // 2), str(int(h * .62)), str(w // 2), str(int(h * .25)), '600'); time.sleep(.4)
    raise SystemExit(f'לא נמצא: {s}\n' + ' | '.join(texts()))


def screen(px=None, density=None):
    """screen('480x640', 320) = מסך 240x320. בלי ארגומנטים - חזרה לגודל הרגיל."""
    sh('wm', 'size', px or 'reset'); sh('wm', 'density', str(density or 'reset')); time.sleep(4)
