#!/usr/bin/env python3

import argparse
import hashlib
import json
import shutil
import sys
from pathlib import Path


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _prepare(classpathfile: Path, output: Path, containerroot: Path) -> int:
    _require(classpathfile.is_file(), f"Runtime classpath is missing: {classpathfile}")
    entries = [
        Path(item)
        for line in classpathfile.read_text().splitlines()
        if line.strip()
        for item in line.split(":")
        if item
    ]
    files = [entry for entry in entries if entry.is_file()]
    directories = [entry for entry in entries if entry.is_dir()]
    missing = [entry for entry in entries if not entry.exists()]
    _require(not missing, f"Runtime classpath contains missing entries: {missing}")
    _require(files, "Runtime classpath contains no files.")
    _require(
        any(entry.name.startswith("goldenport-cncf_3") for entry in files),
        "Runtime classpath contains no goldenport-cncf_3 artifact.",
    )
    _require(
        all("textus-semantic-integration-engine" in str(entry) for entry in directories),
        f"Unexpected runtime class directories cannot be omitted: {directories}",
    )

    libdir = output / "lib"
    classpathdir = output / "target/cncf.d"
    libdir.mkdir(parents=True, exist_ok=True)
    classpathdir.mkdir(parents=True, exist_ok=True)
    bundled = []
    for index, source in enumerate(files):
        destination = libdir / f"{index:03d}-{source.name}"
        shutil.copy2(source, destination)
        bundled.append(containerroot / "lib" / destination.name)
    (classpathdir / "runtime-classpath.txt").write_text(
        ":".join(str(entry) for entry in bundled) + "\n"
    )
    return len(bundled)


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _copy_bok_fixture(source: Path, output: Path) -> int:
    _require(source.is_dir(), f"BoK fixture source is not a directory: {source}")
    _require(not source.is_symlink(), f"BoK fixture source is a symbolic link: {source}")
    destination = output / "bok-fixture"
    _require(not destination.exists(), f"BoK fixture destination already exists: {destination}")
    destination.mkdir()
    entries: list[dict[str, str]] = []
    for sourcepath in sorted(source.rglob("*")):
        relativepath = sourcepath.relative_to(source)
        destinationpath = destination / relativepath
        _require(not sourcepath.is_symlink(), f"BoK fixture contains a symbolic link: {sourcepath}")
        if sourcepath.is_dir():
            destinationpath.mkdir()
        elif sourcepath.is_file():
            shutil.copy2(sourcepath, destinationpath)
            entries.append({"path": relativepath.as_posix(), "sha256": _sha256(destinationpath)})
        else:
            raise AssertionError(f"BoK fixture contains a special file: {sourcepath}")
    _require(entries, f"BoK fixture contains no regular files: {source}")
    entries.sort(key=lambda entry: entry["path"])
    (output / "bok-fixture-manifest.json").write_text(
        json.dumps({"entries": entries, "schemaVersion": 1}, separators=(",", ":")) + "\n"
    )
    return len(entries)


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Create a container-readable CNCF development runtime classpath."
    )
    parser.add_argument("--runtime-classpath", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--container-root", required=True, type=Path)
    parser.add_argument("--bok-fixture-source", type=Path)
    arguments = parser.parse_args()

    try:
        count = _prepare(
            arguments.runtime_classpath.resolve(),
            arguments.output.resolve(),
            arguments.container_root,
        )
        fixture_count = 0
        # Given an explicit BoK fixture source for a task-private prebuilt bundle.
        # When bundle preparation copies the fixture after its runtime JAR closure.
        # Then it writes a sealed fixture manifest beside the bundle children.
        if arguments.bok_fixture_source is not None:
            fixture_count = _copy_bok_fixture(
                arguments.bok_fixture_source.resolve(),
                arguments.output.resolve(),
            )
    except (AssertionError, OSError, shutil.Error) as error:
        print(f"SIE_RUNTIME_DEV_BUNDLE_FAILED: {error}", file=sys.stderr)
        return 1

    print(f"runtime_jars={count} bok_fixture_files={fixture_count} container_root={arguments.container_root}")
    print("SIE_RUNTIME_DEV_BUNDLE_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
