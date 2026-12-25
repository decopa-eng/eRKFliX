"""Read-only eRKVISION physical device eligibility check. Not hardware acceptance."""
import argparse
import json
import re
import subprocess
import unittest
from pathlib import Path

PACKAGE = "com.decopa.erkvision.debug"
SOURCE = "c4cc3255cff2cc5a03fa17bf34ebd7b38f7a8c4b"
# Exact buildSrc baseline; native translation JNI currently built for these ABIs.
MIN_SDK = {"phone": 29, "tv": 28}
MODEL_ABIS = {"arm64-v8a", "x86_64"}

def collect(role, shell):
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
    packages = set(shell("pm", "list", "packages", PACKAGE).splitlines())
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
    return {
        "schema": 1, "source_candidate": SOURCE, "role": role,
        "manufacturer": prop("ro.product.manufacturer"),
        "model": prop("ro.product.model"), "android_release": prop("ro.build.version.release"),
        "sdk": sdk, "abis": abis, "leanback": tv,
        "debug_package_version": version, "checks": conditions,
        "eligible_for_followup": all(conditions[k] for k in (
            "minimum_sdk", "native_translation_abi_candidate", "role_feature", "debug_package_present")),
        "acceptance": "NOT_TESTED",
        "limitations": [
            "Installed debug package is not proof of source SHA or matching APK digest.",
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
            ("getprop", "ro.build.version.sdk"): sdk,
            ("getprop", "ro.product.cpu.abilist"): abi,
            ("getprop", "ro.product.manufacturer"): "Synthetic",
            ("getprop", "ro.product.model"): "Fixture",
            ("getprop", "ro.build.version.release"): "17",
            ("pm", "list", "features"): "feature:android.software.leanback\n" if tv else "",
            ("pm", "list", "packages", PACKAGE): "package:" + PACKAGE + "\n" if installed else "",
            ("dumpsys", "package", PACKAGE): " versionName=1.0\n versionCode=1 minSdk=28\n secret=not-exported\n",
        }
        return lambda *args: values[args]
    def test_compatible_tv(self):
        report = collect("tv", self.fake())
        self.assertTrue(report["eligible_for_followup"])
        self.assertTrue(report["checks"]["android_17_permission_gate_applicable"])
        self.assertEqual(report["acceptance"], "NOT_TESTED")
        self.assertNotIn("not-exported", json.dumps(report))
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
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        unittest.main(argv=["physical-preflight"], exit=True)
    if not args.role or not args.output:
        parser.error("--role and --output are required for device preflight")
    try:
        report = collect(args.role, adb_shell(args.serial))
    except (OSError, subprocess.SubprocessError, ValueError):
        parser.exit(2, "Preflight unavailable: verify ADB authorization and selected device. No acceptance recorded.\n")
    # Exclusive creation avoids destroying a previous evidence file.
    with args.output.open("x", encoding="utf-8") as output:
        json.dump(report, output, ensure_ascii=False, indent=2)
        output.write("\n")
    print("Read-only preflight saved; physical acceptance NOT_TESTED.")
    return 0 if report["eligible_for_followup"] else 1

if __name__ == "__main__":
    raise SystemExit(main())
