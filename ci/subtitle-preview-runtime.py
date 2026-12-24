"""Real app-owned UI only; require proposal, explicit application and undo."""
import os
from pathlib import Path
import re
import runpy
import sys

h = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")))
adb, tap, until, visible, tree = (h[k] for k in ("adb","tap","until","visible","tree"))
root = Path(sys.argv[1])
h["fresh_two_profiles"]()
remote = "/sdcard/Download/"
video, subtitle = "erkvision-known-offset.mp4", "erkvision-known-offset.srt"
adb("shell","mkdir","-p",remote)
for name in (video,subtitle):
    adb("push",str(root/name),remote+name,timeout=60)
    adb("shell","am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file://"+remote+name,check=False)
def pick(name):
    until(h["document_picker_visible"],"document picker")
    if not visible(name):
        if h["document_downloads_root"](tree()) is None:
            tap("Show roots",scroll=False)
        pos=until(lambda:h["document_downloads_root"](tree()),"exact system Downloads root")
        adb("shell","input","tap",str(pos[0]),str(pos[1]))
    tap(name,scroll=False)
tap("Video ve altyazı dosyası aç")
pick(video)
pick(subtitle)
until(lambda:visible("İlk görüntü alındı · Video boyutu: 640 × 360"),"actual first frame",seconds=45)
tap("Ses ve altyazı seçimi",scroll=False)
def sidecar(root):
    return next((n.get("text") for n in root.iter("node")
                 if "Harici altyazı" in n.get("text","") and " · " in n.get("text","")),None)
label=h["dialog_find"](sidecar)
if not label.startswith("Seçili: "):
    tap(label,scroll=False)
    until(lambda:visible("Seçili: "+label),"explicit sidecar selection")
h["dialog_find"](lambda root:"Altyazı gecikmesi: 0 ms" if visible("Altyazı gecikmesi: 0 ms") else None)
tap("Tamam",scroll=False)
tap("Otomatik altyazı eşitlemesi (deneysel)")
tap("Seçili ses izini analiz et",scroll=False)
def proposal():
    r=tree()
    if r is None: return None
    for n in r.iter("node"):
        if n.get("package") != h["PACKAGE"]: continue
        m=re.fullmatch(r"Önerilen altyazı gecikmesi: (-?\d+) ms",n.get("text",""))
        if m: return (int(m.group(1)),)
    return None
value=until(proposal,"actual local model proposal",seconds=65)[0]
assert 1100 <= value <= 1900, ("known +1500 ms offset",value)
print("PASS actual local player proposal",value,flush=True)
tap("Gecikmeyi önizle",scroll=False)
until(lambda:visible("Önizlemeyi geri al"),"explicit preview applied")
tap("Tamam",scroll=False)
tap("Ses ve altyazı seçimi",scroll=False)
h["dialog_find"](lambda root: f"Altyazı gecikmesi: {value} ms" if any(n.get("text")==f"Altyazı gecikmesi: {value} ms" for n in root.iter("node")) else None)
print("PASS actual manual timing control reflects accepted preview",flush=True)
tap("Tamam",scroll=False)
tap("Otomatik altyazı eşitlemesi (deneysel)")
tap("Önizlemeyi geri al",scroll=False)
tap("Tamam",scroll=False)
tap("Ses ve altyazı seçimi",scroll=False)
h["dialog_find"](lambda root:"Altyazı gecikmesi: 0 ms" if any(n.get("text")=="Altyazı gecikmesi: 0 ms" for n in root.iter("node")) else None)
print("PASS actual preview undo restores original delay",flush=True)
tap("Tamam",scroll=False)
tap("Kapat ve konumu kaydet",scroll=False)
until(lambda:visible("Aile profilleri"),"normal exit")
