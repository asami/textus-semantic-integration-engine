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
    currentnode = mapping
    for key in path:
        _require(isinstance(currentnode, dict) and key in currentnode, f"Missing project metadata: {'.'.join(path)}")
        currentnode = currentnode[key]
    return currentnode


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


def _model_operation_signatures(metadata: dict) -> set[tuple[str, str, str, str, str]]:
    services = metadata.get("surface", {}).get("component", {}).get("services", [])
    _require(isinstance(services, list), "CML model metadata services must be a list")
    signatures = []
    for service in services:
        servicename = service.get("name")
        operations = service.get("operations", [])
        _require(isinstance(operations, list), f"CML model metadata operations must be a list: {service}")
        for operation in operations:
            signatures.append(
                (
                    servicename,
                    operation.get("name"),
                    operation.get("operationType"),
                    operation.get("inputType"),
                    operation.get("outputType"),
                )
            )
    _require(signatures, "CML model metadata contains no operation signatures")
    _require(all(all(signature) for signature in signatures), f"Incomplete CML operation signature: {signatures}")
    _require(len(signatures) == len(set(signatures)), f"Duplicate CML operation signatures: {signatures}")
    return set(signatures)


def _abi_operation_signatures(abi: dict) -> set[tuple[str, str, str, str, str]]:
    operations = abi.get("abi", {}).get("exports", {}).get("operations", [])
    _require(isinstance(operations, list) and operations, "CAR ABI contains no operation signatures")
    signatures = [
        (
            operation.get("service"),
            operation.get("name"),
            operation.get("kind"),
            operation.get("input"),
            operation.get("output"),
        )
        for operation in operations
    ]
    _require(all(all(signature) for signature in signatures), f"Incomplete CAR ABI operation signature: {signatures}")
    _require(len(signatures) == len(set(signatures)), f"Duplicate CAR ABI operation signatures: {signatures}")
    return set(signatures)


def _field_contracts(fields: object, owner: str) -> tuple[tuple[str, str, str, bool], ...]:
    _require(isinstance(fields, list) and fields, f"{owner} contains no field contracts")
    contracts = []
    for field in fields:
        _require(isinstance(field, dict), f"{owner} field must be an object: {field}")
        required = field.get("required")
        _require(isinstance(required, bool), f"{owner} field required flag must be boolean: {field}")
        contract = (
            field.get("name"),
            field.get("type"),
            field.get("multiplicity"),
            required,
        )
        _require(all(contract[:3]), f"Incomplete {owner} field contract: {field}")
        contracts.append(contract)
    _require(len(contracts) == len(set(contracts)), f"Duplicate {owner} field contracts: {contracts}")
    return tuple(contracts)


def _model_type_contracts(metadata: dict) -> dict[str, tuple[str, tuple[tuple[str, str, str, bool], ...]]]:
    elements = metadata.get("modelElements", [])
    _require(isinstance(elements, list) and elements, "CML model metadata contains no model type contracts")
    contracts = {}
    for element in elements:
        _require(isinstance(element, dict), f"CML model element must be an object: {element}")
        name = element.get("name")
        kind = element.get("kind")
        _require(name and kind, f"Incomplete CML model type identity: {element}")
        _require(name not in contracts, f"Duplicate CML model type: {name}")
        contracts[name] = (kind, _field_contracts(element.get("fields"), f"CML type '{name}'"))
    return contracts


def _abi_type_contracts(abi: dict) -> dict[str, tuple[str, tuple[tuple[str, str, str, bool], ...]]]:
    exports = abi.get("abi", {}).get("exports", {})
    types = exports.get("types", [])
    entities = exports.get("entities", [])
    _require(isinstance(types, list), "CAR ABI types must be a list")
    _require(isinstance(entities, list), "CAR ABI entities must be a list")
    contracts = {}
    for item, defaultkind in [(item, None) for item in types] + [(item, "entity") for item in entities]:
        _require(isinstance(item, dict), f"CAR ABI type must be an object: {item}")
        name = item.get("name")
        kind = item.get("kind") or defaultkind
        _require(name and kind, f"Incomplete CAR ABI type identity: {item}")
        _require(name not in contracts, f"Duplicate CAR ABI type: {name}")
        contracts[name] = (kind, _field_contracts(item.get("fields"), f"CAR ABI type '{name}'"))
    _require(contracts, "CAR ABI contains no model type contracts")
    return contracts


def _dependency_contracts(values: object, owner: str) -> set[tuple[str, str]]:
    _require(isinstance(values, list), f"{owner} dependencies must be a list")
    contracts = []
    for dependency in values:
        _require(isinstance(dependency, dict), f"{owner} dependency must be an object: {dependency}")
        contract = (dependency.get("name"), dependency.get("abiRange"))
        _require(all(contract), f"Incomplete {owner} dependency contract: {dependency}")
        contracts.append(contract)
    _require(len(contracts) == len(set(contracts)), f"Duplicate {owner} dependency contracts: {contracts}")
    return set(contracts)


