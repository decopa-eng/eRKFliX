"""Read-only eRKVISION physical device eligibility check. Not hardware acceptance."""
import argparse
import hashlib
import json
import re
import subprocess
import unittest
import zipfile
from pathlib import Path

PACKAGE = "com.decopa.erkvision.debug"
# These are distinct, independently qualified, mutually incompatible debug identities.
PREVIEWS = {
    "prior": {
        "source": "dcc5af3d2b069e1cd3938d39f0c17163d676b927",
        "artifact": 17845479710,
        "sha256": "1479cc08847819e0a5d4db8e1e1a887e24d22f15c386cc28977430f6b2b67186",
        "size": 574554239,
        "qualification": "51777471601",
        "signer": "b059eab4a29fc26576b53137570b69979ea1819bf6a08312184c1c1bb2bc62ac",
    },
    "successor": {
        "source": "49d3c38e30b25dd83a9a74590f0f065f6a48bdb9",
        "artifact": 17849719604,
        "sha256": "d8810c74cbe189636bef0bbb813000de00f6085d3d2d4ed59dfc6e8aa4676a2f",
        "size": 574565234,
        "qualification": "51786824087",
        "signer": "afdc828cceca361e6b243197bb76f9e8f91630551561b8931182a18c23b666e8",
    },
    "storage": {
        "source": "4a0098b54f1ab171533813489abbf57f4eb6e66b",
        "artifact": 17854456998,
        "sha256": "a77fee3abe6b1d459dd4f02106165091196128adc68ba1336437a3e9239007f0",
        "size": 574590255,
        "qualification": "51798002458",
        "signer": "69f77e3e683f494b0995838de9b7e34b334d34c819a33e78f495a27ca1dc1e10",
    },
    "video": {
        "source": "9227e097c3a9cbeef35051b1d95a60c2e4940844",
        "artifact": 17860631023,
        "sha256": "e45aff65e5fa1840667d29500d6d9c37aa1acbac6f59716cc54cb6d1b562f1eb",
        "size": 574665724,
        "qualification": "51813630906",
        "signer": "9dcd426ea89da7ebd0c88d0f99253e324edd24c0bb32751f4e15304cba235dc9",
    },
    "resolution": {
        "source": "53c9dfe61e7aa77536c3ddf0a36580db03c1a24c",
        "artifact": 17864179570,
        "sha256": "19468d52a298c2cd061f9729c43208ca3df9c7f48db5ff14a37adbabcad49d04",
        "size": 574772875,
        "qualification": "51825432667",
        "signer": "2587773759441e36641d2e2df5854d2a8de4143521083e5b0cf414cee2bff520",
    },
}
ABIS = ("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
# Exact buildSrc baseline; native translation JNI currently built for these ABIs.
MIN_SDK = {"phone": 29, "tv": 28}
MODEL_ABIS = {"arm64-v8a", "x86_64"}

def parse_manifest(text):
    expected = {f"./{role}/{role}-libre-{abi}-debug.apk": (role, abi)
                for role in MIN_SDK for abi in ABIS}
    result = {}
    for line in text.splitlines():
        row = re.fullmatch(r"([a-f0-9]{64})  (\./[^\r\n]+)", line)
        if not row or row[2] not in expected or expected[row[2]] in result:
            raise ValueError("Unexpected or duplicate preview manifest entry")
        result[expected[row[2]]] = row[1]
    if set(result) != set(expected.values()) or len(set(result.values())) != 8:
        raise ValueError("Incomplete or ambiguous preview manifest")
    return result

def verified_manifest(path, preview):
    if preview not in PREVIEWS:
        raise ValueError("Unknown preview identity")
    spec = PREVIEWS[preview]
    # GitHub's exact artifact digest pins the entire archive; no extraction,
    # network request, or trust in a user-edited loose manifest.
    if path.stat().st_size != spec["size"]:
        raise ValueError("Wrong preview ZIP length")
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024*1024), b""):
            digest.update(block)
        if digest.hexdigest() != spec["sha256"]:
            raise ValueError("Wrong preview ZIP digest")
        stream.seek(0)
        with zipfile.ZipFile(stream) as archive:
            metadata = [
                ("SOURCE-QUALIFICATION.txt", spec["source"]+"\n"+spec["qualification"]+"\n"),
                ("BASELINE-SOURCE.txt", "0310c221d1ad8a3cfaa42f490851ab9ffc4f59a9\n"),
                ("ADMISSION.txt", "TMDB activation closed; debug preview only, not release or physical device acceptance.\n"),
            ]
            if preview == "successor":
                metadata.extend([
                    ("PREVIOUS-PREVIEW-SOURCE.txt", PREVIEWS["prior"]["source"]+"\n"),
                    ("SUCCESSOR-QUALIFICATION.txt", "51784757530 voice\n51784981321 ranker\n51785917404 adapter\n51786824087 Home\n"),
                ])
            if preview == "storage":
                metadata.extend([
                    ("PREVIOUS-PREVIEW-SOURCE.txt", PREVIEWS["successor"]["source"]+"\n"),
                    ("SUCCESSOR-QUALIFICATION.txt", "51795361621 legacy-store\n51796192131 paired-store\n51797344206 Android-storage\n51798002458 Android-vault\n"),
                ])
            if preview == "video":
                metadata.extend([
                    ("PREVIOUS-PREVIEW-SOURCE.txt", PREVIEWS["storage"]["source"]+"\n"),
                    ("SUCCESSOR-QUALIFICATION.txt", "51804864365 cadence\n51807247733 display-lifecycle\n51811229603 render-state\n51812655933 telemetry-JVM\n51813630906 telemetry-Android\n"),
                ])
            if preview == "resolution":
                metadata.extend([
                    ("PREVIOUS-PREVIEW-SOURCE.txt", PREVIEWS["video"]["source"]+"\n"),
                    ("SUCCESSOR-QUALIFICATION.txt", "51816406711 geometry\n51818900553 source-diagnostics\n51820241342 local-selection\n51821169262 local-selection-Android\n51822314904 display-resolution\n51823453277 source-dimensions\n51824402773 explicit-version\n51825432667 live-Jellyfin\n"),
                ])
            for name, expected in metadata:
                if archive.namelist().count(name) != 1 or archive.getinfo(name).file_size > 4096:
                    raise ValueError("Invalid preview metadata")
                if archive.read(name).decode("utf-8") != expected:
                    raise ValueError("Incorrect preview metadata")
            if archive.namelist().count("SHA256SUMS.txt") != 1 or archive.getinfo("SHA256SUMS.txt").file_size > 4096:
                raise ValueError("Invalid preview manifest")
            manifest = parse_manifest(archive.read("SHA256SUMS.txt").decode("utf-8"))
            # Validate every manifest entry against actual APK bytes, not just
            # the outer ZIP digest. Stream entries without extracting to disk.
            for (role, abi), expected in manifest.items():
                name = f"{role}/{role}-libre-{abi}-debug.apk"
                if archive.namelist().count(name) != 1:
                    raise ValueError("Missing or duplicate preview APK")
                info = archive.getinfo(name)
                if not 0 < info.file_size <= 256 * 1024 * 1024:
                    raise ValueError("Unexpected preview APK size")
                actual = hashlib.sha256()
                with archive.open(info) as apk:
                    for block in iter(lambda: apk.read(1024*1024), b""):
                        actual.update(block)
                if actual.hexdigest() != expected:
                    raise ValueError("Preview APK digest mismatch")
            return manifest

