"""Actual local audio preview UI acceptance on disposable CI devices only."""
import os
from pathlib import Path
import runpy
import sys
import time
import unittest
import xml.etree.ElementTree as ET

directory=Path(__file__).parent
zip_ui=runpy.run_path(str(directory/"integrated-zip-phone-smoke.py"))
tv_ui=runpy.run_path(str(directory/"integrated-zip-tv-smoke.py"))
phone=zip_ui["phone"]
tv=tv_ui["tv"]
PACKAGE=zip_ui["PACKAGE"]
adb,tree,until=(phone[k] for k in ("adb","tree","until"))
NIGHT=("Videoyu gece moduyla aç (önizleme)","Open video with night mode (preview)")
CENTRE=("Videoyu merkez vurgusuyla aç (önizleme)","Open video with centre emphasis (preview)")
NIGHT_REQUEST=("Bu oturum için gece modu istendi","Night mode requested for this session")
CENTRE_REQUEST=("Bu oturum için merkez vurgusu istendi","Centre emphasis requested for this session")
OBSERVED=("Son sıfırlamadan beri stereo PCM işleme gözlendi","Stereo PCM processing observed since last reset")
NOT_OBSERVED=("Stereo PCM işleme henüz gözlenmedi; ses işlemi atlanabilir","Stereo PCM processing not observed yet; audio may bypass processing")
UNAVAILABLE=("Stereo PCM işleme kanıtı kullanılamıyor","Stereo PCM processing evidence unavailable")
NORMAL=("Video dosyası aç",)
ERROR=(tv_ui["PICKER_ERROR"],)
FRAME=(zip_ui["FIRST_FRAME"],)
CLOSE=("Kapat ve konumu kaydet",)
HOME=("Aile profilleri",)

def visible(root,labels):
    return any(phone["own_visible_text"](root,label) for label in labels)

def target(root,labels):
    candidates=[p for label in labels if (p:=zip_ui["owned_target"](root,label,{PACKAGE})) is not None]
    if len(candidates)>1:
        raise AssertionError("ambiguous localized action")
    return candidates[0] if candidates else None

def action(labels, television):
    if television:
        tv_ui["explore"](lambda r:any(tv_ui["owned_focus"](r,label) for label in labels),str(labels))
        assert any(tv_ui["owned_focus"](tree(),label) for label in labels)
        tv["key"](23)
        return
    for direction in ("down","up"):
        for _ in range(6):
            root=tree()
            pos=target(root,labels)
            if pos:
                adb("shell","input","tap",str(pos[0]),str(pos[1]))
                return
            if root is None or not any(n.get("package")==PACKAGE and n.get("scrollable")=="true" for n in root.iter("node")):
                break
            start,end=("1510","530") if direction=="down" else ("530","1510")
            adb("shell","input","swipe","540",start,"540",end,"400")
            time.sleep(.5)
    pos=until(lambda:target(tree(),labels),"owned action "+str(labels),seconds=20)
    adb("shell","input","tap",str(pos[0]),str(pos[1]))

def requested(root,expected):
    if not visible(root,FRAME):
        return False
    return visible(root,NIGHT_REQUEST)==(expected=="night") and visible(root,CENTRE_REQUEST)==(expected=="centre")

def observation(root,expected):
    states=(visible(root,OBSERVED),visible(root,NOT_OBSERVED),visible(root,UNAVAILABLE))
    return states=={"none":(False,False,False),"observed":(True,False,False),"not_observed":(False,True,False)}[expected]

