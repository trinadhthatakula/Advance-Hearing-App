#!/usr/bin/env python3
"""Refresh the Oboe, CPU-only whisper.cpp and RNNoise sources used by the Android build."""

import argparse
import hashlib
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import urllib.request
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[1]
NATIVE = ROOT / "app/src/main/cpp"
PATCHES = ROOT / "tools/patches"


def revision(repo, tag_prefix):
    remote = f"https://github.com/{repo}.git"
    if tag_prefix is None:
        line = subprocess.check_output(["git", "ls-remote", remote, "HEAD"], text=True)
        return "HEAD", line.split()[0]
    lines = subprocess.check_output(["git", "ls-remote", "--tags", remote], text=True)
    tags = {}
    for line in lines.splitlines():
        sha, ref = line.split()
        match = re.fullmatch(r"refs/tags/" + re.escape(tag_prefix) + r"(\d+(?:\.\d+)+)(\^\{\})?", ref)
        if match:
            # Annotated tags have a second, peeled commit reference.
            tags[match[1]] = sha
    version = max(tags, key=lambda v: tuple(map(int, v.split("."))))
    return tag_prefix + version, tags[version]


def fetch_archive(url, archive):
    with urllib.request.urlopen(url, timeout=90) as response, archive.open("wb") as out:
        shutil.copyfileobj(response, out)


def copy_archive(archive, destination, keep, strip_root=True):
    with tarfile.open(archive) as tar:
        for member in tar:
            if not member.isfile():
                continue
            path = PurePosixPath(member.name)
            if path.is_absolute() or ".." in path.parts:
                raise ValueError(f"Invalid archive path {path}")
            path = PurePosixPath(*path.parts[1:]) if strip_root else path
            if keep(path):
                target = destination / path
                target.parent.mkdir(parents=True, exist_ok=True)
                with tar.extractfile(member) as source, target.open("wb") as out:
                    shutil.copyfileobj(source, out)


def whisper_file(path):
    # Keep upstream's CMake targets and CPU backend. The app doesn't build the
    # example programs, training tools or optional GPU backends.
    return (str(path) in {"LICENSE", "AUTHORS", "CMakeLists.txt", "ggml/CMakeLists.txt"}
            or path.parts[0] in {"include", "cmake", "src"}
            or path.parts[:2] in {("ggml", "cmake"), ("ggml", "include")}
            or path.parent == PurePosixPath("ggml/src")
            or path.parts[:3] == ("ggml", "src", "ggml-cpu"))


def oboe_file(path):
    return (str(path) in {"CMakeLists.txt", "LICENSE", "MODULE_LICENSE_APACHE2", "NOTICE"}
            or path.parts[0] in {"src", "include"})


def rnnoise_file(path):
    sources = {"denoise.c", "rnn.c", "pitch.c", "kiss_fft.c", "celt_lpc.c", "nnet.c",
               "nnet_default.c", "parse_lpcnet_weights.c", "rnnoise_tables.c"}
    return (str(path) in {"COPYING", "model_version", "include/rnnoise.h"}
            or (path.parts[0] == "src" and (path.suffix == ".h" or path.name in sources)))


def model_data(stage, archive):
    digest = (stage / "model_version").read_text().strip()
    if not re.fullmatch(r"[0-9a-f]{64}", digest):
        raise ValueError("RNNoise release does not identify a SHA-256 model archive")
    fetch_archive(f"https://media.xiph.org/rnnoise/models/rnnoise_data-{digest}.tar.gz", archive)
    with archive.open("rb") as model:
        if hashlib.file_digest(model, "sha256").hexdigest() != digest:
            raise ValueError("RNNoise model checksum mismatch")
    files = {"src/rnnoise_data.c", "src/rnnoise_data.h", "src/rnnoise_data_little.h"}
    copy_archive(archive, stage, lambda p: str(p) in files, strip_root=False)
    if not all((stage / name).is_file() for name in files):
        raise ValueError("Incomplete RNNoise model archive")


def apply_vendor_patch(stage, patch):
    cmd = ["git", "apply", "--directory", stage.relative_to(ROOT).as_posix()]
    # A later upstream release may already include the complete fix.
    if subprocess.run([*cmd, "--reverse", "--check", str(patch)],
                      cwd=ROOT, capture_output=True).returncode == 0:
        return
    # Apply to the staged snapshot so a conflict leaves the current sources intact.
    subprocess.run([*cmd, str(patch)], cwd=ROOT, check=True)


def update(repo, dest, tag_prefix, keep, dry_run):
    tag, commit = revision(repo, tag_prefix)
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        raise ValueError(f"Invalid commit for {repo}")
    marker = f"https://github.com/{repo}\n{tag} {commit}\n"
    pin = dest / "UPSTREAM"
    print(f"{repo} {tag} {commit}", flush=True)
    if pin.exists() and pin.read_text() == marker:
        return
    if dry_run:
        print(f"Would refresh {dest.relative_to(NATIVE)}")
        return
    # A refresh replaces the vendor directory, including files removed upstream.
    # Preserve edits to that directory if someone is working on it locally.
    status = subprocess.check_output(
        ["git", "status", "--porcelain", "--untracked-files=all", "--", str(dest)],
        cwd=NATIVE, text=True,
    )
    if status:
        raise ValueError(f"Local changes in {dest}; commit or move them before refreshing")

    # Finish downloading and validating before touching the existing snapshot.
    with tempfile.TemporaryDirectory(dir=dest.parent) as tmp:
        work = Path(tmp)
        stage = work / "new"
        archive = work / "source.tar.gz"
        fetch_archive(f"https://codeload.github.com/{repo}/tar.gz/{commit}", archive)
        copy_archive(archive, stage, keep)
        if repo == "ggml-org/whisper.cpp":
            for name in ("LICENSE", "src/whisper.cpp", "ggml/src/ggml-cpu/CMakeLists.txt"):
                if not (stage / name).is_file():
                    raise ValueError(f"Missing whisper.cpp source {name}")
            apply_vendor_patch(stage, PATCHES / "whisper-ggml-index-arithmetic.patch")
        elif repo == "xiph/rnnoise":
            model_data(stage, work / "model.tar.gz")
            apply_vendor_patch(stage, PATCHES / "rnnoise-weight-sizes.patch")
        elif not all((stage / name).is_file() for name in
                     ("LICENSE", "CMakeLists.txt", "include/oboe/Oboe.h", "src/common/AudioStream.cpp")):
            raise ValueError("Incomplete Oboe source archive")
        (stage / "UPSTREAM").write_text(marker)
        backup = work / "previous"
        if dest.exists():
            dest.rename(backup)
        try:
            stage.rename(dest)
        except OSError:
            if backup.exists():
                backup.rename(dest)
            raise


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    try:
        update("google/oboe", NATIVE / "oboe", "", oboe_file, args.dry_run)
        update("ggml-org/whisper.cpp", NATIVE / "whisper", "v", whisper_file, args.dry_run)
        # The original app already uses post-v0.2 RNNoise fixes and its matching model.
        update("xiph/rnnoise", NATIVE / "enhance/rnnoise", None, rnnoise_file, args.dry_run)
    except (ValueError, OSError, subprocess.CalledProcessError, tarfile.TarError) as err:
        sys.exit(f"Native update failed: {err}")