def _service_names(values: object, owner: str) -> set[str]:
    _require(isinstance(values, list) and values, f"{owner} contains no services")
    names = []
    for service in values:
        _require(isinstance(service, dict) and service.get("name"), f"Incomplete {owner} service: {service}")
        names.append(service["name"])
    _require(len(names) == len(set(names)), f"Duplicate {owner} services: {names}")
    return set(names)


def _verify_car(projectdata: dict, projectroot: Path) -> tuple[Path, int, int, int, int, int]:
    project = _required(projectdata, "project")
    name = _required(project, "name")
    component = _required(project, "component")
    componentname = _required(component, "name")
    componentclass = _required(component, "className")
    version = _required(component, "version")
    scalapackage = _required(project, "scalaPackage")
    metadata = _required(projectdata, "packaging", "car", "manifest_metadata")

    carpath = projectroot / "target" / f"{name}-{version}.car"
    modelmetadatapath = projectroot / "target" / "cozy" / "model-metadata.json"
    abisidecarpath = projectroot / "target" / "cozy" / "abi-manifest.json"
    _require(carpath.is_file(), f"CAR archive is missing: {carpath}")
    _require(modelmetadatapath.is_file(), f"CML model metadata is missing: {modelmetadatapath}")
    _require(abisidecarpath.is_file(), f"ABI sidecar is missing: {abisidecarpath}")
    modelmetadata = json.loads(modelmetadatapath.read_text())
    _require(
        modelmetadata.get("schema") == "cozy.cml.model-metadata.v1",
        f"Unexpected CML model metadata schema: {modelmetadata}",
    )
    abisidecarbytes = abisidecarpath.read_bytes()
    with zipfile.ZipFile(carpath) as car:
        entries = set(car.namelist())
        _require(REQUIRED_CAR_ENTRIES <= entries, f"CAR entries are missing: {REQUIRED_CAR_ENTRIES - entries}")
        descriptor = json.loads(car.read("component-descriptor.json"))
        abibytes = car.read("abi-manifest.json")
        abi = json.loads(abibytes)
        mainjarbytes = car.read("component/main.jar")

    _require(abibytes == abisidecarbytes, "CAR ABI differs from target/cozy/abi-manifest.json")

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
    modelservices = _service_names(
        modelmetadata.get("surface", {}).get("component", {}).get("services", []),
        "CML model metadata",
    )
    abiservices = _service_names(abi.get("abi", {}).get("exports", {}).get("services", []), "CAR ABI")
    _require(abiservices == modelservices, f"ABI services differ from CML metadata: {abiservices ^ modelservices}")
    modeloperations = _model_operation_signatures(modelmetadata)
    abioperations = _abi_operation_signatures(abi)
    _require(abioperations == modeloperations, f"ABI operation signatures differ from CML metadata: {abioperations ^ modeloperations}")
    modeltypes = _model_type_contracts(modelmetadata)
    abitypes = _abi_type_contracts(abi)
    _require(abitypes == modeltypes, f"ABI type contracts differ from CML metadata: {set(abitypes) ^ set(modeltypes)}")
    referencedtypes = {signature[3] for signature in abioperations} | {signature[4] for signature in abioperations}
    _require(referencedtypes <= set(abitypes), f"ABI operations reference undeclared types: {referencedtypes - set(abitypes)}")
    projectdependencies = _dependency_contracts(
        _required(projectdata, "packaging", "car", "abi", "dependencies"),
        "project.yaml ABI",
    )
    abidependencies = _dependency_contracts(abi.get("abi", {}).get("dependencies", []), "CAR ABI")
    _require(abidependencies == projectdependencies, f"CAR ABI dependencies differ from project.yaml: {abidependencies ^ projectdependencies}")

    _require(len(mainjarbytes) > 0, "component/main.jar is empty")
    with zipfile.ZipFile(io.BytesIO(mainjarbytes)) as mainjar:
        mainentries = set(mainjar.namelist())
    packagepath = scalapackage.replace(".", "/")
    generatedcomponent = f"{packagepath}/{componentclass}Component$.class"
    handwrittenfactory = f"{packagepath}/impl/ComponentFactory.class"
    _require(generatedcomponent in mainentries, f"Generated component class is missing: {generatedcomponent}")
    _require(handwrittenfactory in mainentries, f"Handwritten factory class is missing: {handwrittenfactory}")
    fieldcount = sum(len(contract[1]) for contract in abitypes.values())
    return carpath, len(mainentries), len(abiservices), len(abioperations), len(abitypes), fieldcount


def _run(projectroot: Path, projectjson: Path, classpathfile: Path) -> None:
    projectdata = json.loads(projectjson.read_text())
    carpath, mainentries, abiservices, abioperations, abitypes, abifields = _verify_car(projectdata, projectroot)
    cncfbuild, minimum, scalaversion = _verify_runtime(projectdata, classpathfile)
    tested = _required(projectdata, "packaging", "car", "runtime", "cncf", "tested")

    print(
        f"car={carpath} descriptor=ok abi=byte-equivalent "
        f"abi_services={abiservices} abi_operations={abioperations} "
        f"abi_types={abitypes} abi_fields={abifields} main_jar_entries={mainentries}"
    )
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
