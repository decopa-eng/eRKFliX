#!/usr/bin/env python3
"""Stage source trees and exact patch for native admission, not a release."""
import gzip
import hashlib
import io
import json
import os
from pathlib import Path, PurePosixPath
import subprocess
import tarfile

ROOT=Path(__file__).resolve().parents[1]
WORK=Path(os.environ["RUNNER_TEMP"])/"truehd-ffmpeg617-hardened-source-material"
OUT=Path.cwd()/"evidence"
SOURCES=[
    ("publisher","https://github.com/jellyfin/jellyfin-androidx-media.git","af9ee4e26b2045e3ea6f2ebf4a18ac8ebfeae396","source"),
    ("media","https://github.com/androidx/media.git","7cc1056f840ce226598d3b990d4a6f7cd17e2831","source/media"),
    ("ffmpeg","https://github.com/FFmpeg/FFmpeg.git","64f08760e20e4b48b5278f1cc1f8829f3c198f5c","source/ffmpeg"),
]
def git(repo,*args):
    return subprocess.check_output(["git","-C",str(repo),*args])
def require(condition,message):
    if not condition:
        raise RuntimeError(message)
def sha(b):
    return hashlib.sha256(b).hexdigest()
def blob(b):
    return hashlib.sha1(b"blob "+str(len(b)).encode()+b"\0"+b).hexdigest()
def safe(name):
    p=PurePosixPath(name)
    require(not p.is_absolute() and ".." not in p.parts and "." not in p.parts and name!="",name)
    return p

require(os.environ.get("CI")=="true" and os.environ.get("RUNNER_OS")=="Linux","CI only")
WORK.mkdir()
OUT.mkdir(exist_ok=True)
objects=WORK/'raw-objects'
objects.mkdir()
records=[]
entries=[]
for name,url,commit,prefix in SOURCES:
    repo=WORK/name
    repo.mkdir()
    git(repo,"init","-q")
    git(repo,"config","core.autocrlf","false")
    git(repo,"fetch","--depth=1","--no-tags",url,commit)
    git(repo,"checkout","--detach","FETCH_HEAD")
    require(git(repo,"rev-parse","HEAD").decode().strip()==commit,"commit mismatch")
    tree=git(repo,"rev-parse","HEAD^{tree}").decode().strip()
    links={}
    count=0
    transformed=[]
    # A checked-out file may have an intentional Git eol/filter transformation.
    # Read canonical blob bytes via a single batch process, never archive worktree bytes.
    batch=subprocess.Popen(["git","-C",str(repo),"cat-file","--batch"],
        stdin=subprocess.PIPE,stdout=subprocess.PIPE)
    for row in git(repo,"ls-tree","-r","-z","HEAD").split(b"\0"):
        if not row: continue
        meta,raw=row.split(b"\t",1)
        mode,kind,oid=meta.decode().split()
        rel=raw.decode("utf-8")
        safe(rel)
        if kind=="commit":
            links[rel]=oid
            continue
        require(kind=="blob" and mode in ("100644","100755","120000"),"unexpected tree entry")
        path=repo/rel
        batch.stdin.write(oid.encode()+b"\n")
        batch.stdin.flush()
        header=batch.stdout.readline().decode().strip().split()
        require(len(header)==3 and header[:2]==[oid,"blob"],"unexpected batch header")
        length=int(header[2])
        data=batch.stdout.read(length)
        require(len(data)==length and batch.stdout.read(1)==b"\n" and blob(data)==oid,"raw blob integrity failure")
        checked=os.readlink(path).encode() if mode=="120000" else path.read_bytes()
        if checked!=data:
            attrs=git(repo,"check-attr","eol","filter","working-tree-encoding","--",rel).decode()
            require(name=="ffmpeg" and rel=="tests/ref/fate/sub-scc" and
                "eol: crlf" in attrs and checked.replace(b"\r\n",b"\n")==data,
                "unexpected checkout transformation: "+name+"/"+rel)
            transformed.append(dict(path=rel,attributes=attrs.strip(),raw_sha256=sha(data),checkout_sha256=sha(checked)))
        saved=objects/oid
        if not saved.exists():
            saved.write_bytes(data)
        else:
            require(saved.read_bytes()==data,"object cache mismatch")
        entries.append((prefix+"/"+rel,mode,saved,sha(data),len(data),oid))
        count+=1
    batch.stdin.close()
    require(batch.stdout.read()==b'' and batch.wait()==0,'git batch failed')
    # Preserve the publisher's actual original gitlink; do not misrepresent
    # the independent 6.1.7 override as publisher's own submodule revision.
    expected_links={"media":SOURCES[1][2],"ffmpeg":"37c90f55d8b6c3948c79449b04755527b4ae1351"} if name=="publisher" else {}
    require(links==expected_links,"unexpected submodule identity")
    records.append(dict(name=name,url=url,commit=commit,tree=tree,tracked_blobs=count,gitlinks=links,checkout_transformations=transformed))
    print("PASS",name,count,"tracked blobs checked",flush=True)