def installed_identity(role, shell, manifest, abis, installed, user):
    result = {"status": "NOT_CHECKED", "matched_abi": None}
    if not installed:
        result["status"] = "NOT_INSTALLED"
        return result
    if manifest is None:
        return result
    try:
        paths = shell("pm", "path", "--user", user, PACKAGE).splitlines()
        # This exact preview uses one complete ABI APK, not a set of splits.
        if len(paths) != 1 or not re.fullmatch(r"package:/data/app/[A-Za-z0-9_./+=~-]+/base\.apk", paths[0]):
            result["status"] = "UNSUPPORTED_PACKAGE_LAYOUT"
            return result
        path = paths[0][len("package:"):]
        if ".." in path.split("/"):
            result["status"] = "UNSUPPORTED_PACKAGE_LAYOUT"
            return result
        row = shell("sha256sum", path).split()
        if len(row) != 2 or row[1] != path or not re.fullmatch(r"[a-f0-9]{64}", row[0]):
            result["status"] = "HASH_UNAVAILABLE"
            return result
        matches = [abi for abi in abis if manifest.get((role,abi)) == row[0]]
        if len(matches) == 1:
            result.update(status="EXACT_PREVIEW_MATCH", matched_abi=matches[0])
        else:
            result["status"] = "MISMATCH"
    except (OSError, subprocess.SubprocessError, ValueError):
        result["status"] = "HASH_UNAVAILABLE"
    return result

