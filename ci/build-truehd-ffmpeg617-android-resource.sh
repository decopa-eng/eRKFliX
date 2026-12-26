#!/usr/bin/env bash
# Disposable paired test APKs, exact audited native files, no product dependency change.
set -euo pipefail
test "$CI" = true
test "$RUNNER_OS" = Linux
test "$RUNNER_ARCH" = X64
root="$PWD"
export JAVA_HOME="$JAVA_HOME_21_X64"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
test "$(git -C project rev-parse HEAD)" = b71b00799f672b4e72a285d4a47a9164fc9d81d2
mkdir -p evidence "$RUNNER_TEMP/paired-apks"
test -z "$(git -C project status --porcelain)"
for variant in baseline hardened; do
  if [[ "$variant" = baseline ]]; then
    rev=3d46ea9ed608e7dc76c1e7c5c51ee9da0092ce67
    recipe=audit-truehd-ffmpeg617-abis.sh
    work="$RUNNER_TEMP/truehd-ffmpeg617-abi-audit"
  else
    rev=7d0201da37d8f12d24ce1a439ed0011a39974090
    recipe=audit-truehd-ffmpeg617-hardened-abis.sh
    work="$RUNNER_TEMP/truehd-ffmpeg617-hardened-abi-audit"
  fi
  git -C harness fetch --depth=1 --no-tags https://github.com/decopa-eng/eRKVision.git "$rev"
  git -C harness checkout --detach FETCH_HEAD
  test "$(git -C harness rev-parse HEAD)" = "$rev"
  bash "harness/ci/$recipe"
  mkdir -p "evidence/$variant-audit"
  find evidence -maxdepth 1 -type f -exec mv -t "evidence/$variant-audit" {} +
  cp "$work/candidate/x86_64.so" "$RUNNER_TEMP/paired-apks/$variant.so"
  cp "$work/stock.aar" "$RUNNER_TEMP/paired-apks/$variant-stock.aar"
done
python3 - "$RUNNER_TEMP/paired-apks" <<'PY'
import hashlib,sys,zipfile
from pathlib import Path
p=Path(sys.argv[1])
expected={"baseline":"34159e62e4a7aeb2203a24017b872343e6ae8f2a90ba0ca102c62b4685335863","hardened":"835730b79354fd4b8298dd56aaceb5ae108fca237084810b5c10d8af96dad771"}
sha=lambda b:hashlib.sha256(b).hexdigest()
for v,h in expected.items():
    lib=(p/f"{v}.so").read_bytes()
    stock=p/f"{v}-stock.aar"
    assert sha(lib)==h and sha(stock.read_bytes())=="dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181"
    name="jni/x86_64/libffmpegJNI.so"
    with zipfile.ZipFile(stock) as a,zipfile.ZipFile(p/f"{v}.aar","w") as b:
        assert len(a.namelist())==len(set(a.namelist())) and name in a.namelist()
        for entry in a.infolist():
            b.writestr(entry,lib if entry.filename==name else a.read(entry))
    with zipfile.ZipFile(stock) as a,zipfile.ZipFile(p/f"{v}.aar") as b:
        assert a.namelist()==b.namelist()
        assert [n for n in a.namelist() if a.read(n)!=b.read(n)]==[name]
        assert sha(b.read(name))==h
print("PASS both exact native AARs with unchanged Java classes")
PY
test_path=upstream/ephyra/player/local/src/androidTest/java/dev/jdtech/jellyfin/player/local/engine/FfmpegJniResourceInstrumentedTest.kt
test ! -e "project/$test_path"
cp experiment/ci/fixtures/FfmpegJniResourceInstrumentedTest.kt "project/$test_path"
python3 - "$RUNNER_TEMP/paired-apks/active.aar" <<'PY'
from pathlib import Path
import sys
p=Path("project/upstream/ephyra/player/local/build.gradle.kts")
s=p.read_text()
anchor="    androidTestImplementation(libs.media3.ffmpeg.decoder)"
assert s.count(anchor)==1
s=s.replace(anchor,'    androidTestImplementation(files("'+sys.argv[1]+'"))')
p.write_text(s+'\nandroid { packaging { jniLibs { keepDebugSymbols += "**/libffmpegJNI.so" } } }\n')
PY
git -C project diff --check
test "$(git -C project diff --name-only)" = upstream/ephyra/player/local/build.gradle.kts
test "$(git -C project ls-files --others --exclude-standard)" = "$test_path"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install 'ndk;28.2.13676358' 'cmake;3.22.1'
for variant in baseline hardened; do
  cp "$RUNNER_TEMP/paired-apks/$variant.aar" "$RUNNER_TEMP/paired-apks/active.aar"
  (
    cd project/upstream/ephyra
    ./gradlew --no-daemon --console=plain :player:local:assembleDebugAndroidTest
    mapfile -d '' apks < <(find player/local/build/outputs/apk/androidTest/debug -type f -name '*.apk' -print0)
    test "${#apks[@]}" -eq 1
    cp "${apks[0]}" "$RUNNER_TEMP/paired-apks/$variant.apk"
  )
done
python3 - "$RUNNER_TEMP/paired-apks" <<'PY'
import hashlib,json,sys,zipfile
from pathlib import Path
p=Path(sys.argv[1])
sha=lambda b:hashlib.sha256(b).hexdigest()
expected={"baseline":"34159e62e4a7aeb2203a24017b872343e6ae8f2a90ba0ca102c62b4685335863","hardened":"835730b79354fd4b8298dd56aaceb5ae108fca237084810b5c10d8af96dad771"}
rows={}
for v,h in expected.items():
    apk=p/f"{v}.apk"
    with zipfile.ZipFile(apk) as z:
        name="lib/x86_64/libffmpegJNI.so"
        assert z.namelist().count(name)==1 and sha(z.read(name))==h
        dex={n:sha(z.read(n)) for n in z.namelist() if n.startswith("classes") and n.endswith(".dex")}
        assert dex
        native={n:sha(z.read(n)) for n in z.namelist() if n.startswith("lib/") and n.endswith(".so") and n!=name}
        rows[v]=dict(apk_sha256=sha(apk.read_bytes()),native_sha256=h,dex=dex,other_native=native)
assert rows["baseline"]["dex"]==rows["hardened"]["dex"]
assert rows["baseline"]["other_native"]==rows["hardened"]["other_native"]
Path("evidence/paired-apk-binding.json").write_text(json.dumps(rows,indent=2)+"\n")
print("PASS exact native APK binding, identical DEX and other native libraries")
PY