licenses={
    ("publisher","LICENSE"):"f288702d2fa16d3cdf0035b15a9fcbc552cd88e7",
    ("media","LICENSE"):"d645695673349e3947e8e5ae42332d0ac3164cd7",
    ("ffmpeg","LICENSE.md"):"613070e1b631a919a74c862f2a75a0f249a631ff",
    ("ffmpeg","COPYING.LGPLv2.1"):"40924c2a6da76a2b0c639f6fe7ef0b2d095a6adb",
    ("ffmpeg","COPYING.LGPLv3"):"65c5ca88a67c30becee01c5a8816d964b03862f9",
}
for (name,path),oid in licenses.items():
    require(blob((WORK/name/path).read_bytes())==oid,"license blob changed")
require((WORK/"ffmpeg"/"RELEASE").read_text().strip()=="6.1.7","release mismatch")
for path,oid in {"libavcodec/mlpdec.c":"cc425f96018f92b51ee460dadf8b391a4e31dead","libavcodec/version.h":"1cf965139144df9fb5b0d4a7083f9c661a1ce544","libavcodec/version_major.h":"b9164fe5c628d60449f42c13fd2eaf7abb13b503"}.items():
    require(blob((WORK/"ffmpeg"/path).read_bytes())==oid,"version source identity mismatch")
patch=ROOT/"ci/truehd-candidate.patch"
require(sha(patch.read_bytes())=="e2db546ff9d6e038632e6669a74ead55dd1f6fb0afaf7368a57a6cbf5757f7c2","runtime patch mismatch")
jni="libraries/decoder_ffmpeg/src/main/jni/ffmpeg_jni.cc"
require(blob((WORK/"media"/jni).read_bytes())=="43ecf04edce92d162a74318fa1ce31ff0c5df67b","JNI preimage mismatch")
# Check on a separate worktree state; restore original before archival.
git(WORK/"media","apply","--check",str(patch))
git(WORK/"media","apply",str(patch))
patched=blob((WORK/"media"/jni).read_bytes())
require(patched.startswith("a832d5e"),"patch result differs from actual runtime diff")
require(git(WORK/"media","diff","--name-only").decode().strip()==jni,"unexpected patch scope")
require(git(WORK/"media","diff")==patch.read_bytes(),"patch representation differs")
hardener=ROOT/"ci/harden-truehd-ffmpeg617-jni.py"
require(blob(hardener.read_bytes())=="702a7f8389c7c8a260804b20c61e0b3dc01d2ed2","hardener identity")
subprocess.run(["python3",str(hardener),str(WORK/"media"/jni)],check=True)
git(WORK/"media","diff","--check")
require(git(WORK/"media","diff","--name-only").decode().strip()==jni,"unexpected hardened patch scope")
combined=git(WORK/"media","diff")
require(sha(combined)=="1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1","combined patch mismatch")
require(sha((WORK/"media"/jni).read_bytes())=="a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8","hardened source mismatch")
# Verify the archived combined patch independently applies to the original source.
git(WORK/"media","restore","--",jni)
combined_path=WORK/"combined.patch"
combined_path.write_bytes(combined)
git(WORK/"media","apply","--check",str(combined_path))
git(WORK/"media","apply",str(combined_path))
require(sha((WORK/"media"/jni).read_bytes())=="a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8","combined application mismatch")
git(WORK/"media","restore","--",jni)
require(blob((WORK/"media"/jni).read_bytes())=="43ecf04edce92d162a74318fa1ce31ff0c5df67b","restore failed")
recipe=ROOT/"ci/audit-truehd-ffmpeg617-hardened-abis.sh"
require(blob(recipe.read_bytes())=="be3b24ec530d4350fb83149de2a615b831c5dbb0","build recipe changed")
metadata=dict(schema=1,scope="source material only; not complete corresponding source of final app or relink admission",
    runtime_run=51883442304,runtime_artifact_id=17886529094,runtime_archive_sha256="5dfc8d22d405a6a6cec55fd15c05c2dc220c57bf2fc178536b5c1fc2d4841bd2",
    runtime_scope="API35 isolated x86_64 binary 8e8961b4; not exact audited x86_64 or hardened 16KiB acceptance",
    static_audit=dict(run=51889271802,artifact=17888878456,sha256="dfc9aee852ee49047d218f7c38cdd7b15779b82327c6e68d1094d93d23903239"),
    host_sanitizer=dict(run=51884142730,artifact=17886248627,sha256="3e03e41bb23bc4d858005970dd576801b470ac72e22892bb6bda8474ee58abfe"),
    hardening_script_blob=blob(hardener.read_bytes()),combined_patch_sha256=sha(combined),
    hardened_jni_sha256="a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8",security_admission="OPEN",
    ffmpeg_override=dict(original_gitlink="37c90f55d8b6c3948c79449b04755527b4ae1351",candidate="64f08760e20e4b48b5278f1cc1f8829f3c198f5c",release="6.1.7",tag_object="a22afa9f7b39ab374d7cee3e5526cb5cd2149847"),
    sources=records,patch_sha256=sha(patch.read_bytes()),patched_jni_blob=patched,recipe_blob=blob(recipe.read_bytes()),
    license_blobs=[dict(repository=k[0],path=k[1],blob=v) for k,v in licenses.items()],
    native_hashes={"armeabi-v7a":"68846c4cbbb1c33b73a54a96e675b35fbc61c15d573750e06b59549c7ea7a4ab","arm64-v8a":"d7d3bb1f13c302e65641f1452268ce4bf2d767d25f35cbf9accc4bab2607905c","x86":"854d6aa3ad000fe23e087743611f2f76d5daaf340f4b02034bbcd91d75d7518c","x86_64":"835730b79354fd4b8298dd56aaceb5ae108fca237084810b5c10d8af96dad771"})