def platform_capability(shell, user):
    def query(*args):
        try:
            return shell(*args).strip()
        except (OSError, subprocess.SubprocessError, ValueError):
            return ""
    page = query("getconf", "PAGE_SIZE")
    page_size = int(page) if page in ("4096", "16384", "65536") else None
    # Constant shell argument; quotes keep the MIME wildcard literal.
    resolver = query("cmd", "package", "resolve-activity", "--brief", "--user", user, "-a",
                     "android.intent.action.OPEN_DOCUMENT", "-t", "'*/*'")
    components = [line.strip() for line in resolver.splitlines()
                  if re.fullmatch(r"[\w.]+/[\w.$]+", line.strip())]
    status = "UNKNOWN_OR_UNRECOGNIZED"
    if len(components) == 1:
        package = components[0].split("/")[0]
        if package in {"com.android.documentsui", "com.google.android.documentsui"}:
            status = "SYSTEM_PICKER_CANDIDATE"
        elif components[0] in {
            "com.android.tv.frameworkpackagestubs/.Stubs$DocumentsStub",
            "com.android.tv.frameworkpackagestubs/com.android.tv.frameworkpackagestubs.Stubs$DocumentsStub",
        }:
            status = "KNOWN_TV_STUB"
    elif "No activity found" in resolver:
        status = "NO_RESOLVER"
    return {"page_size": page_size, "document_picker": status}

def current_user(shell):
    user = shell("am", "get-current-user").strip()
    if not re.fullmatch(r"(?:0|[1-9][0-9]{0,9})", user) or int(user) > 2147483647:
        raise ValueError("Foreground Android user unavailable")
    return user

