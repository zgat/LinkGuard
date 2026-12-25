#!/usr/bin/env python3
# SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
"""Build and verify LinkGuard. This script does not install APKs or publish releases."""
import argparse
import hashlib
from io import BytesIO
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
from xml.etree import ElementTree
import zipfile

from api_source import API, REV, ROOT, SOURCE_SHA256, verified_files
import libsu_source

SDK = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ".")
BT = SDK / "build-tools/37.0.0"
ANDROID = SDK / "platforms/android-36/android.jar"
JAVA = Path(os.environ["JAVA_HOME"]) if os.environ.get("JAVA_HOME") else Path(shutil.which("javac") or "/bin/javac").resolve().parents[1]
ENV = dict(os.environ, JAVA_HOME=str(JAVA), PATH=str(JAVA / "bin") + os.pathsep + os.environ.get("PATH",""))
ENV.pop("LG_SIGNING_PASS", None)
MANIFEST = ElementTree.parse(ROOT / "app/AndroidManifest.xml").getroot()
VERSION = MANIFEST.get("{http://schemas.android.com/apk/res/android}versionName")
CODE = int(MANIFEST.get("{http://schemas.android.com/apk/res/android}versionCode"))
if not re.fullmatch(r"(0|[1-9][0-9]{0,8})(\.(0|[1-9][0-9]{0,8})){2}", VERSION):
    raise ValueError("Expected a stable major.minor.patch version")
APK = f"LinkGuard-{VERSION}.apk"
PERMISSIONS = ["com.hamondev.shevery.permission.PRIVILEGED_API", "moe.shizuku.manager.permission.API_V23",
               "android.permission.INTERNET"]

LOCAL_KEY=Path.home()/"Library/Application Support/LinkGuard/signing/linkguard.p12"
KEYCHAIN=["/usr/bin/swift",str(ROOT/"tools/signing.swift")]

def signing_secret():
    p=subprocess.run(KEYCHAIN+["read"],stdout=subprocess.PIPE,stdin=subprocess.DEVNULL)
    if p.returncode==3:return None
    if p.returncode or not re.fullmatch(rb"[A-Za-z0-9_-]{32,127}",p.stdout):
        raise RuntimeError("Unable to read the LinkGuard signing item")
    return p.stdout.decode("ascii")

def generate(key,secret):
    run(JAVA/"bin/keytool","-genkeypair","-storetype","PKCS12","-keystore",key,
        "-alias","linkguard","-keyalg","RSA","-keysize","3072","-validity","7300",
        "-dname","CN=Local Link Guard","-storepass:env","LG_SIGNING_PASS",env=dict(ENV,LG_SIGNING_PASS=secret))

def local_signing(init):
    if LOCAL_KEY.is_symlink():raise ValueError("Unexpected signing key symlink")
    if not LOCAL_KEY.exists() and not init:
        raise ValueError("Use --init-signing once on this Mac, or supply LG_KEYSTORE and LG_SIGNING_PASS")
    secret=signing_secret()
    if not LOCAL_KEY.exists():
        if secret is not None:raise RuntimeError("Keychain entry exists but the keystore is missing. Restore the original keystore.")
        LOCAL_KEY.parent.mkdir(mode=0o700,parents=True,exist_ok=True)
        secret=secrets.token_urlsafe(40)
        with tempfile.TemporaryDirectory(dir=LOCAL_KEY.parent) as tmp:
            tmpkey=Path(tmp)/"new.p12"
            generate(tmpkey,secret)
            tmpkey.chmod(0o600)
            subprocess.run(KEYCHAIN+["add"],input=secret.encode(),stdout=subprocess.DEVNULL,check=True)
            os.link(tmpkey,LOCAL_KEY)
        if signing_secret()!=secret:raise RuntimeError("Unable to re-read the signing credential")
    if not secret or not LOCAL_KEY.is_file() or LOCAL_KEY.stat().st_mode & 0o077:
        raise ValueError("Missing Keychain item or unsafe file mode")
    run(JAVA/"bin/keytool","-list","-keystore",LOCAL_KEY,"-alias","linkguard",
        "-storepass:env","LG_SIGNING_PASS",env=dict(ENV,LG_SIGNING_PASS=secret))
    return LOCAL_KEY,secret
def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()
def run(*args,env=ENV):
    subprocess.run(list(args),env=env,check=True)
