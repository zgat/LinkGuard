# SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
"""Verify the original libsu sources used for the optional, explicitly authorized RootService."""
import hashlib
from io import BytesIO
from pathlib import Path
import subprocess
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
ARCHIVE = ROOT / ".deps/libsu-6.0.0.zip"
URL = "https://codeload.github.com/topjohnwu/libsu/zip/refs/tags/6.0.0"
REV = "8c3e80ffe466b89ff875471e542d77e6a1b480c5"
SOURCE_SHA256 = "1489355b3f6b027a2412d6f07eff35ded76d3abfbd08befbc862c996633b2c17"

def verified(data):
    files = {}
    digest = hashlib.sha256()
    with ZipFile(BytesIO(data)) as z:
        if z.comment != REV.encode():
            raise ValueError("Unexpected libsu revision")
        for member in sorted(z.namelist()):
            path = member.removeprefix("libsu-6.0.0/")
            if path != "LICENSE" and not (path.startswith(("core/src/main/java/", "service/src/main/java/",
                    "service/src/main/aidl/")) and path.endswith((".java", ".aidl"))):
                continue
            if path in files or ".." in Path(path).parts:
                raise ValueError("Unexpected libsu archive entry")
            content = z.read(member)
            digest.update(path.encode() + b"\0" + hashlib.sha256(content).digest())
            files[path] = content
    if digest.hexdigest() != SOURCE_SHA256:
        raise ValueError("Unexpected libsu sources")
    return files

def prepare():
    if ARCHIVE.is_file():
        verified(ARCHIVE.read_bytes())
        return
    data = subprocess.check_output(["curl", "--proto", "=https", "--fail", "--silent", "--show-error",
                                    "--max-time", "60", "--retry", "2", URL])
    verified(data)
    ARCHIVE.parent.mkdir(exist_ok=True)
    with ARCHIVE.open("xb") as out:
        out.write(data)

def extract(dest):
    if not ARCHIVE.is_file():
        raise SystemExit("Missing libsu sources. Run python3 -B tools/api_source.py first.")
    files = verified(ARCHIVE.read_bytes())
    if files.pop("LICENSE") != (ROOT / "third_party/libsu-LICENSE.txt").read_bytes():
        raise ValueError("Unexpected libsu license")
    for name,content in files.items():
        path = dest / name
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_bytes(content)
    return [dest / name for name in files]
