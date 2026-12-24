"""Exact candidate APK: translate a known SRT, preserve source, add and select actual track."""
from pathlib import Path
import json
import runpy
import sys
import re

h=runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")))
adb,tap,until,visible,tree=(h[k] for k in ("adb","tap","until","visible","tree"))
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

root=Path(sys.argv[1])
reference=json.loads(Path(sys.argv[2]).read_text())
rows=reference["cases"]
assert len(rows)==8
def timestamp(ms):
    return f"{ms//3600000:02}:{ms//60000%60:02}:{ms//1000%60:02},{ms%1000:03}"
def srt(field):
    return "\n\n".join(f"{i+1}\n{timestamp(1000+i*4000)} --> {timestamp(3500+i*4000)}\n{row[field]}" for i,row in enumerate(rows))+"\n\n"
source=srt("source")
expected=srt("translation")
(root/"erkvision-translation-source.srt").write_text(source,encoding="utf-8")
h["fresh_two_profiles"]()
remote="/sdcard/Download/"
adb("shell","mkdir","-p",remote)
for name in ("erkvision-translation-video.mp4","erkvision-translation-source.srt"):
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
pick("erkvision-translation-video.mp4")
pick("erkvision-translation-source.srt")
until(lambda:visible("İlk görüntü alındı · Video boyutu: 640 × 360"),"actual player first frame",seconds=45)
tap_own("İngilizce SRT’yi Türkçeye çevir (deneysel)","Translate English SRT to Turkish (experimental)")
tap_own("Seçili İngilizce SRT’yi çevir","Translate selected English SRT")
until(lambda:own_label("Türkçe parçayı ekle","Add Turkish track"),"complete local translation",seconds=180)
# Verify exact isolated synthetic session output via the debuggable APK, not a real user.
package=h["PACKAGE"]
def app_files():
    r=adb("shell","run-as",package,"find","cache/erkvision-local-subtitles","-type","f").stdout.splitlines()
    return [x.strip() for x in r if x.strip().endswith(".srt")]
files=app_files()
assert len(files)==2,files
translated=[x for x in files if x.endswith("/erkvision-translated-tr.srt")]
assert len(translated)==1
original=[x for x in files if x not in translated]
assert len(original)==1
assert adb("shell","run-as",package,"cat",original[0]).stdout.strip()==source.strip()
assert adb("shell","run-as",package,"cat",translated[0]).stdout.strip()==expected.strip()
print("PASS actual local translated SRT equals independent reference; original unchanged",flush=True)
tap_own("Türkçe parçayı ekle","Add Turkish track")
until(lambda:own_label("Türkçe parça eklendi. Ses ve altyazı menüsünden Türkçe veya orijinali seçin.","Turkish track added. Select it or the original in the track menu."),"actual track added",seconds=60)
tap("Tamam",scroll=False)
tap("Ses ve altyazı seçimi",scroll=False)
def track(root,kind):
    if root is None:return None
    for n in root.iter("node"):
        label=n.get("text","")
        if n.get("package")==package and " · " in label and kind in label:
            return label
    return None
tr=h["dialog_find"](lambda root:track(root,"Türkçe (yerel AI)"))
if not tr.startswith("Seçili: "):
    tap(tr,scroll=False)
    until(lambda:visible("Seçili: "+tr),"actual translated native text track selected")
print("PASS Turkish track selected in actual native player",flush=True)
original_track=h["dialog_find"](lambda root:track(root,"Harici altyazı"))
if not original_track.startswith("Seçili: "):
    tap(original_track,scroll=False)
    until(lambda:visible("Seçili: "+original_track),"original subtitle selected again")
print("PASS original native subtitle remains selectable",flush=True)
tap("Tamam",scroll=False)
tap("Kapat ve konumu kaydet",scroll=False)
until(lambda:visible("Aile profilleri"),"normal player exit")