def output(*args):
    return subprocess.check_output(list(args),text=True,env=ENV).strip()

def check_translations():
    res = ROOT / "app/res"
    def catalog(folder):
        entries = ElementTree.parse(res / folder / "strings.xml").getroot()
        values = {item.attrib["name"]: item.text for item in entries}
        if len(entries) != len(values) or not all(values.values()):
            raise ValueError(f"Duplicate or empty strings in {folder}")
        return values

    english, chinese = catalog("values"), catalog("values-zh")
    if english.keys() != chinese.keys():
        raise ValueError(f"Missing translations: {english.keys() ^ chinese.keys()}")
    for name, value in english.items():
        pattern = r"%\d+\$[sd]"
        if sorted(re.findall(pattern, value)) != sorted(re.findall(pattern, chinese[name])):
            raise ValueError(f"Format arguments differ for {name}")
    locales = ElementTree.parse(res / "xml/locales_config.xml").getroot()
    if {item.get("{http://schemas.android.com/apk/res/android}name") for item in locales} != {"en", "zh-CN"}:
        raise ValueError("Expected English and Simplified Chinese locales")
    print(f"PASS {len(english)} bilingual strings and locale configuration", flush=True)


def tests(t):
    check_translations()
    dest = t / "test"
    dest.mkdir()
    run(JAVA/"bin/javac", "-encoding", "UTF-8", "-d",dest, ROOT/"app/src/guard/Rules.java",
        ROOT/"app/src/guard/Policy.java", ROOT/"app/src/guard/Replay.java", ROOT/"app/src/guard/ShadeState.java",
        ROOT/"app/src/guard/ToolPanel.java",
        ROOT/"app/src/local/linkguard/app/AppChoices.java", ROOT/"tests/PolicyTest.java",
        ROOT/"tests/RedirectTest.java", ROOT/"tests/ReplayTest.java", ROOT/"tests/RetryScopeTest.java",
        ROOT/"tests/ReturnTest.java", ROOT/"tests/AppChoicesTest.java", ROOT/"tests/GroupTest.java")
    run(JAVA/"bin/java","-cp",dest,"guard.PolicyTest")
    run(JAVA/"bin/java","-cp",dest,"guard.RedirectTest")
    run(JAVA/"bin/java","-cp",dest,"guard.ReplayTest")
    run(JAVA/"bin/java","-cp",dest,"guard.RetryScopeTest")
    run(JAVA/"bin/java","-cp",dest,"guard.ReturnTest")
    run(JAVA/"bin/java","-cp",dest,"local.linkguard.app.AppChoicesTest")
    run(JAVA/"bin/java","-cp",dest,"guard.GroupTest")


def verify(apk):
    run(BT/"zipalign","-c","4",apk)
    info = output(BT/"apksigner","verify","--verbose","--print-certs",apk)
    permissions = output(BT/"aapt2","dump","permissions",apk)
    badge = output(BT/"aapt2","dump","badging",apk).splitlines()[0]
    expected = f"package: name='local.linkguard.app' versionCode='{CODE}' versionName='{VERSION}'"
    if not badge.startswith(expected):
        raise ValueError("Unexpected package or version")
    if sorted(re.findall(r"uses-permission[^']*'([^']+)'",permissions)) != sorted(PERMISSIONS):
        raise ValueError("Unexpected permissions "+permissions)
    match = re.findall(r"certificate SHA-256 digest: ([a-f0-9]{64})",info)
    if len(match)!=1 or "Number of signers: 1" not in info:
        raise ValueError("Expected exactly one signer")
    with zipfile.ZipFile(apk) as z:
        if z.testzip() or any(n.endswith((".so",".p12",".jks",".key",".pem")) for n in z.namelist()):
            raise ValueError("Unexpected APK contents")
        if z.read("assets/Shevery-API-LICENSE.txt") != (ROOT/"third_party/Shevery-API-LICENSE.txt").read_bytes():
            raise ValueError("Unexpected Shevery API license")
        if z.read("assets/libsu-LICENSE.txt") != (ROOT/"third_party/libsu-LICENSE.txt").read_bytes():
            raise ValueError("Unexpected libsu license")
        with zipfile.ZipFile(BytesIO(z.read("assets/main.jar"))) as bootstrap:
            if bootstrap.namelist()!=["classes.dex"] or bootstrap.testzip():
                raise ValueError("Unexpected libsu bootstrap")
        if z.read("assets/LinkGuard-LICENSE.txt") != (ROOT/"LICENSE").read_bytes():
            raise ValueError("Unexpected project license")
    return match[0]