def collect(role, shell, manifest=None, preview=None):
    if (manifest is None) != (preview is None) or (preview is not None and preview not in PREVIEWS):
        raise ValueError("Explicit verified preview identity required")
    spec = PREVIEWS.get(preview, {})
    user = current_user(shell)
    def prop(key):
        return shell("getprop", key).strip()
    sdk_text = prop("ro.build.version.sdk")
    if not re.fullmatch(r"[0-9]{1,3}", sdk_text):
        raise ValueError("Android SDK unavailable")
    sdk = int(sdk_text)
    abis = [x.strip() for x in prop("ro.product.cpu.abilist").split(",") if x.strip()]
    if not abis:
        raise ValueError("Android ABI list unavailable")
    features = set(shell("pm", "list", "features").splitlines())
    packages = set(shell("pm", "list", "packages", "--user", user, PACKAGE).splitlines())
    installed = "package:" + PACKAGE in packages
    version = None
    if installed:
        # Retain only version fields, not dumpsys permissions, paths or identifiers.
        text = shell("dumpsys", "package", PACKAGE)
        version = {}
        for key in ("versionName", "versionCode"):
            m = re.search(r"(?m)^\s*" + key + r"=([^\s]+)", text)
            if m:
                version[key] = m.group(1)
    tv = "feature:android.software.leanback" in features or "feature:android.software.leanback_only" in features
    conditions = {
        "minimum_sdk": sdk >= MIN_SDK[role],
        "native_translation_abi_candidate": bool(set(abis) & MODEL_ABIS),
        "role_feature": role != "tv" or tv,
        "debug_package_present": installed,
        "android_17_permission_gate_applicable": sdk >= 37,
    }
    identity = installed_identity(role, shell, manifest, abis, installed, user)
    capability = platform_capability(shell, user)
    manufacturer = prop("ro.product.manufacturer")
    model = prop("ro.product.model")
    android_release = prop("ro.build.version.release")
    stable_user = current_user(shell) == user
    conditions["foreground_user_stable"] = stable_user
    if not stable_user:
        identity = {"status": "FOREGROUND_USER_CHANGED", "matched_abi": None}
        version = None
        capability["document_picker"] = "UNKNOWN_OR_UNRECOGNIZED"
    conditions["installed_model_abi_candidate"] = identity["matched_abi"] in MODEL_ABIS
    return {
        "schema": 4, "source_candidate": spec.get("source"), "preview_artifact": spec.get("artifact"), "role": role,
        "selected_preview": preview, "expected_debug_signer": spec.get("signer"),
        "installed_preview_identity": identity, "platform_capability": capability,
        "manufacturer": manufacturer,
        "model": model, "android_release": android_release,
        "sdk": sdk, "abis": abis, "leanback": tv,
        "debug_package_version": version, "checks": conditions,
        "eligible_for_followup": all(conditions[k] for k in (
            "minimum_sdk", "native_translation_abi_candidate", "installed_model_abi_candidate",
            "role_feature", "debug_package_present", "foreground_user_stable")) and
            identity["status"] == "EXACT_PREVIEW_MATCH",
        "acceptance": "NOT_TESTED",
        "limitations": [
            "Exact identity requires an explicit preview selection, original digest-pinned ZIP and readable installed base APK.",
            "Different preview signing identities are not interchangeable; this tool never authorizes installation or migration.",
            "Without a verified preview, capability inventory is available but exact follow-up eligibility is false.",
            "A matching APK hash is not hardware acceptance. Resolver identity is only a capability candidate.",
            "Installed APK must match a model-capable ABI, not merely a device supporting that ABI.",
            "Foreground user sampled before and after; no user ID retained. An intervening switch-and-return is not detectable.",
            "ABI is only a candidate condition; actual installed APK native libraries not verified.",
            "No device serial, IP, Wi-Fi SSID, user media, account or pairing code collected.",
            "No NSD traffic, playback, HDMI, HDR, AVR, permission grant or device mutation performed."
        ],
    }

def adb_shell(serial):
    prefix = ["adb"] + (["-s", serial] if serial else [])
    def shell(*args):
        result = subprocess.run(prefix + ["shell", *args], check=True,
                                capture_output=True, text=True, timeout=20)
        return result.stdout
    return shell

