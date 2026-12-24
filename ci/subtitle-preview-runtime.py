"""Real app-owned UI only; require proposal, explicit application and undo."""
import os
from pathlib import Path
import re
import runpy
import sys

h = runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")))
adb, tap, until, visible, tree = (h[k] for k in ("adb","tap","until","visible","tree"))
def own_label(*labels):
    root=tree()
    return next((label for label in labels if h["own_visible_text"](root,label)),None)

def tap_own(*labels):
    def locate():
        r=tree()
        if r is None:return None
        for label in labels:
            if h["own_visible_text"](r,label):
                pos=h["find_target"](r,label)
                if pos:return pos
        return None
    pos=until(locate,"app-owned enabled control: "+ " / ".join(labels),seconds=40)
    adb("shell","input","tap",str(pos[0]),str(pos[1]))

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
# Select a known position near 10 s before opening the analysis control.
# The fixture is 50 s long; the analyzer's 40 s window then starts at zero.
def seekbar():
    r=tree()
    if r is None:return None
    nodes=[n for n in r.iter("node") if n.get("package")==h["PACKAGE"] and n.get("class")=="android.widget.SeekBar" and n.get("enabled")=="true"]
    if len(nodes)!=1:return None
    match=re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",nodes[0].get("bounds",""))
    if not match:return None
    x1,y1,x2,y2=map(int,match.groups())
    if x2-x1<100:return None
    return (x1+int((x2-x1)*.20),(y1+y2)//2)
# At end of playback the controls are visible; otherwise reveal them via
# their actual app-owned frame if needed.
pos=seekbar()
if pos is None:
    r=tree()
    if r is not None and any(n.get("package")==h["PACKAGE"] and n.get("content-desc")=="Show player controls" for n in r.iter("node")):
        tap("Show player controls",scroll=False)
    pos=until(seekbar,"actual player seekbar")
adb("shell","input","tap",str(pos[0]),str(pos[1]))
tap_own("Otomatik altyazı eşitlemesi (deneysel)","Automatic subtitle alignment (experimental)")
tap_own("Seçili ses izini analiz et","Analyze selected track")
def proposal():
    r=tree()
    if r is None: return None
    for n in r.iter("node"):
        if n.get("package") != h["PACKAGE"]: continue
        m=re.fullmatch(r"(?:Önerilen altyazı gecikmesi|Proposed subtitle delay): (-?\d+) ms",n.get("text",""))
        if m: return (int(m.group(1)),)
    return None
value=until(proposal,"actual local model proposal",seconds=65)[0]
assert 1100 <= value <= 1900, ("known +1500 ms offset",value)
print("PASS actual local player proposal",value,flush=True)
tap_own("Gecikmeyi önizle","Preview offset")
until(lambda:own_label("Önizlemeyi geri al","Undo preview"),"explicit preview applied")
tap("Tamam",scroll=False)
tap("Ses ve altyazı seçimi",scroll=False)
h["dialog_find"](lambda root: f"Altyazı gecikmesi: {value} ms" if any(n.get("text")==f"Altyazı gecikmesi: {value} ms" for n in root.iter("node")) else None)
print("PASS actual manual timing control reflects accepted preview",flush=True)
tap("Tamam",scroll=False)
tap_own("Otomatik altyazı eşitlemesi (deneysel)","Automatic subtitle alignment (experimental)")
tap_own("Önizlemeyi geri al","Undo preview")
tap("Tamam",scroll=False)
tap("Ses ve altyazı seçimi",scroll=False)
h["dialog_find"](lambda root:"Altyazı gecikmesi: 0 ms" if any(n.get("text")=="Altyazı gecikmesi: 0 ms" for n in root.iter("node")) else None)
print("PASS actual preview undo restores original delay",flush=True)
tap("Tamam",scroll=False)
tap("Kapat ve konumu kaydet",scroll=False)
until(lambda:visible("Aile profilleri"),"normal exit")