def root_bootstrap(t, compiler, cp):
    # Build libsu's small RootService launcher from the same pinned source as the app.
    # No upstream Gradle scripts or precompiled bootstrap binaries are used.
    files = libsu_source.extract(t/"libsu")
    generated = t/"root-java"
    generated.mkdir()
    for path in files:
        if path.suffix==".aidl":
            run(BT/"aidl","--lang=java","-p"+str(ANDROID.with_name("framework.aidl")),
                "-I"+str(t/"libsu/service/src/main/aidl"),"-o"+str(generated),path)
    run(*compiler,"-cp",cp,"-d",t/"classes",*[p for p in files if p.suffix==".java"],
        *sorted(generated.rglob("*.java")))
    internal = t/"classes/com/topjohnwu/superuser/internal"
    entry = [p for prefix in ("RootServerMain","IRootServiceManager")
             for p in sorted(internal.glob(prefix+"*.class"))]
    boot = t/"bootstrap"
    boot.mkdir()
    run(BT/"d8","--release","--min-api","33","--lib",ANDROID,"--output",boot,*entry)
    with zipfile.ZipFile(t/"assets/main.jar","w") as archive:
        archive.writestr(zipfile.ZipInfo("classes.dex"),(boot/"classes.dex").read_bytes())


def compile_app(t, src, upstream):
    for name in ("java","classes","stubs","dex","assets"):
        (t/name).mkdir()
    shutil.copyfile(API/"LICENSE", t/"assets/Shevery-API-LICENSE.txt")
    shutil.copyfile(ROOT/"third_party/libsu-LICENSE.txt", t/"assets/libsu-LICENSE.txt")
    shutil.copyfile(ROOT/"LICENSE", t/"assets/LinkGuard-LICENSE.txt")
    compiler = [JAVA/"bin/javac","--release","11","-encoding","UTF-8","-g:none","-Xlint:-options"]
    run(*compiler,"-cp",ANDROID,"-d",t/"stubs",*sorted((ROOT/"stubs").rglob("*.java")))
    cp = os.pathsep.join(map(str,[ANDROID,t/"stubs",t/"classes"]))
    root_bootstrap(t,compiler,cp)
    # Keep English available explicitly even if Chinese is next in the locale list.
    resources = t / "res"
    shutil.copytree(src / "res", resources)
    (resources / "values-en").mkdir()
    shutil.copyfile(resources / "values/strings.xml", resources / "values-en/strings.xml")
    run(BT/"aapt2","compile","--dir",resources,"-o",t/"resources.zip")
    run(BT/"aapt2","link","-I",ANDROID,"--manifest",src/"AndroidManifest.xml",
        "--no-resource-deduping","--java",t/"java","-A",t/"assets","-o",t/"unsigned.apk",t/"resources.zip")
    aidl_roots = [src/"aidl", API/"aidl/src/main/aidl"]
    for path in sorted((src/"aidl").rglob("*.aidl")) + [p for p in upstream if p.suffix==".aidl"]:
        run(BT/"aidl","--lang=java","-p"+str(ANDROID.with_name("framework.aidl")),
            *["-I"+str(d) for d in aidl_roots],"-o"+str(t/"java"),path)
    run(*compiler,"-cp",cp,"-d",t/"classes",*sorted((src/"src").rglob("*.java")),
        *sorted((t/"java").rglob("*.java")),*[p for p in upstream if p.suffix==".java"])
    run(BT/"d8","--release","--min-api","33","--lib",ANDROID,"--classpath",t/"stubs",
        "--output",t/"dex",*sorted((t/"classes").rglob("*.class")))
    dex = t/"dex/classes.dex"
    if list((t/"dex").glob("*.dex")) != [dex]:
        raise ValueError("Expected a single DEX file")
    descriptors = output(BT/"dexdump","-l","plain",dex)
    if re.search(r"Class descriptor\s*:\s*'L(?:android/|androidx/annotation/)",descriptors):
        raise ValueError("Compile-only stubs must not ship")
    with zipfile.ZipFile(t/"unsigned.apk","a") as z:
        z.writestr(zipfile.ZipInfo("classes.dex"),dex.read_bytes(),compress_type=zipfile.ZIP_STORED)
    run(BT/"zipalign","-f","4",t/"unsigned.apk",t/"aligned.apk")
    return dex