extra={
    "materials/truehd-candidate.patch":patch.read_bytes(),
    "materials/truehd-jni-boundary.patch":combined,
    "materials/harden-truehd-ffmpeg617-jni.py":hardener.read_bytes(),
    "materials/audit-truehd-ffmpeg617-hardened-abis.sh":recipe.read_bytes(),
    "materials/build-intent.json":(json.dumps(dict(scope="recipe intent, not actual generated configure scope or security review",ndk="26.1.10909125",cmake="3.22.1",api=23,decoders="flac alac pcm_mulaw pcm_alaw mp3 aac ac3 eac3 dca mlp truehd".split(),stock_aar_sha256="dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181"),indent=2,sort_keys=True)+"\n").encode(),
    "materials/source-material.json":(json.dumps(metadata,indent=2,sort_keys=True)+"\n").encode(),
    "README.txt":b"Isolated native source material, not a release. Publisher and Media3 original trees and the independent FFmpeg 6.1.7 override are preserved with their licenses. The original publisher FFmpeg gitlink is recorded in metadata, not represented as the selected newer source. The original TrueHD patch and the full combined hardened patch are separate. Apply the combined patch alone to original Media3, or apply the original patch followed by the hardening script; do not apply both patches consecutively. Exact source and static-audit hashes are recorded. The API35 hardened runtime used distinct x86_64 bytes; exact hardened 16KiB acceptance is separate. The included CI recipe documents NDK 26.1.10909125, CMake 3.22.1, API 23, decoder set and audited link flags; it fetches exact upstream sources and stock AAR. No final APK, candidate ELF/AAR, or relinkable object set is included. Offline rebuild, final corresponding source and legal/security acceptance remain open.\n",
}
expected={}
archive=OUT/"truehd-ffmpeg617-hardened-source-material.tar.gz"
with archive.open("wb") as raw, gzip.GzipFile(filename="",fileobj=raw,mode="wb",mtime=0) as gz, tarfile.open(fileobj=gz,mode="w|",format=tarfile.PAX_FORMAT) as tar:
    for name,mode,path,digest,size,oid in sorted(entries):
        require(name not in expected,"duplicate source path")
        data=path.read_bytes()
        require(sha(data)==digest and blob(data)==oid,"source changed before archive")
        info=tarfile.TarInfo(name)
        info.mode=0o755 if mode=="100755" else 0o644
        if mode=="120000":
            link=data.decode()
            require(not PurePosixPath(link).is_absolute(),"absolute source symlink")
            require(os.path.normpath(str(PurePosixPath(name).parent/link)).startswith("source/"),"escaping source symlink")
            info.type=tarfile.SYMTYPE
            info.linkname=link
            tar.addfile(info)
        else:
            info.size=size
            tar.addfile(info,io.BytesIO(data))
        expected[name]=(digest,mode)
    for name,data in sorted(extra.items()):
        require(name not in expected,"duplicate material")
        info=tarfile.TarInfo(name)
        info.size=len(data)
        info.mode=0o644
        tar.addfile(info,io.BytesIO(data))
        expected[name]=(sha(data),"100644")
seen=set()
with tarfile.open(archive,mode="r|gz") as tar:
    for member in tar:
        require(member.name in expected and member.name not in seen,"unexpected archive path")
        digest,mode=expected[member.name]
        if mode=="120000":
            require(member.issym(),"wrong link type")
            data=member.linkname.encode()
        else:
            require(member.isfile() and member.mode==(0o755 if mode=="100755" else 0o644),"wrong file mode")
            data=tar.extractfile(member).read()
        require(sha(data)==digest,"archive bytes differ")
        seen.add(member.name)
require(seen==set(expected),"missing archive members")
require(len(seen)==14688 and sum(r["tracked_blobs"] for r in records)==14681,"source/material count changed")
with archive.open("rb") as stream:
    archive_hash=hashlib.file_digest(stream,"sha256").hexdigest()
metadata.update(archive_sha256=archive_hash,archive_bytes=archive.stat().st_size,verified_archive_members=len(seen))
(OUT/"source-material.json").write_text(json.dumps(metadata,indent=2,sort_keys=True)+"\n")
print("PASS exact source material archive",len(seen),"members",archive_hash,flush=True)
