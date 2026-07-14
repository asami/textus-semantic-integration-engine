#!/usr/bin/env python3

import argparse
import shutil
import sys
from pathlib import Path


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _prepare(classpathfile: Path, output: Path, containerroot: Path) -> int:
    _require(classpathfile.is_file(), f"Runtime classpath is missing: {classpathfile}")
    entries = [Path(item) for item in classpathfile.read_text().strip().split(":") if item]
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


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Create a container-readable CNCF development runtime classpath."
    )
    parser.add_argument("--runtime-classpath", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--container-root", required=True, type=Path)
    arguments = parser.parse_args()

    try:
        count = _prepare(
            arguments.runtime_classpath.resolve(),
            arguments.output.resolve(),
            arguments.container_root,
        )
    except (AssertionError, OSError, shutil.Error) as error:
        print(f"SIE_RUNTIME_DEV_BUNDLE_FAILED: {error}", file=sys.stderr)
        return 1

    print(f"runtime_jars={count} container_root={arguments.container_root}")
    print("SIE_RUNTIME_DEV_BUNDLE_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