def build(t, where, test_apk, init):
    if not ANDROID.is_file() or not BT.is_dir():
        raise SystemExit("Set ANDROID_HOME to an SDK containing platform 36 and build-tools 37.0.0.")
    if not API.is_dir():
        raise SystemExit("Run python3 -B tools/api_source.py first, or set SHEVERY_API.")
    upstream = verified_files(API)
    src = ROOT/"app"
    dex = compile_app(t,src,upstream)
    if test_apk:
        key,secret = t/"temporary.p12",secrets.token_urlsafe(40)
        generate(key,secret)
        kind = "temporary"
    elif "LG_KEYSTORE" in os.environ:
        key,secret = Path(os.environ["LG_KEYSTORE"]),os.environ["LG_SIGNING_PASS"]
        kind = "external"
    else:
        if sys.platform!="darwin":
            raise SystemExit("Provide LG_KEYSTORE and LG_SIGNING_PASS or use --test-apk.")
        key,secret = local_signing(init)
        kind = "macOS-keychain"
    run(BT/"apksigner","sign","--ks",key,"--ks-key-alias","linkguard","--ks-pass","env:LG_SIGNING_PASS",
        "--v4-signing-enabled","false","--out",t/"signed.apk",t/"aligned.apk",env=dict(ENV,LG_SIGNING_PASS=secret))
    cert = verify(t/"signed.apk")
    where.mkdir(exist_ok=True,parents=True)
    apk = where/(f"LinkGuard-{VERSION}-test.apk" if test_apk else APK)
    if apk.exists() and not test_apk and sha(apk)!=sha(t/"signed.apk"):
        raise ValueError("A different release APK already exists. Choose a new version or output directory.")
    shutil.copyfile(t/"signed.apk",apk)
    inputs = [ROOT/"LICENSE",*sorted((ROOT/"third_party").glob("*-LICENSE.txt")),*sorted((ROOT/"tools").glob("*.py")),ROOT/"tools/signing.swift",
              *sorted((ROOT/"tests").glob("*.java")),*sorted(src.rglob("*")),*sorted((ROOT/"stubs").rglob("*"))]
    manifest = {
        "command":"python3 -B tools/build.py"+(" --test-apk" if test_apk else ""),
        "android":"android-36, build-tools 37.0.0, javac --release 11, d8 --release --min-api 33, zipalign 4, apksigner",
        "java":output(JAVA/"bin/javac","-version"),"api":REV,"api_source_sha256":SOURCE_SHA256,
        "libsu":libsu_source.REV,"libsu_source_sha256":libsu_source.SOURCE_SHA256,
        "libsu_bootstrap_sha256":sha(t/"assets/main.jar"),
        "inputs":{p.relative_to(ROOT).as_posix():sha(p) for p in inputs if p.is_file()},
        "file":apk.name,"size":apk.stat().st_size,"sha256":sha(apk),"dex_sha256":sha(dex),
        "signer_sha256":cert,"permissions":PERMISSIONS,"signing":kind
    }
    (where/(apk.name+".sha256")).write_text(sha(apk)+"  "+apk.name+"\n",encoding="utf-8")
    (where/(apk.stem+".build.json")).write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print("VERIFIED",apk.name,apk.stat().st_size,sha(apk),cert,flush=True)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    actions=parser.add_mutually_exclusive_group()
    actions.add_argument("--tests", action="store_true", help="JDK-only offline regression tests")
    actions.add_argument("--test-apk", action="store_true", help="Sign with a disposable test key, never install over a release")
    actions.add_argument("--init-signing", action="store_true", help="Initialize a dedicated signing key on macOS")
    parser.add_argument("--output",type=Path,help="Output directory (defaults to dist or build/test)")
    args=parser.parse_args()
    with tempfile.TemporaryDirectory() as tmp:
        t=Path(tmp)
        tests(t)
        if not args.tests:
            where=args.output or ROOT/("build/test" if args.test_apk else "dist")
            build(t,where,args.test_apk,args.init_signing)


if __name__=="__main__":
    main()