def run(kind):
    assert kind in ("phone","tv")
    assert os.environ.get("CI")=="true" and os.environ.get("ANDROID_SERIAL")=="emulator-5554"
    assert adb("shell","getprop","ro.kernel.qemu").stdout.strip()=="1"
    television=kind=="tv"
    if television:
        assert tv_ui["has_tv_feature"](adb("shell","pm","list","features").stdout)
        adb("shell","pm","clear",PACKAGE)
        tv["launch_tv"]()
        tv["enter_name"]("AudioTvSmoke")
        action(("Profil ekle",),True)
        tv["expect_state"](lambda s:tv["names"](s)=={"AudioTvSmoke"},"synthetic TV profile")
    else:
        phone["fresh_two_profiles"]()
    before=phone["snapshot"]()
    assert before is not None
    resolved=adb("shell","cmd package resolve-activity --brief -a android.intent.action.OPEN_DOCUMENT -t '*/*'").stdout
    print("Actual picker resolver:",resolved.strip(),flush=True)
    if television and tv_ui["known_stub"](resolved):
        for labels in (NIGHT,CENTRE):
            # Focus and activate only actual D-pad targets; no injected picker result.
            action(labels,True)
            until(lambda:visible(tree(),ERROR),"visible unavailable picker rejection",seconds=25)
            root=until(tree,"TV error hierarchy")
            assert not visible(root,FRAME) and not visible(root,NIGHT_REQUEST) and not visible(root,CENTRE_REQUEST)
            assert not phone["document_picker_visible"]()
            assert phone["snapshot"]()==before
        print("PASS TV D-pad rejects unavailable picker for both explicit modes",flush=True)
        print("TV_PLAYBACK_BLOCKED: no usable system document picker",flush=True)
        return

    filename="erkvision-audio-preview.mp4"
    remote="/sdcard/Download/"+filename
    adb("shell","mkdir","-p","/sdcard/Download")
    adb("push",os.environ["SMOKE_VIDEO"],remote,timeout=90)
    zip_ui["exact_fixture_digest"](os.environ["SMOKE_VIDEO"],remote)
    adb("shell","am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file://"+remote,check=False)
    silent="erkvision-silent-preview.mp4"
    silent_remote="/sdcard/Download/"+silent
    adb("push",os.environ["SMOKE_SILENT_VIDEO"],silent_remote,timeout=90)
    zip_ui["exact_fixture_digest"](os.environ["SMOKE_SILENT_VIDEO"],silent_remote)
    adb("shell","am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file://"+silent_remote,check=False)
    action(NIGHT,television)
    until(phone["document_picker_visible"],"real picker before cancellation",seconds=30)
    adb("shell","input","keyevent","KEYCODE_BACK")
    until(lambda:visible(tree(),HOME) or visible(tree(),NORMAL) or visible(tree(),NIGHT),"household after canceled picker",seconds=40)
    root=until(tree,"canceled picker UI")
    assert not phone["document_picker_visible"]() and not visible(root,FRAME)
    assert not visible(root,NIGHT_REQUEST) and not visible(root,CENTRE_REQUEST)
    assert phone["snapshot"]()==before
    for labels,expected,document,status in ((NORMAL,None,filename,"none"),(NIGHT,"night",filename,"observed"),(CENTRE,"centre",filename,"observed"),(NIGHT,"night",silent,"not_observed")):
        action(labels,television)
        if television:
            tv_ui["pick"](document)
        else:
            zip_ui["select_downloads_document"](document)
        until(lambda:requested(tree(),expected),"first rendered frame and exact requested state "+str(expected),seconds=70)
        until(lambda:observation(tree(),status),"actual observation state "+status,seconds=35)
        if status=="not_observed":
            for _ in range(3):
                time.sleep(1)
                assert observation(tree(),status)
        print("PASS PCM observation",expected or "preserve",status,flush=True)
        action(CLOSE,television)
        until(lambda:visible(tree(),HOME) or visible(tree(),NORMAL) or visible(tree(),NIGHT),"household after playback close",seconds=40)
        assert not visible(tree(),FRAME)
        print("PASS local session",expected or "preserve",flush=True)
        if expected is None:
            print("PASS cancellation preserves normal playback intent and household data",flush=True)
    print("PASS actual normal and both explicit local video sessions",flush=True)
    print("PASS silent clip does not inherit prior PCM observation",flush=True)

class ScopeTests(unittest.TestCase):
    def test_observation_excludes_foreign_and_conflicting_labels(self):
        root=ET.Element("hierarchy")
        self.assertTrue(observation(root,"none"))
        ET.SubElement(root,"node",package="other.app",text=OBSERVED[1],bounds="[0,0][100,40]")
        self.assertTrue(observation(root,"none"))
        node=ET.SubElement(root,"node",package=PACKAGE,text=OBSERVED[1],bounds="[0,0][100,40]")
        self.assertTrue(observation(root,"observed"))
        ET.SubElement(root,"node",package=PACKAGE,text=NOT_OBSERVED[0],bounds="[0,0][100,40]")
        self.assertFalse(observation(root,"observed"))
        root.remove(node)
        self.assertTrue(observation(root,"not_observed"))

    def test_requested_requires_frame_and_exact_mode(self):
        root=ET.Element("hierarchy")
        def node(label,pkg=PACKAGE):
            return ET.SubElement(root,"node",package=pkg,text=label,bounds="[0,0][100,40]")
        self.assertFalse(requested(root,None))
        node(FRAME[0])
        self.assertTrue(requested(root,None))
        wrong=node(NIGHT_REQUEST[1],"other.app")
        self.assertTrue(requested(root,None))
        root.remove(wrong)
        node(NIGHT_REQUEST[1])
        self.assertTrue(requested(root,"night"))
        self.assertFalse(requested(root,None))
        node(CENTRE_REQUEST[0])
        self.assertFalse(requested(root,"night"))
        self.assertFalse(requested(root,"centre"))

if __name__=="__main__":
    if sys.argv[1:]==["--self-test"]:
        unittest.main(argv=[sys.argv[0]])
    else:
        run(sys.argv[1])
