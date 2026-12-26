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
WORK=Path(os.environ["RUNNER_TEMP"])/"truehd-source-material"
OUT=Path.cwd()/"evidence"
SOURCES=[
    ("publisher","https://github.com/jellyfin/jellyfin-androidx-media.git","af9ee4e26b2045e3ea6f2ebf4a18ac8ebfeae396","source"),
    ("media","https://github.com/androidx/media.git","7cc1056f840ce226598d3b990d4a6f7cd17e2831","source/media"),
    ("ffmpeg","https://github.com/FFmpeg/FFmpeg.git","37c90f55d8b6c3948c79449b04755527b4ae1351","source/ffmpeg"),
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
    expected_links={"media":SOURCES[1][2],"ffmpeg":SOURCES[2][2]} if name=="publisher" else {}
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
git(WORK/"media","restore","--",jni)
require(blob((WORK/"media"/jni).read_bytes())=="43ecf04edce92d162a74318fa1ce31ff0c5df67b","restore failed")
recipe=ROOT/"ci/audit-truehd-native-abis.sh"
require(blob(recipe.read_bytes())=="0060b4f30e4d35df1f8a118f51ad8330a0f3c551","build recipe changed")
metadata=dict(schema=1,scope="source material only; not complete corresponding source of final app or relink admission",
    runtime_run=51867207166,runtime_archive_sha256="11520320d8f2c177a57dcd3c830d2ac1111609b268a66f5f9af9e6a363354ee5",
    sources=records,patch_sha256=sha(patch.read_bytes()),patched_jni_blob=patched,recipe_blob=blob(recipe.read_bytes()),
    license_blobs=[dict(repository=k[0],path=k[1],blob=v) for k,v in licenses.items()],
    native_hashes={"armeabi-v7a":"f78e69caf634cc379989f50961823ea8f27d5bc99dc06b99b97913c473673df2","arm64-v8a":"21d4e84597e770c66a8d7c2e1deadde7b16177ec2b697cb0e2cd0d468ad1af00","x86":"1c0c7b7b17b59ec28c57a0e1b90d9938efe8644e88dea7dda5c913a9de780bd1","x86_64":"e12ec42be009e78b816bf41393fb6181df1180f86ff3f6ba0f09a226aa2dcda8"})
extra={
    "materials/truehd-candidate.patch":patch.read_bytes(),
    "materials/audit-truehd-native-abis.sh":recipe.read_bytes(),
    "materials/truehd-configure-scope.json":(ROOT/"docs/project/evidence/truehd-configure-scope.json").read_bytes(),
    "materials/source-material.json":(json.dumps(metadata,indent=2,sort_keys=True)+"\n").encode(),
    "README.txt":b"Isolated native source material, not a release. Original upstream trees are preserved with their licenses. The exact runtime patch is separate. The included CI recipe documents NDK 26.1.10909125, CMake 3.22.1, API 23, decoder set and audited link flags; it fetches exact upstream sources and stock AAR. No final APK, candidate ELF/AAR, or relinkable object set is included. Offline rebuild, final corresponding source and legal/security acceptance remain open.\n",
}
expected={}
archive=OUT/"truehd-native-source-material.tar.gz"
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
with archive.open("rb") as stream:
    archive_hash=hashlib.file_digest(stream,"sha256").hexdigest()
metadata.update(archive_sha256=archive_hash,archive_bytes=archive.stat().st_size,verified_archive_members=len(seen))
(OUT/"source-material.json").write_text(json.dumps(metadata,indent=2,sort_keys=True)+"\n")
print("PASS exact source material archive",len(seen),"members",archive_hash,flush=True)
