#!/usr/bin/env python3

import argparse
import io
import json
import re
import sys
import zipfile
from pathlib import Path


REQUIRED_CAR_ENTRIES = {
    "abi-manifest.json",
    "component-descriptor.json",
    "component/main.jar",
}


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _required(mapping: dict, *path: str):
    value = mapping
    for key in path:
        _require(isinstance(value, dict) and key in value, f"Missing project metadata: {'.'.join(path)}")
        value = value[key]
    return value


def _dependency_version(dependencies: list, prefix: str) -> str:
    matches = [item[len(prefix) :] for item in dependencies if item.startswith(prefix)]
    _require(len(matches) == 1, f"Expected one {prefix} dependency: {dependencies}")
    _require(bool(matches[0]), f"Dependency version is empty: {prefix}")
    return matches[0]


def _parse_version(
    version: str,
) -> tuple[tuple[int, ...], tuple[tuple[int, int | str], ...] | None]:
    withoutbuild = version.strip().split("+", 1)[0]
    parts = withoutbuild.split("-", 1)
    coreparts = parts[0].split(".")
    _require(
        bool(coreparts) and all(part.isdigit() for part in coreparts),
        f"Unsupported runtime version: {version}",
    )
    core = tuple(int(part) for part in coreparts)
    if len(parts) == 1:
        return core, None

    identifiers = re.findall(r"[A-Za-z]+|[0-9]+", parts[1])
    _require(bool(identifiers), f"Unsupported runtime version: {version}")
    prerelease = tuple(
        (0, int(identifier)) if identifier.isdigit() else (1, identifier.lower())
        for identifier in identifiers
    )
    return core, prerelease


def _compare_versions(lhs: str, rhs: str) -> int:
    leftcore, leftprerelease = _parse_version(lhs)
    rightcore, rightprerelease = _parse_version(rhs)
    size = max(len(leftcore), len(rightcore))
    paddedleft = leftcore + (0,) * (size - len(leftcore))
    paddedright = rightcore + (0,) * (size - len(rightcore))
    if paddedleft != paddedright:
        return 1 if paddedleft > paddedright else -1
    if leftprerelease is None and rightprerelease is None:
        return 0
    if leftprerelease is None:
        return 1
    if rightprerelease is None:
        return -1
    if leftprerelease == rightprerelease:
        return 0
    return 1 if leftprerelease > rightprerelease else -1


def _is_excluded(version: str, excluded: list[str]) -> bool:
    return any(_compare_versions(version, candidate) == 0 for candidate in excluded)


def _artifact_versions(classpath: list[Path], module: str) -> set[str]:
    versions = set()
    filenamepattern = re.compile(rf"^{re.escape(module)}-(\d.+)\.jar$")
    for entry in classpath:
        parts = entry.parts
        for index, part in enumerate(parts[:-1]):
            if part == module and index + 1 < len(parts):
                candidate = parts[index + 1]
                if re.match(r"^\d", candidate):
                    versions.add(candidate)
        filenamematch = filenamepattern.match(entry.name)
        if filenamematch:
            versions.add(filenamematch.group(1))
    return versions


def _verify_runtime(projectdata: dict, classpathfile: Path) -> tuple[str, str, str]:
    build = _required(projectdata, "build")
    compiledependencies = _required(build, "dependencies", "compile")
    _require(isinstance(compiledependencies, list), "build.dependencies.compile must be a list")
    cncfbuild = _dependency_version(
        compiledependencies,
        "org.goldenport::goldenport-cncf:",
    )
    scalaversion = _required(build, "scalaVersion")

    cncfcontract = _required(projectdata, "packaging", "car", "runtime", "cncf")
    minimum = _required(cncfcontract, "minimum")
    excluded = _required(cncfcontract, "excluded")
    tested = _required(cncfcontract, "tested")
    _require(isinstance(excluded, list), "packaging.car.runtime.cncf.excluded must be a list")
    _require(isinstance(tested, list) and tested, "packaging.car.runtime.cncf.tested must be a non-empty list")
    _require(len(tested) == len(set(tested)), f"Duplicate CNCF tested versions: {tested}")
    invalidtested = [
        version
        for version in tested
        if _compare_versions(version, minimum) < 0 or _is_excluded(version, excluded)
    ]
    _require(not invalidtested, f"Invalid CNCF tested versions: {invalidtested}")
    _require(_compare_versions(cncfbuild, minimum) >= 0, f"CNCF build {cncfbuild} is below minimum {minimum}")
    _require(not _is_excluded(cncfbuild, excluded), f"CNCF build version is excluded: {cncfbuild}")
    _require(cncfbuild in tested, f"CNCF build version is not recorded as tested: {cncfbuild}")

    _require(classpathfile.is_file(), f"Runtime classpath is missing: {classpathfile}")
    classpath = [Path(item) for item in classpathfile.read_text().strip().split(":") if item]
    _require(classpath, f"Runtime classpath is empty: {classpathfile}")
    missingpaths = [str(item) for item in classpath if not item.exists()]
    _require(not missingpaths, f"Runtime classpath contains missing entries: {missingpaths}")

    cncfversions = _artifact_versions(classpath, "goldenport-cncf_3")
    _require(cncfversions == {cncfbuild}, f"Resolved CNCF versions do not match project.yaml: {cncfversions} != {cncfbuild}")
    scalaversions = _artifact_versions(classpath, "scala3-library_3")
    _require(scalaversions == {scalaversion}, f"Resolved Scala versions do not match project.yaml: {scalaversions} != {scalaversion}")
    return cncfbuild, minimum, scalaversion