class PreflightTests(unittest.TestCase):
    def fake(self, sdk="37", abi="arm64-v8a,armeabi-v7a", tv=True, installed=True):
        values = {
            ("am", "get-current-user"): "0\n",
            ("getprop", "ro.build.version.sdk"): sdk,
            ("getprop", "ro.product.cpu.abilist"): abi,
            ("getprop", "ro.product.manufacturer"): "Synthetic",
            ("getprop", "ro.product.model"): "Fixture",
            ("getprop", "ro.build.version.release"): "17",
            ("pm", "list", "features"): "feature:android.software.leanback\n" if tv else "",
            ("pm", "list", "packages", "--user", "0", PACKAGE): "package:" + PACKAGE + "\n" if installed else "",
            ("getconf", "PAGE_SIZE"): "16384\n",
            ("cmd", "package", "resolve-activity", "--brief", "--user", "0", "-a", "android.intent.action.OPEN_DOCUMENT", "-t", "'*/*'"): "com.android.tv.frameworkpackagestubs/.Stubs$DocumentsStub\n",
            ("dumpsys", "package", PACKAGE): " versionName=1.0\n versionCode=1 minSdk=28\n secret=not-exported\n",
        }
        return lambda *args: values[args]
    def test_exact_manifest_and_installed_hash(self):
        rows = []
        for i, (role, abi) in enumerate((r,a) for r in MIN_SDK for a in ABIS):
            rows.append(f"{i:064x}  ./{role}/{role}-libre-{abi}-debug.apk")
        manifest = parse_manifest("\n".join(rows))
        self.assertEqual(len(manifest), 8)
        for invalid in ("\n".join(rows[:-1]), "\n".join(rows+[rows[0]]),
                        "\n".join(rows).replace("./phone/", "../phone/",1)):
            with self.assertRaises(ValueError):
                parse_manifest(invalid)
        base = "/data/app/~~Fixture==/com.decopa.erkvision.debug-Fixture==/base.apk"
        fake = self.fake()
        def shell(*args):
            if args == ("pm", "path", "--user", "0", PACKAGE):
                return "package:"+base+"\n"
            if args == ("sha256sum", base):
                return manifest[("tv","arm64-v8a")]+"  "+base+"\n"
            return fake(*args)
        result = collect("tv",shell,manifest,"prior")
        self.assertEqual(result["installed_preview_identity"]["status"],"EXACT_PREVIEW_MATCH")
        self.assertEqual(result["installed_preview_identity"]["matched_abi"],"arm64-v8a")
        self.assertNotIn(base,json.dumps(result))
        self.assertTrue(result["eligible_for_followup"])
        self.assertFalse(collect("phone",shell,manifest,"prior")["eligible_for_followup"])
        self.assertEqual(result["platform_capability"]["document_picker"],"KNOWN_TV_STUB")
        self.assertEqual(result["platform_capability"]["page_size"],16384)
    def test_hash_unavailable_or_split_is_not_accepted(self):
        manifest = {("tv","arm64-v8a"): "a"*64}
        def shell(*args):
            if args[0] == "pm":
                return "package:/data/app/a/base.apk\npackage:/data/app/a/split.apk\n"
            raise OSError()
        self.assertEqual(installed_identity("tv",shell,manifest,["arm64-v8a"],True,"0")["status"],
                         "UNSUPPORTED_PACKAGE_LAYOUT")
        self.assertEqual(installed_identity("tv",lambda *a: (_ for _ in ()).throw(OSError()),
                          manifest,["arm64-v8a"],True,"0")["status"],"HASH_UNAVAILABLE")
    def test_wrong_preview_zip_rejected_before_read(self):
        import tempfile
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder,"wrong.zip")
            path.write_bytes(b"wrong")
            with self.assertRaises(ValueError):
                verified_manifest(path,"prior")
    def test_compatible_tv(self):
        report = collect("tv", self.fake())
        self.assertFalse(report["eligible_for_followup"])
        self.assertIsNone(report["source_candidate"])
        self.assertTrue(report["checks"]["android_17_permission_gate_applicable"])
        self.assertEqual(report["acceptance"], "NOT_TESTED")
        self.assertNotIn("not-exported", json.dumps(report))
    def test_preview_identity_is_explicit_and_not_interchangeable(self):
        manifest = {("tv","arm64-v8a"): "a"*64}
        fake = self.fake()
        path = "/data/app/fixture/base.apk"
        def shell(*args):
            if args == ("pm", "path", "--user", "0", PACKAGE):
                return "package:"+path+"\n"
            if args == ("sha256sum", path):
                return "a"*64+"  "+path+"\n"
            return fake(*args)
        for preview in PREVIEWS:
            result = collect("tv",shell,manifest,preview)
            self.assertEqual(result["source_candidate"],PREVIEWS[preview]["source"])
            self.assertEqual(result["preview_artifact"],PREVIEWS[preview]["artifact"])
            self.assertTrue(result["eligible_for_followup"])
        self.assertFalse(collect("tv",shell,{("tv","arm64-v8a"):"b"*64},"successor")["eligible_for_followup"])
        self.assertEqual(len(PREVIEWS),5)
        for field in ("source","artifact","sha256","signer"):
            self.assertEqual(len({v[field] for v in PREVIEWS.values()}),5)
        for manifest_arg, preview_arg in ((manifest,None),(None,"prior"),(manifest,"unknown")):
            with self.assertRaises(ValueError):
                collect("tv",shell,manifest_arg,preview_arg)
    def test_32bit_apk_on_64bit_device_not_model_eligible(self):
        manifest = {("phone","armeabi-v7a"): "c"*64}
        fake = self.fake(tv=False)
        path = "/data/app/fixture/base.apk"
        def shell(*args):
            if args == ("pm", "path", "--user", "0", PACKAGE):
                return "package:"+path+"\n"
            if args == ("sha256sum", path):
                return "c"*64+"  "+path+"\n"
            return fake(*args)
        report = collect("phone",shell,manifest,"successor")
        self.assertEqual(report["installed_preview_identity"]["status"],"EXACT_PREVIEW_MATCH")
        self.assertTrue(report["checks"]["native_translation_abi_candidate"])
        self.assertFalse(report["checks"]["installed_model_abi_candidate"])
        self.assertFalse(report["eligible_for_followup"])

    def test_foreground_user_scoped_and_switch_fails_closed(self):
        fake = self.fake()
        path = "/data/app/fixture/base.apk"
        manifest = {("tv","arm64-v8a"): "a"*64}
        users = iter(("73","74"))
        calls = []
        def shell(*args):
            calls.append(args)
            if args == ("am","get-current-user"):
                return next(users)
            if args == ("pm","path","--user","73",PACKAGE):
                return "package:"+path+"\n"
            if args == ("sha256sum",path):
                return "a"*64+"  "+path+"\n"
            if "--user" in args:
                assert args[args.index("--user")+1]=="73"
                args=tuple("0" if a=="73" else a for a in args)
            return fake(*args)
        report=collect("tv",shell,manifest,"successor")
        self.assertFalse(report["eligible_for_followup"])
        self.assertFalse(report["checks"]["foreground_user_stable"])
        self.assertEqual(report["installed_preview_identity"]["status"],"FOREGROUND_USER_CHANGED")
        self.assertIsNone(report["debug_package_version"])
        self.assertEqual(report["platform_capability"]["document_picker"],"UNKNOWN_OR_UNRECOGNIZED")
        self.assertEqual(sum("--user" in args for args in calls),3)
        self.assertNotIn('"user":',json.dumps(report))
        self.assertNotIn('"73"',json.dumps(report))

    def test_invalid_foreground_user_fails_before_device_inspection(self):
        for invalid in ("", "current", "-1", "2147483648", "0; echo unsafe"):
            def shell(*args):
                self.assertEqual(args,("am","get-current-user"))
                return invalid
            with self.assertRaises(ValueError):
                collect("phone",shell)

    def test_factory_h2_sdk_rejected(self):
        report = collect("tv", self.fake(sdk="23", abi="armeabi-v7a"))
        self.assertFalse(report["checks"]["minimum_sdk"])
        self.assertFalse(report["eligible_for_followup"])
    def test_non_tv_and_missing_package(self):
        self.assertFalse(collect("tv", self.fake(tv=False))["eligible_for_followup"])
        self.assertFalse(collect("phone", self.fake(installed=False))["eligible_for_followup"])
    def test_api35_and_invalid_sdk(self):
        self.assertFalse(collect("phone", self.fake(sdk="35"))["checks"]["android_17_permission_gate_applicable"])
        with self.assertRaises(ValueError):
            collect("phone", self.fake(sdk=""))

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--role", choices=MIN_SDK)
    parser.add_argument("--serial", help="Optional explicit ADB target; never stored")
    parser.add_argument("--output", type=Path)
    parser.add_argument("--preview", choices=PREVIEWS, help="Explicit exact preview identity")
    parser.add_argument("--preview-zip", type=Path, help="Original ZIP matching --preview")
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        unittest.main(argv=["physical-preflight"], exit=True)
    if not args.role or not args.output:
        parser.error("--role and --output are required for device preflight")
    if bool(args.preview) != bool(args.preview_zip):
        parser.error("--preview and --preview-zip must be supplied together")
    try:
        manifest = verified_manifest(args.preview_zip, args.preview) if args.preview_zip else None
        report = collect(args.role, adb_shell(args.serial), manifest, args.preview)
    except (OSError, subprocess.SubprocessError, ValueError, zipfile.BadZipFile, KeyError):
        parser.exit(2, "Preflight unavailable: check original preview ZIP, ADB authorization and selected device. No acceptance recorded.\n")
    # Exclusive creation avoids destroying a previous evidence file.
    with args.output.open("x", encoding="utf-8") as output:
        json.dump(report, output, ensure_ascii=False, indent=2)
        output.write("\n")
    print("Read-only preflight saved; physical acceptance NOT_TESTED.")
    return 0 if report["eligible_for_followup"] else 1

if __name__ == "__main__":
    raise SystemExit(main())
