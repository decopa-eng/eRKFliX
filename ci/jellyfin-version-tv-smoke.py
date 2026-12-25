"""Actual TV D-pad -> live synthetic Jellyfin version selection; no coordinate clicks."""
import os
from pathlib import Path
import runpy
import re

assert os.environ.get("CI") == "true" and os.environ.get("ANDROID_SERIAL") == "emulator-5554"
h = runpy.run_path(str(Path(__file__).with_name("jellyfin-phone-smoke.py")), run_name="version_helpers")
tvh = runpy.run_path(str(Path(__file__).with_name("jellyfin-tv-smoke.py")), run_name="version_tv_helpers")
adb, tree, until, select, enter, key = (tvh[k] for k in ("adb","tree","until","select","enter","key"))
PACKAGE = h["PACKAGE"]
TITLE = "Versions Movie (2018)"

def version_target(root, width, height):
    if root is None:
        return None
    labels = {f"Reported source: {width} × {height}", f"Bildirilen kaynak: {width} × {height}"}
    parents = {child: parent for parent in root.iter() for child in parent}
    positions = set()
    for node in root.iter("node"):
        if node.get("package") != PACKAGE:
            continue
        values = set((node.get("text") or "").splitlines() + (node.get("content-desc") or "").splitlines())
        if not labels.intersection(values):
            continue
        current = node
        while current is not None and current.get("package") == PACKAGE:
            if current.get("enabled") != "true":
                break
            if current.get("clickable") == "true":
                pos = h["center"](current.get("bounds", ""))
                if pos:
                    positions.add(pos)
                break
            current = parents.get(current)
    return next(iter(positions)) if len(positions) == 1 else None

def own_focused_control(root, label):
    if root is None:
        return False
    return any(n.get("package")==PACKAGE and n.get("focused")=="true"
        and n.get("enabled")=="true" and any(c.get("package")==PACKAGE
            and label in (c.get("text"),c.get("content-desc")) for c in n.iter("node"))
        for n in root.iter("node"))

def open_jellyfin():
    # The household is a scrollable column; the server button may be below
    # the initial TV viewport. Do not wait for it to become visible by itself.
    tv=tvh["tv"]
    until(lambda: tv["own_household"](tree()),"app-owned household before remote traversal",60)
    label="Jellyfin modunu aç"
    tv["focus"](label)
    until(lambda: own_focused_control(tree(),label),"app-owned enabled server control focused",15)
    key(23)
    print("PASS TV remote reached server action from household",flush=True)

def selftest():
    import xml.etree.ElementTree as ET
    def root(pkg=PACKAGE, enabled="true", duplicate=False):
        row = f'<node package="{pkg}" enabled="{enabled}" clickable="true" bounds="[10,10][100,100]"><node package="{pkg}" enabled="true" text="Reported source: 1280 × 720"/></node>'
        other = row.replace("[10,10][100,100]","[100,100][200,200]") if duplicate else ""
        return ET.fromstring("<hierarchy>"+row+other+"</hierarchy>")
    assert version_target(root(),1280,720)==(55,55)
    assert version_target(root("other.app"),1280,720) is None
    assert version_target(root(enabled="false"),1280,720) is None
    assert version_target(root(duplicate=True),1280,720) is None
    assert version_target(root(),640,360) is None
    print("PASS five source-row locator guard cases",flush=True)
    def focus_fixture(pkg=PACKAGE, enabled="true", focused="true", child_pkg=PACKAGE):
        return ET.fromstring(f'<hierarchy><node package="{pkg}" enabled="{enabled}" focused="{focused}"><node package="{child_pkg}" text="Jellyfin modunu aç"/></node></hierarchy>')
    label="Jellyfin modunu aç"
    assert own_focused_control(focus_fixture(),label)
    assert not own_focused_control(focus_fixture(pkg="other.app"),label)
    assert not own_focused_control(focus_fixture(enabled="false"),label)
    assert not own_focused_control(focus_fixture(focused="false"),label)
    assert not own_focused_control(focus_fixture(child_pkg="other.app"),label)
    print("PASS five owned remote focus guard cases",flush=True)
    assert callable(key) and 'key' not in run.__code__.co_varnames
    print("PASS remote key callable is not shadowed in scenario",flush=True)