def _verify_car(projectdata: dict, projectroot: Path) -> tuple[Path, int]:
    project = _required(projectdata, "project")
    name = _required(project, "name")
    component = _required(project, "component")
    componentname = _required(component, "name")
    componentclass = _required(component, "className")
    version = _required(component, "version")
    scalapackage = _required(project, "scalaPackage")
    metadata = _required(projectdata, "packaging", "car", "manifest_metadata")

    carpath = projectroot / "target" / f"{name}-{version}.car"
    _require(carpath.is_file(), f"CAR archive is missing: {carpath}")
    with zipfile.ZipFile(carpath) as car:
        entries = set(car.namelist())
        _require(REQUIRED_CAR_ENTRIES <= entries, f"CAR entries are missing: {REQUIRED_CAR_ENTRIES - entries}")
        descriptor = json.loads(car.read("component-descriptor.json"))
        abi = json.loads(car.read("abi-manifest.json"))
        mainjarbytes = car.read("component/main.jar")

    expecteddescriptor = {
        "name": name,
        "component": componentname,
        "version": version,
        "boundedContext": _required(metadata, "boundedContext"),
        "domain": _required(metadata, "domain"),
    }
    for key, expected in expecteddescriptor.items():
        _require(descriptor.get(key) == expected, f"Descriptor {key} mismatch: {descriptor.get(key)} != {expected}")

    _require(abi.get("format") == "cozy.car.abi-manifest.v1", f"Unexpected ABI format: {abi}")
    _require(abi.get("abi", {}).get("version") == 1, f"Unexpected ABI version: {abi}")
    _require(abi.get("car") == {"name": name, "version": version}, f"ABI CAR identity mismatch: {abi}")
    exportedcomponents = abi.get("abi", {}).get("exports", {}).get("components", [])
    _require({"name": componentname} in exportedcomponents, f"ABI component export is missing: {exportedcomponents}")

    _require(len(mainjarbytes) > 0, "component/main.jar is empty")
    with zipfile.ZipFile(io.BytesIO(mainjarbytes)) as mainjar:
        mainentries = set(mainjar.namelist())
    packagepath = scalapackage.replace(".", "/")
    generatedcomponent = f"{packagepath}/{componentclass}Component$.class"
    handwrittenfactory = f"{packagepath}/impl/ComponentFactory.class"
    _require(generatedcomponent in mainentries, f"Generated component class is missing: {generatedcomponent}")
    _require(handwrittenfactory in mainentries, f"Handwritten factory class is missing: {handwrittenfactory}")
    return carpath, len(mainentries)


def _run(projectroot: Path, projectjson: Path, classpathfile: Path) -> None:
    projectdata = json.loads(projectjson.read_text())
    carpath, mainentries = _verify_car(projectdata, projectroot)
    cncfbuild, minimum, scalaversion = _verify_runtime(projectdata, classpathfile)
    tested = _required(projectdata, "packaging", "car", "runtime", "cncf", "tested")

    print(f"car={carpath} descriptor=ok abi=ok main_jar_entries={mainentries}")
    print(
        f"runtime=cncf:{cncfbuild} minimum:{minimum} "
        f"tested:{','.join(tested)} scala:{scalaversion} classpath=matched"
    )


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Verify SIE CAR structure and project/runtime metadata agreement."
    )
    parser.add_argument("--project-root", required=True, type=Path)
    parser.add_argument("--project-json", required=True, type=Path)
    parser.add_argument("--runtime-classpath", required=True, type=Path)
    args = parser.parse_args()

    try:
        _run(
            args.project_root.resolve(),
            args.project_json.resolve(),
            args.runtime_classpath.resolve(),
        )
    except (AssertionError, json.JSONDecodeError, OSError, zipfile.BadZipFile) as error:
        print(f"SIE_CAR_RUNTIME_VERIFY_FAILED: {error}", file=sys.stderr)
        return 1

    print("SIE_CAR_RUNTIME_CONTENT_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
