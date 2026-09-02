#!/usr/bin/env python3

"""Prepare the sealed task-private Coursier cache for Scraper's jsoup runtime dependency."""

import argparse
import hashlib
import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path


COORDINATE = "org.jsoup:jsoup:1.18.1"
MANIFEST_NAME = "component-dependency-cache.json"


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def _within(root: Path, candidate: Path) -> bool:
    return candidate == root or root in candidate.parents


def _prepare(output: Path) -> None:
    _require(output.is_absolute(), "--output must be an absolute task-private path")
    _require(not output.exists(), f"--output must not already exist: {output}")
    _require(output.parent.is_dir(), f"--output parent is missing: {output.parent}")
    _require(shutil.which("cs") is not None, "Coursier cs is required to prepare the dependency cache")

    with tempfile.TemporaryDirectory(prefix=".component-dependency-cache.", dir=output.parent) as stage_name:
        stage = Path(stage_name)
        cache = stage / "cache"
        completed = subprocess.run(
            ["cs", "fetch", "--cache", str(cache), "--classpath", COORDINATE],
            check=True,
            capture_output=True,
            text=True,
        )
        offline_completed = subprocess.run(
            [
                "cs",
                "fetch",
                "--mode",
                "offline",
                "--cache",
                str(cache),
                "--classpath",
                COORDINATE,
            ],
            check=True,
            capture_output=True,
            text=True,
        )
        classpath = [Path(value) for value in offline_completed.stdout.strip().split(":") if value]
        _require(len(classpath) == 1, "Coursier must resolve exactly one jsoup runtime JAR")

        canonical_cache = cache.resolve(strict=True)
        canonical_paths = [path.resolve(strict=True) for path in classpath]
        for path in canonical_paths:
            _require(_within(canonical_cache, path), "Resolved jsoup JAR escapes the task-private cache")
            _require(path.is_file(), "Resolved jsoup classpath entry is not a regular file")
            _require(path.name == "jsoup-1.18.1.jar", "Resolved classpath entry is not jsoup 1.18.1")

        canonical_stage = stage.resolve(strict=True)
        cache_files: list[Path] = []
        for path in cache.rglob("*"):
            _require(not path.is_symlink(), "Coursier cache must not contain symbolic links")
            if path.is_dir():
                continue
            _require(path.is_file(), "Coursier cache must contain only regular files and directories")
            canonical_path = path.resolve(strict=True)
            _require(_within(canonical_cache, canonical_path), "Coursier cache file escapes the task-private cache")
            cache_files.append(canonical_path)
        cache_files.sort(key=lambda path: str(path.relative_to(canonical_stage)))
        entries = [
            {
                "path": str(path.relative_to(canonical_stage)),
                "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
            }
            for path in cache_files
        ]
        entry_paths = {entry["path"] for entry in entries}
        for path in canonical_paths:
            _require(
                str(path.relative_to(canonical_stage)) in entry_paths,
                "Resolved jsoup JAR is missing from the component dependency cache manifest",
            )
        manifest = {
            "coordinates": [COORDINATE],
            "entries": entries,
            "schemaVersion": 1,
        }
        (stage / MANIFEST_NAME).write_text(
            json.dumps(manifest, sort_keys=True, separators=(",", ":")) + "\n"
        )
        stage.rename(output)


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Prepare a task-private offline Coursier cache for Scraper jsoup."
    )
    parser.add_argument("--output", required=True, type=Path)
    arguments = parser.parse_args()
    try:
        _prepare(arguments.output)
    except subprocess.CalledProcessError as error:
        diagnostic = (error.stderr or error.stdout or "").strip()
        suffix = f": {diagnostic}" if diagnostic else ""
        print(f"COMPONENT_DEPENDENCY_CACHE_PREPARATION_FAILED: {error}{suffix}", file=sys.stderr)
        return 1
    except (OSError, ValueError) as error:
        print(f"COMPONENT_DEPENDENCY_CACHE_PREPARATION_FAILED: {error}", file=sys.stderr)
        return 1
    print(
        f"component_dependency_cache={arguments.output} coordinate={COORDINATE} "
        f"manifest={MANIFEST_NAME}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
