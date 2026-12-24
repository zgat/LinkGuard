#!/usr/bin/env python3
# SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
"""Run the release client on a JDK with a test-only Android JSON implementation."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
from urllib.parse import urlsplit
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
LIB = ROOT / ".deps" / "android-json.jar"
URL = ("https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/"
       "0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar")
SHA256 = "dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prepare",action="store_true",help="Fetch and verify the optional host test library")
    parser.add_argument("--live",action="store_true",help="Also request the public stable GitHub release")
    args = parser.parse_args()
    if args.prepare and not LIB.exists():
        data = subprocess.check_output(["curl","--proto","=https","--fail","--silent","--show-error",
                                        "--max-time","30","--retry","2",URL])
        if hashlib.sha256(data).hexdigest()!=SHA256:
            raise SystemExit("Unexpected JSON dependency")
        LIB.parent.mkdir(exist_ok=True)
        with LIB.open("xb") as out:
            out.write(data)
    if not LIB.is_file() or LIB.is_symlink() or hashlib.sha256(LIB.read_bytes()).hexdigest()!=SHA256:
        raise SystemExit("Missing or invalid test library. Use --prepare to fetch a missing library.")
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(["javac","--release","11","-encoding","UTF-8","-cp",LIB,"-d",tmp,
                        ROOT/"app/src/local/linkguard/app/ReleaseCheck.java",
                        ROOT/"tests/ReleaseCheckTest.java"],check=True)
        settings = []
        if args.live:
            proxy = urlsplit(os.getenv("https_proxy") or os.getenv("HTTPS_PROXY") or "")
            if proxy.scheme=="http" and proxy.hostname and proxy.port and not proxy.username:
                settings = ["-Dhttps.proxyHost="+proxy.hostname, "-Dhttps.proxyPort="+str(proxy.port)]
        version = ElementTree.parse(ROOT/"app/AndroidManifest.xml").getroot().get(
            "{http://schemas.android.com/apk/res/android}versionName")
        subprocess.run(["java",*settings,"-cp",tmp+os.pathsep+str(LIB),"local.linkguard.app.ReleaseCheckTest",
                        *(["--live",version] if args.live else [])],check=True)


if __name__=="__main__":
    main()
