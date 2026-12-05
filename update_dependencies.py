#!/usr/bin/env python3
"""Update this project's version catalog, Android toolchain and Gradle distribution (Python 3.11+)."""

import argparse
import json
import os
import re
import subprocess
import sys
import tomllib
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent
CATALOG = ROOT / "gradle/libs.versions.toml"
WRAPPER = ROOT / "gradle/wrapper/gradle-wrapper.properties"
GOOGLE = "https://dl.google.com/dl/android/maven2"
CENTRAL = "https://repo.maven.apache.org/maven2"
PORTAL = "https://plugins.gradle.org/m2"
SDK_INDEX = "https://dl.google.com/android/repository/repository2-4.xml"
RELEASE = re.compile(r"[0-9]+(?:\.[0-9]+)*")


def download(url):
    request = urllib.request.Request(url, headers={"User-Agent": "Advance-Hearing-Dependency-Updater/1"})
    with urllib.request.urlopen(request, timeout=30) as response:
        return response.read()


def version_key(version):
    return tuple(map(int, version.split(".")))


def latest(versions, label):
    stable = [version for version in versions if RELEASE.fullmatch(version)]
    if not stable:
        raise ValueError(f"No stable version found for {label}")
    return max(stable, key=version_key)


def maven_versions(module):
    group, artifact = module.split(":")
    if group.startswith(("androidx.", "com.android.", "com.google.android.material", "com.google.oboe")):
        repos = [GOOGLE]
    else:
        repos = [CENTRAL, PORTAL] if artifact.endswith(".gradle.plugin") else [CENTRAL]
    path = f"{group.replace('.', '/')}/{artifact}/maven-metadata.xml"
    for repo in repos:
        try:
            root = ET.fromstring(download(f"{repo}/{path}"))
        except urllib.error.HTTPError as err:
            if err.code == 404:
                continue
            raise
        versions = {node.text for node in root.findall("versioning/versions/version") if node.text}
        if versions:
            return versions
    raise ValueError(f"Could not resolve {module}")


def catalog_releases(catalog):
    consumers = defaultdict(set)
    for lib in catalog["libraries"].values():
        if "version" in lib:  # Compose libraries without a version use the BOM.
            module = lib["module"] if "module" in lib else f"{lib['group']}:{lib['name']}"
            consumers[lib["version"]["ref"]].add(module)
    for plugin in catalog["plugins"].values():
        plugin_id = plugin["id"]
        consumers[plugin["version"]["ref"]].add(f"{plugin_id}:{plugin_id}.gradle.plugin")

    modules = sorted(set.union(*consumers.values()))
    with ThreadPoolExecutor(max_workers=8) as executor:
        versions = dict(zip(modules, executor.map(maven_versions, modules)))
    return {ref: latest(set.intersection(*(versions[m] for m in members)), ref)
            for ref, members in consumers.items()}


def android_releases(args, current):
    packages = ET.fromstring(download(SDK_INDEX)).findall("remotePackage")

    def select(prefix, installed, requested=None):
        choices = []
        published = set()
        for package in packages:
            path = package.get("path", "")
            if not path.startswith(prefix) or package.find("obsolete") is not None:
                continue
            version = path.removeprefix(prefix)
            published.add(version)
            if requested is not None and requested == version:
                return version
            channel = package.find("channelRef")
            if channel is None or channel.get("ref") == "channel-0":
                choices.append(version)
        if requested is not None:
            raise ValueError(f"Android package {prefix}{requested} is missing from the SDK index")
        # An explicitly selected preview (such as NDK r31 beta 1) can be newer
        # than the stable channel. Keep it until a newer stable package exists.
        if installed in published:
            choices.append(installed)
        return latest(choices, prefix)

    current_platform = current["androidApi"] + "." + current["androidApiMinor"]
    platform = select("platforms;android-", current_platform, args.sdk)
    major, _, minor = platform.partition(".")
    return {"androidApi": major, "androidApiMinor": minor or "0",
            "androidBuildTools": select("build-tools;", current["androidBuildTools"]),
            "ndk": select("ndk;", current["ndk"], args.ndk),
            "cmake": select("cmake;", current["cmake"], args.cmake)}


def updated_wrapper(original):
    metadata = json.loads(download("https://services.gradle.org/versions/current"))
    version = metadata["version"]
    if not RELEASE.fullmatch(version):
        raise ValueError(f"Unexpected Gradle release {version}")
    url = f"https://services.gradle.org/distributions/gradle-{version}-bin.zip"
    checksum = download(url + ".sha256").decode().strip()
    if not re.fullmatch(r"[0-9a-f]{64}", checksum):
        raise ValueError("Invalid Gradle distribution checksum")
    pattern = r"(?m)^distributionUrl=https\\?://services\.gradle\.org/distributions/gradle-([\d.]+)-bin\.zip$"
    match = re.search(pattern, original)
    if not match:
        raise ValueError("Expected an official Gradle binary distribution")
    print(f"Gradle {match[1]} -> {version}")
    content = re.sub(pattern, lambda _: "distributionUrl=" + url.replace(":", r"\:"), original)
    if re.search(r"(?m)^distributionSha256Sum=", content):
        content = re.sub(r"(?m)^distributionSha256Sum=.*$", "distributionSha256Sum=" + checksum, content)
    else:
        content = content.rstrip("\n") + "\ndistributionSha256Sum=" + checksum + "\n"
    return content


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dry-run", action="store_true", help="report changes without writing files")
    for name in ("sdk", "ndk", "cmake"):
        parser.add_argument("--" + name, help="select an exact published Android SDK package version")
    args = parser.parse_args()
    original = CATALOG.read_text()
    catalog = tomllib.loads(original)
    updates = catalog_releases(catalog) | android_releases(args, catalog["versions"])
    if set(updates) != set(catalog["versions"]):
        raise ValueError(f"Unmapped catalog keys: {set(catalog['versions']) ^ set(updates)}")

    content = original
    for ref, current in catalog["versions"].items():
        version = updates[ref]
        if version != current:
            print(f"{ref}: {current} -> {version}")
            pattern = rf'(?m)^({re.escape(ref)}\s*=\s*)"{re.escape(current)}"'
            content, count = re.subn(pattern, lambda m: f'{m[1]}"{version}"', content)
            if count != 1:
                raise ValueError(f"Expected one catalog definition for {ref}")

    changes = {CATALOG: content, WRAPPER: updated_wrapper(WRAPPER.read_text())}
    native_dir = ROOT / "app/src/main/cpp"
    for path in (native_dir / "CMakeLists.txt", native_dir / "tests/CMakeLists.txt"):
        source = path.read_text()
        changes[path] = re.sub(r"(?m)^cmake_minimum_required\(VERSION [\d.]+\)$",
                               f"cmake_minimum_required(VERSION {updates['cmake']})", source)
    native_command = [sys.executable, str(ROOT / "tools/update_native.py")]
    if args.dry_run:
        native_command.append("--dry-run")
    subprocess.run(native_command, check=True)
    for path, replacement in changes.items():
        if path.read_text() != replacement:
            print(f"{'Would update' if args.dry_run else 'Updating'} {path.relative_to(ROOT)}")
            if not args.dry_run:
                path.write_text(replacement)
    if not args.dry_run:
        # Run through the selected distribution to regenerate the JAR and launchers.
        launcher = [str(ROOT / "gradlew.bat")] if os.name == "nt" else ["sh", "gradlew"]
        subprocess.run([*launcher, "wrapper", "--console=plain"], cwd=ROOT, check=True)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, ET.ParseError, subprocess.CalledProcessError) as error:
        sys.exit(f"Update failed: {error}")
