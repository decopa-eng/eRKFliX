"""Exact integrated phone APK: visible pairing entry, selected local media and cancellation.
Synthetic emulator only. Never print or preserve the invitation or raw hierarchy.
"""
from pathlib import Path
import os
import re
import runpy
import sys
import time
import xml.etree.ElementTree as ET

h=runpy.run_path(str(Path(__file__).with_name("phone-profile-smoke.py")))
adb=h["adb"]
assert os.environ.get("CI")=="true" and os.environ.get("ANDROID_SERIAL","").startswith("emulator-")
h["fresh_two_profiles"]()
before=h["snapshot"]()
profile=before["activeId"]
remote="/sdcard/Download/erkvision-pairing-fixture.mp4"
adb("shell","mkdir","-p","/sdcard/Download")
adb("push",sys.argv[1],remote,timeout=60)
adb("shell","am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file://"+remote,check=False)
h["choose_video"]("erkvision-pairing-fixture.mp4")
h["until"](lambda:h["visible"]("İlk görüntü alındı · Video boyutu: 640 × 360"),"actual local first frame",seconds=45)
h["until"](lambda:(r if (r:=h["local_record"](profile)) and r.get("positionMs",0)>=3000 else None),"persisted local playback",seconds=45)
h["tap"]("Kapat ve konumu kaydet",scroll=False)
h["until"](lambda:h["visible"]("Aile profilleri"),"normal return to local profile")
saved=h["snapshot"]()
record=h["local_record"](profile)
assert record and record["media"]["provider"]=="local-document"
label=record.get("displayTitle") or record["media"]["item"][:12]
# From here onward do not use the ordinary harness timeout diagnostic or
# screenshot/logcat collector. Raw XML is held only transiently and deleted.
package=h["PACKAGE"]
path="/sdcard/erkvision-pairing-private.xml"
def tree():
    try:
        adb("shell","uiautomator","dump",path)
        return ET.fromstring(adb("exec-out","cat",path).stdout)
    except (RuntimeError,ET.ParseError):
        return None
    finally:
        adb("shell","rm","-f",path,check=False)
def wait(fn,description,seconds=40):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        r=fn()
        if r:return r
        time.sleep(.5)
    raise AssertionError(description)
def own(root,*labels):
    return root is not None and any(n.get("package")==package and n.get("text") in labels and h["center"](n.get("bounds","")) for n in root.iter("node"))
def tap(*labels):
    def locate():
        r=tree()
        if r is None:return None
        for label in labels:
            if own(r,label):
                pos=h["find_target"](r,label)
                if pos:return pos
    pos=wait(locate,"enabled app-owned pairing action")
    adb("shell","input","tap",str(pos[0]),str(pos[1]))
def open_dialog():
    tap("Cihaz eşitlemesi (deneysel)","Device sync (experimental)")
    wait(lambda:own(tree(),"Eşleştirme yok","Not paired"),"visible unpaired status")
    tap(label)
    wait(lambda:own(tree(),"✓ "+label),"selected existing local record")
def input_host():
    def locate():
        r=tree()
        if r is None:return None
        fields=[n for n in r.iter("node") if n.get("package")==package and n.get("class")=="android.widget.EditText" and n.get("enabled")=="true"]
        # The local-only dialog has exactly IPv4, port and password fields.
        if len(fields)!=3:return None
        return h["center"](fields[0].get("bounds",""))
    pos=wait(locate,"three exact pairing input fields")
    adb("shell","input","tap",str(pos[0]),str(pos[1]))
    adb("shell","input","text","127.0.0.1")
    adb("shell","input","keyevent","4")
def invitation_present():
    r=tree()
    return r is not None and any(n.get("package")==package and re.fullmatch(r"[A-Za-z0-9_-]{170}",n.get("text","")) for n in r.iter("node"))
def start():
    tap("İki dakikalık davet oluştur","Create two-minute invitation")
    wait(invitation_present,"actual synthetic invitation generated")
open_dialog()
input_host()
start()
print("PASS actual profile pairing dialog creates invitation from selected media",flush=True)
tap("İşlemi iptal et","Cancel operation")
wait(lambda:not invitation_present() and own(tree(),"Eşleştirme yok","Not paired"),"invitation cleared after cancel")
# Reopening the same explicit loopback port proves the previous listener released.
start()
adb("shell","input","keyevent","KEYCODE_HOME")
time.sleep(2)
adb("shell","am","start","-W","-n",h["ACTIVITY"],timeout=45)
wait(lambda:own(tree(),"Aile profilleri"),"return after background cancellation")
wait(lambda:not invitation_present(),"secret absent after background")
assert h["snapshot"]()==saved
assert adb("shell","run-as",package,"test","!","-e","no_backup/household/paired-active-v1",check=False).returncode==0
print("PASS canceled foreground invitation preserves original local archive",flush=True)
