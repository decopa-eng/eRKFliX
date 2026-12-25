"""Offline, read-only APK continuity gate. Never signs, installs or publishes.

Requires trusted local Android SDK aapt/apksigner and an owner-approved public
certificate fingerprint. Deliberately does not admit signing key rotation.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import re
import subprocess
import unittest

PACKAGE = "com.decopa.erkvision"
KNOWN_DEBUG = {
    "b059eab4a29fc26576b53137570b69979ea1819bf6a08312184c1c1bb2bc62ac",
    "afdc828cceca361e6b243197bb76f9e8f91630551561b8931182a18c23b666e8",
    "69f77e3e683f494b0995838de9b7e34b334d34c819a33e78f495a27ca1dc1e10",
    "9dcd426ea89da7ebd0c88d0f99253e324edd24c0bb32751f4e15304cba235dc9",
    "2587773759441e36641d2e2df5854d2a8de4143521083e5b0cf414cee2bff520",
}
ABIS = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}
HEX = r"[a-fA-F0-9]{64}"

def fingerprint(value):
    if not re.fullmatch(HEX, value):
        raise ValueError("Expected a 64-digit certificate SHA-256")
    value = value.lower()
    if value in KNOWN_DEBUG:
        raise ValueError("Known ephemeral debug signer is not a release identity")
    return value

def certificate(report):
    if not re.search(r"(?m)^Verifies\r?$", report):
        raise ValueError("APK signature verification failed")
    if re.findall(r"(?m)^Number of signers: (\d+)\s*$", report) != ["1"]:
        raise ValueError("Expected exactly one signer")
    if not re.search(r"(?m)^Verified using (v2|v3|v3\.1) scheme \(APK Signature Scheme \1\): true\r?$", report):
        raise ValueError("Verified modern APK signature required")
    lines = re.findall(r"(?m)^.* certificate SHA-256 digest:.*$", report)
    digests = []
    for line in lines:
        match = re.fullmatch(r"(?:Signer #1|V[12] Signer:|V3(?:\.[01])? Signer:) certificate SHA-256 digest: ("+HEX+r")[ \t]*\r?", line)
        if not match:
            raise ValueError("Unrecognized signer report")
        digests.append(match[1].lower())
    if not digests or len(set(digests)) != 1:
        raise ValueError("Ambiguous reported signer identities")
    return fingerprint(digests[0])

def identity(badging, manifest):
    lines = [line for line in badging.splitlines() if line.startswith("package: ")]
    if len(lines) != 1:
        raise ValueError("Ambiguous package")
    m = re.match(r"package: name='([^']+)' versionCode='([0-9]{1,10})' versionName='([^']+)'(?: |$)",lines[0])
    if not m or m[1] != PACKAGE or not 0 < int(m[2]) <= 2100000000:
        raise ValueError("Invalid release package or version")
    if re.search(r"(?m)^application-debuggable\s*$",badging):
        raise ValueError("Debuggable APK is not a release")
    if re.search(r"(?m)^\s*E: instrumentation(?:\s|$)",manifest):
        raise ValueError("Instrumentation APK is not a release")
    if not re.search(r"(?m)^\s*E: manifest(?:\s|$)",manifest):
        raise ValueError("Missing manifest evidence")
    abi_lines = [line.strip() for line in re.findall(r"(?m)^native-code: (.+)$",badging)]
    if len(abi_lines) != 1 or not re.fullmatch(r"'[a-z0-9_-]+'",abi_lines[0]):
        raise ValueError("Exactly one native ABI required")
    abi = abi_lines[0][1:-1]
    if abi not in ABIS:
        raise ValueError("Unsupported ABI")
    # The role is identified by the actual launcher category in the manifest.
    role = "tv" if re.search(r'android\.intent\.category\.LEANBACK_LAUNCHER',manifest) else "phone"
    return {"package":m[1],"version_code":int(m[2]),"version_name":m[3],"abi":abi,"role":role}

def check_pair(old,new,expected,role,abi):
    expected = fingerprint(expected)
    if any(item["signer"] != expected for item in (old,new)):
        raise ValueError("APK signer differs from approved release identity")
    if any(item["package"] != PACKAGE or item["role"] != role or item["abi"] != abi for item in (old,new)):
        raise ValueError("Package, target role or ABI differs")
    if new["version_code"] <= old["version_code"]:
        raise ValueError("Successor versionCode must strictly increase")
    if new["sha256"] == old["sha256"]:
        raise ValueError("Identical APKs are not a version transition")
    return {"status":"STATIC_CONTINUITY_PASS", "previous":old, "successor":new,
            "device_upgrade_acceptance":"NOT_TESTED", "publication_authorized":False}

def hash_file(path):
    with path.open("rb") as stream:
        digest = hashlib.sha256()
        for block in iter(lambda:stream.read(1024*1024),b""):
            digest.update(block)
        return digest.hexdigest()

def inspect(path,tools):
    if not path.is_file() or path.is_symlink():
        raise ValueError("Expected regular local APK")
    def run(tool,*args):
        # Absolute local executable chosen by operator, never a shell command.
        if os.name == "nt" and tool == "apksigner":
            java = shutil.which("java")
            jar = tools / "lib" / "apksigner.jar"
            if not java or not jar.is_file():
                raise ValueError("Java and SDK apksigner JAR required on Windows")
            command = [java, "-jar", str(jar)]
        else:
            executable = tools / (tool + ".exe" if os.name == "nt" else tool)
            if not executable.is_file():
                raise ValueError("Required SDK build tool unavailable")
            command = [str(executable)]
        return subprocess.run([*command,*args],check=True,capture_output=True,
                              text=True,timeout=180).stdout
    initial = hash_file(path)
    report = run("apksigner","verify","--verbose","--print-certs",str(path))
    badging = run("aapt","dump","badging",str(path))
    manifest = run("aapt","dump","xmltree",str(path),"AndroidManifest.xml")
    result = identity(badging,manifest)
    result["signer"] = certificate(report)
    result["sha256"] = hash_file(path)
    if result["sha256"] != initial:
        raise ValueError("APK changed during verification")
    return result

class Tests(unittest.TestCase):
    def report(self,digest="a"*64):
        return ("Verifies\nVerified using v2 scheme (APK Signature Scheme v2): true\n"
                "Number of signers: 1\nV2 Signer: certificate SHA-256 digest: "+digest+"\n")
    def badging(self,version=100,package=PACKAGE):
        return f"package: name='{package}' versionCode='{version}' versionName='1.0' platformBuildVersionName=''\nnative-code: 'x86_64'\n"
    def item(self,version,sha,signer="a"*64):
        return dict(identity(self.badging(version),"E: manifest\n"),sha256=sha,signer=signer)
    def test_pair(self):
        self.assertEqual(check_pair(self.item(100,"a"),self.item(200,"b"),"a"*64,"phone","x86_64")["status"],"STATIC_CONTINUITY_PASS")
    def test_wrong_signer_and_nonincreasing_version(self):
        old = self.item(100,"a")
        for new in (self.item(200,"b","b"*64),self.item(100,"b"),self.item(99,"b"),self.item(200,"a")):
            with self.assertRaises(ValueError):
                check_pair(old,new,"a"*64,"phone","x86_64")
    def test_signer_formats(self):
        report = self.report()
        self.assertEqual(certificate(report),"a"*64)
        self.assertEqual(certificate(report.replace("V2 Signer:","Signer #1")),"a"*64)
        self.assertEqual(certificate(report.replace("v2","v3").replace("V2 Signer:","V3 Signer:")),"a"*64)
        # Exact modern prefix from actual SDK run 51792985686.
        actual = ("Verifies\nVerified using v2 scheme (APK Signature Scheme v2): false\n"
                  "Verified using v3 scheme (APK Signature Scheme v3): true\n"
                  "Number of signers: 1\nV3.0 Signer: certificate SHA-256 digest: "
                  "9233e6de66fbafee73a914c3ce82709c3f92b6f25a8781b6acb46c1be23fc8bf\n")
        self.assertEqual(certificate(actual),"9233e6de66fbafee73a914c3ce82709c3f92b6f25a8781b6acb46c1be23fc8bf")
        self.assertEqual(certificate(report+"V3 Signer: certificate SHA-256 digest: "+"a"*64+"\n"),"a"*64)
    def test_signer_rejections(self):
        report=self.report()
        for value in (report.replace("Verifies","FAIL"),report.replace("true","false"),
                      report.replace("signers: 1","signers: 2"),
                      report+"V3 Signer: certificate SHA-256 digest: "+"b"*64+"\n"):
            with self.assertRaises(ValueError):
                certificate(value)

    def test_every_observed_debug_signer_rejected_even_if_explicitly_selected(self):
        self.assertEqual(len(KNOWN_DEBUG),5)
        for digest in sorted(KNOWN_DEBUG):
            for value in (digest,digest.upper()):
                with self.subTest(fingerprint=value):
                    with self.assertRaisesRegex(ValueError,"Known ephemeral debug signer"):
                        fingerprint(value)
                    with self.assertRaisesRegex(ValueError,"Known ephemeral debug signer"):
                        certificate(self.report(value))
                    with self.assertRaisesRegex(ValueError,"Known ephemeral debug signer"):
                        check_pair(self.item(100,"a",digest),self.item(200,"b",digest),value,"phone","x86_64")

    def test_package_debug_instrumentation_and_abi(self):
        badging=self.badging()
        for b,m in ((self.badging(package=PACKAGE+".debug"),"E: manifest"),
                    (badging+"application-debuggable\n","E: manifest"),
                    (badging,"E: manifest\n E: instrumentation (line=2)"),
                    (badging.replace("'x86_64'","'x86_64' 'arm64-v8a'"),"E: manifest"),
                    (badging,"")):
            with self.assertRaises(ValueError):
                identity(b,m)
    def test_role_and_abi_mismatch(self):
        old=self.item(100,"a")
        for new in (dict(self.item(200,"b"),role="tv"),dict(self.item(200,"b"),abi="arm64-v8a")):
            with self.assertRaises(ValueError):
                check_pair(old,new,"a"*64,"phone","x86_64")

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test",action="store_true")
    parser.add_argument("--previous",type=Path)
    parser.add_argument("--successor",type=Path)
    parser.add_argument("--build-tools",type=Path)
    parser.add_argument("--expected-signer")
    parser.add_argument("--role",choices=("phone","tv"))
    parser.add_argument("--abi",choices=sorted(ABIS))
    args=parser.parse_args()
    if args.self_test:
        unittest.main(argv=["release-continuity"])
    if not all((args.previous,args.successor,args.build_tools,args.expected_signer,args.role,args.abi)):
        parser.error("All APK, SDK, expected signer, role and ABI arguments are required")
    try:
        expected=fingerprint(args.expected_signer)
        tools=args.build_tools.resolve(strict=True)
        report=check_pair(inspect(args.previous.absolute(),tools),
                          inspect(args.successor.absolute(),tools),
                          expected,args.role,args.abi)
    except (OSError,ValueError,subprocess.SubprocessError) as exc:
        # Do not echo subprocess command lines, file paths or arbitrary tool output.
        if isinstance(exc,ValueError):
            parser.exit(1,"BLOCKED: "+str(exc)+"\n")
        parser.exit(1,"BLOCKED: local APK or SDK verification unavailable\n")
    print(json.dumps(report,indent=2))
    return 0

if __name__=="__main__":
    raise SystemExit(main())
