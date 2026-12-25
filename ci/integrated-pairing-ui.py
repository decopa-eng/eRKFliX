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
def contains_invitation(root):
    # Retain exact 170-character contract, never print or persist code.
    return root is not None and any(n.get("package")==package and
        re.fullmatch(r"[A-Za-z0-9_-]{170}",n.get("text","")) for n in root.iter("node"))
def invitation_present():
    return contains_invitation(tree())
def scroll_target(root):
    if root is None:return None
    candidates=[]
    for n in root.iter("node"):
        if n.get("package")!=package or n.get("scrollable")!="true" or n.get("enabled")!="true":continue
        m=re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",n.get("bounds",""))
        if not m:continue
        x1,y1,x2,y2=map(int,m.groups())
        if x2-x1>=120 and y2-y1>=160:
            candidates.append(((x2-x1)*(y2-y1),(x1,y1,x2,y2)))
    return max(candidates)[1] if candidates else None
def verify_private_helpers():
    root=ET.Element("hierarchy")
    ET.SubElement(root,"node",{"package":"other.app","text":"A"*170,"scrollable":"true","enabled":"true","bounds":"[0,0][1080,1920]"})
    assert not contains_invitation(root) and scroll_target(root) is None
    node=ET.SubElement(root,"node",{"package":package,"text":"B"*169,"scrollable":"true","enabled":"true","bounds":"[200,400][900,1000]"})
    assert not contains_invitation(root) and scroll_target(root)==(200,400,900,1000)
    node.set("text","B"*170)
    assert contains_invitation(root)
    node.set("text","B"*171)
    assert not contains_invitation(root)
verify_private_helpers()
def start():
    tap("İki dakikalık davet oluştur","Create two-minute invitation")
    deadline=time.monotonic()+60
    swipes=0
    seen_busy=seen_notice=seen_failure=False
    while time.monotonic()<deadline:
        r=tree()
        if contains_invitation(r):return
        busy=own(r,"İşlemi iptal et","Cancel operation")
        failed=own(r,"İşlem tamamlanamadı. Yerel kayıt korunur; iki cihazın durumunu kontrol edin.",
                   "Operation not completed. Local data is retained; check both devices.")
        notice=own(r,"Gizli davet. Yalnızca fiziksel olarak güvendiğiniz cihazla paylaşın; ekran görüntüsü veya bulut kaydı almayın.",
                   "Secret invitation. Share only with a physically trusted device. Do not capture or upload it.")
        seen_busy|=busy;seen_notice|=notice;seen_failure|=failed
        if failed:break
        # QR canvas and code are below the offer button in a scrollable
        # Compose dialog. Only scroll the app-owned enabled panel during offer.
        bounds=scroll_target(r) if busy else None
        if bounds and swipes<6:
            x1,y1,x2,y2=bounds
            x=(x1+x2)//2
            adb("shell","input","swipe",str(x),str(y1+(y2-y1)*4//5),
                str(x),str(y1+(y2-y1)//5),"350")
            swipes+=1
        time.sleep(.5)
    # Boolean diagnostics only, never text, screenshots, XML, or secret.
    print("Invitation diagnostic: busy=%s notice=%s failure=%s scrolls=%d" %
          (seen_busy,seen_notice,seen_failure,swipes),flush=True)
    raise AssertionError("actual synthetic invitation generated")
open_dialog()
input_host()
start()
print("PASS actual profile pairing dialog creates invitation from selected media",flush=True)
tap("İşlemi iptal et","Cancel operation")
# Cancellation must remove the active offer; scroll back only in the identified
# app-owned panel to reveal the initial controls, then require unpaired state.
def cancelled_panel():
    r=tree()
    if contains_invitation(r) or own(r,"İşlemi iptal et","Cancel operation"):return False
    if own(r,"Eşleştirme yok","Not paired"):return True
    bounds=scroll_target(r)
    if bounds:
        x1,y1,x2,y2=bounds;x=(x1+x2)//2
        adb("shell","input","swipe",str(x),str(y1+(y2-y1)//5),
            str(x),str(y1+(y2-y1)*4//5),"350")
    return False
wait(cancelled_panel,"invitation cleared after cancel")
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