def run():
    decoder_evidence = None
    if os.environ.get("ERKVISION_REQUIRE_DECODER_EVIDENCE") == "1":
        stage_type = runpy.run_path(str(Path(__file__).with_name("jellyfin-decoder-evidence.py")))["StageEvidence"]
        decoder_evidence = stage_type(adb, PACKAGE, "tv")
    observer=h["api_observer"]()
    users=[u for u in observer("/Users") if u["Name"]=="contract"]
    assert len(users)==1 and not users[0]["Policy"]["IsAdministrator"]
    uid=users[0]["Id"]
    matches=[i for i in observer("/Items?recursive=true&includeItemTypes=Movie&searchTerm=Versions%20Movie")["Items"] if i["Name"]==TITLE]
    assert len(matches)==1
    item_id=matches[0]["Id"]
    item=observer("/Items/"+item_id+"?userId="+uid+"&fields=MediaSources")
    sources={}
    for source in item["MediaSources"]:
        video=[s for s in source["MediaStreams"] if s["Type"]=="Video"]
        assert len(video)==1
        dimensions=(video[0]["Width"],video[0]["Height"])
        assert dimensions not in sources and source["Id"]
        sources[dimensions]=source["Id"]
    assert set(sources)=={(640,360),(1280,720)} and len(set(sources.values()))==2
    def active():
        return [s for s in observer("/Sessions") if s.get("UserId")==uid and
                (s.get("NowPlayingItem") or {}).get("Id")==item_id]
    assert not active()
    # Disposable CI emulator, no user data or existing installation.
    adb("shell","pm","clear",PACKAGE)
    tvh["tv"]["launch_tv"]()
    open_jellyfin()
    select(("Continue","Devam et"))
    route=select(("Not now","Şimdi değil","Add server","Sunucu ekle"))
    if route in ("Not now","Şimdi değil"):
        select(("Add server","Sunucu ekle"))
    enter(("Server address","Sunucu adresi"),"http://10.0.2.2:8096")
    select(("Connect","Bağlan"))
    select(("Add user","Kullanıcı ekle"))
    enter(("Username","Kullanıcı adı"),"contract")
    select(("Login","Giriş yap"))
    tvh["open_search"]()
    enter(("Search movies, shows, episodes…","Filmleri, dizileri, bölümleri arayın…"),"Versions Movie")
    select((TITLE,))
    def foreground():
        return tvh["playing_media_session"]()
    for width,height in ((1280,720),(640,360)):
        assert not active(), "Previous session not stopped"
        select(("Play","Oynat","Resume","Devam et","Devam","Sürdür","Play the media","Medyayı oynat"),seconds=60)
        def both_rows():
            root=tree()
            first=version_target(root,1280,720)
            second=version_target(root,640,360)
            return (first,second) if first and second and first!=second else None
        until(both_rows,"both distinct app-owned exact source rows",60)
        if decoder_evidence: decoder_evidence.begin(width,height)
        select((f"Reported source: {width} × {height}",f"Bildirilen kaynak: {width} × {height}"),seconds=60)
        until(foreground,"actual TV app-owned playing media session",60)
        def playing():
            sessions=active()
            if not sessions:
                return None
            assert len(sessions)==1, "Ambiguous live session"
            session=sessions[0]
            state=session.get("PlayState") or {}
            source_id=state.get("MediaSourceId")
            if source_id:
                assert source_id==sources[(width,height)], "Live playback source differs from selected source"
            ticks=state.get("PositionTicks") or 0
            return (session["Id"],ticks,state.get("PlayMethod")) if source_id and ticks>0 and not state.get("IsPaused",True) else None
        first=until(playing,"exact selected source is actively reported",90)
        def advanced():
            current=playing()
            return current if current and current[0]==first[0] and current[1]>=first[1]+30_000_000 else None
        last=until(advanced,"same exact source advances three seconds",90)
        assert foreground()
        if decoder_evidence:
            decoder_evidence.finish(width,height,last[2],until)
            assert foreground()
            current = playing()
            assert current is not None and current[0] == first[0]
        print(f"PASS actual TV selected {width}x{height} source; same live session advanced >=3s; play method={last[2] if last[2] in ('DirectPlay','DirectStream','Transcode') else 'unknown'}",flush=True)
        def movie():
            root=tree()
            return bool(tvh["own_label"](root,(TITLE,)) and
                        tvh["own_label"](root,("Play","Oynat","Resume","Devam et","Devam","Sürdür")))
        for _ in range(2):
            if movie() and not foreground():
                break
            key(4)
        until(lambda: movie() and not foreground(),"normal TV return to film",60)
        until(lambda: not active(),"normal server playback stop",60)
    if decoder_evidence: decoder_evidence.assert_complete()
    print("PASS actual TV version UI and both exact Jellyfin source sessions",flush=True)

if __name__=="__main__":
    selftest()
    run()
