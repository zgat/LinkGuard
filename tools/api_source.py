# SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
"""Pinned public Shevery client sources. No Gradle plugins or upstream build scripts run."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
REV = "f70b3ff0a7e83b98fb10578a1dc7f50121a4ff07"
ORIGIN = "https://github.com/HmnDev-Tech/Shevery-API.git"
SOURCE_SHA256 = "947f498294067071de778cbf78ab6a25dd25545bcf3ca5a1148f8870a61f2c78"
CACHE = ROOT / ".deps" / "shevery-api"
API = Path(os.environ.get("SHEVERY_API", CACHE)).resolve()


def verified_files(base):
    files = [base / "LICENSE"]
    for module in ("aidl", "shared", "api", "provider"):
        folder = base / module / "src/main"
        files.extend(p for p in folder.rglob("*") if p.suffix in (".java", ".aidl"))
    digest = hashlib.sha256()
    for path in sorted(files):
        if path.is_symlink() or not path.is_file() or not path.resolve().is_relative_to(base.resolve()):
            raise ValueError(f"Missing or unexpected API file: {path.name}")
        name = path.relative_to(base).as_posix().encode("utf-8")
        digest.update(name + b"\0" + hashlib.sha256(path.read_bytes()).digest())
    if digest.hexdigest() != SOURCE_SHA256:
        raise ValueError(f"Unexpected Shevery API sources. Expected {REV}.")
    return files


def prepare():
    if API.exists():
        verified_files(API)
        return
    if API != CACHE.resolve():
        raise SystemExit("SHEVERY_API does not point to a checkout. Unset it to fetch the pinned sources.")
    CACHE.parent.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=CACHE.parent) as tmp:
        checkout = Path(tmp) / "checkout"
        subprocess.run(["git", "init", "-q", checkout], check=True)
        git = ["git", "-C", str(checkout), "-c", "core.autocrlf=false"]
        subprocess.run([*git, "fetch", "--quiet", "--no-tags", "--depth=1", ORIGIN, REV], check=True)
        subprocess.run([*git, "checkout", "--quiet", "--detach", REV], check=True)
        verified = verified_files(checkout)
        tree = Path(tmp) / "client"
        for source in verified:
            destination = tree / source.relative_to(checkout)
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, destination)
        verified_files(tree)
        tree.rename(CACHE)


if __name__ == "__main__":
    import libsu_source
    prepare()
    print("Verified Shevery API", REV)
    libsu_source.prepare()
    print("Verified libsu", libsu_source.REV)
