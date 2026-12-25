"""Exact integrated phone APK: visible pairing entry, selected local media and cancellation.
Synthetic emulator only. Never print or preserve the invitation or raw hierarchy.
"""
from pathlib import Path
import os
import re
import runpy
import sys
import subprocess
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
    except (RuntimeError,ET.ParseError,subprocess.TimeoutExpired):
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
def enabled_owned(root,*labels):
    if root is None:return None
    parents={child:parent for parent in root.iter() for child in parent}
    for node in root.iter("node"):
        if node.get("package")!=package or node.get("text") not in labels:continue
        current=node
        while current is not None and current.tag=="node":
            if current.get("package")!=package or current.get("enabled")!="true":break
            if current.get("clickable")=="true":
                pos=h["center"](current.get("bounds",""))
                if pos:return pos
            current=parents.get(current)
    return None
def tap(*labels):
    def locate():
        r=tree()
        return enabled_owned(r,*labels)
    pos=wait(locate,"enabled app-owned pairing action")
    adb("shell","input","tap",str(pos[0]),str(pos[1]))
def open_dialog():
    tap("Cihaz eşitlemesi (deneysel)","Device sync (experimental)")
    def ready():
        r=tree()
        if own(r,"Eşleştirme yok","Not paired") and enabled_owned(r,"Tamam","Done"):
            if own(r,"✓ "+label):return "selected"
            if enabled_owned(r,label):return "unselected"
        return None
    state=wait(ready,"idle unpaired panel with original media")
    if state=="unselected":tap(label)
    wait(lambda:own(tree(),"✓ "+label),"selected existing local record")
def endpoint(root):
    # Never return the password field or any invitation text.
    if root is None:return None
    fields=[n for n in root.iter("node") if n.get("package")==package and n.get("class")=="android.widget.EditText" and n.get("enabled")=="true"]
    if len(fields)!=3:return None
    pos=h["center"](fields[0].get("bounds",""))
    if not pos:return None
    return fields[0].get("text",""),fields[1].get("text",""),pos
def same_endpoint():
    current=endpoint(tree())
    return current is not None and current[:2]==("127.0.0.1","48721")
def input_host():
    host,port,pos=wait(lambda:endpoint(tree()),"three exact pairing input fields")
    assert port=="48721","unexpected synthetic port"
    if host!="127.0.0.1":
        # Compose may expose placeholder/label when the field is empty.
        # The initial panel is fresh; type once and check exact resulting value.
        adb("shell","input","tap",str(pos[0]),str(pos[1]))
        adb("shell","input","text","127.0.0.1")
        adb("shell","input","keyevent","4")
    wait(same_endpoint,"exact loopback host and port")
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
    button=ET.SubElement(root,"node",{"package":package,"enabled":"false","clickable":"true","bounds":"[100,100][300,200]","text":"Tamam"})
    assert enabled_owned(root,"Tamam") is None
    button.set("enabled","true")
    assert enabled_owned(root,"Tamam")== (200,150)
    button.set("package","other.app")
    assert enabled_owned(root,"Tamam") is None
    fields=ET.Element("hierarchy")
    for value in ("127.0.0.1","48721","SYNTHETIC-SECRET"):
        ET.SubElement(fields,"node",{"package":package,"class":"android.widget.EditText","text":value,"enabled":"true","bounds":"[100,100][300,200]"})
    assert endpoint(fields)==("127.0.0.1","48721",(200,150))
    fields[1].set("enabled","false")
    assert endpoint(fields) is None
verify_private_helpers()
def start():
    wait(same_endpoint,"exact original loopback endpoint before invitation")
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
# The app's exact AlertDialog confirm action is enabled only when !busy.
# Verify completion independent of the scroll viewport, then reopen from home
# and assert the actual unpaired state before testing listener reuse.
def cancelled_panel():
    deadline=time.monotonic()+40
    last=(False,False,False,False)
    while time.monotonic()<deadline:
        r=tree()
        if r is not None:
            secret=contains_invitation(r)
            busy=own(r,"İşlemi iptal et","Cancel operation")
            done=enabled_owned(r,"Tamam","Done") is not None
            failed=own(r,"İşlem tamamlanamadı. Yerel kayıt korunur; iki cihazın durumunu kontrol edin.",
                       "Operation not completed. Local data is retained; check both devices.")
            last=(secret,busy,done,failed)
            if not secret and not busy and done and not failed:return
        time.sleep(.5)
    print("Cancel diagnostic: visible_code=%s busy=%s enabled_done=%s visible_failure=%s"%last,flush=True)
    raise AssertionError("invitation cancellation reaches idle dialog")
cancelled_panel()
tap("Tamam","Done")
def closed_panel():
    r=tree()
    return r is not None and own(r,"Aile profilleri") and not contains_invitation(r) and not own(r,"Tamam","Done","İşlemi iptal et","Cancel operation")
wait(closed_panel,"idle pairing dialog dismissed")
open_dialog()
assert not invitation_present()
wait(same_endpoint,"original loopback endpoint retained")
assert h["snapshot"]()==saved
print("PASS canceled invitation returns to unpaired state after dialog reopen",flush=True)
# A new valid offer on the same exact port proves release of the old listener.
start()
print("PASS same loopback listener can be reused after explicit cancellation",flush=True)
adb("shell","input","keyevent","KEYCODE_HOME")
time.sleep(2)
adb("shell","am","start","-W","-n",h["ACTIVITY"],timeout=45)
wait(lambda:own(tree(),"Aile profilleri"),"return after background cancellation")
wait(closed_panel,"secret and dialog absent after background")
assert h["snapshot"]()==saved
assert adb("shell","run-as",package,"test","!","-e","no_backup/household/paired-active-v1",check=False).returncode==0
print("PASS canceled foreground invitation preserves original local archive",flush=True)
