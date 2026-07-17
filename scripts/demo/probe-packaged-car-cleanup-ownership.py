#!/usr/bin/env python3

import json
import os
import socket
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path


COLLECTION = "simplemodeling"
DATASET_ID = "urn:textus:sie:bok-components:bok-site-knowledgehub"
MARKER = "P4-41 early failure provider ownership marker"


def _request_bytes(request: urllib.request.Request, timeout: float = 10.0) -> bytes:
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(
            f"HTTP {error.code} from {request.full_url}: {detail}"
        ) from error


def _post_json(baseurl: str, path: str, data: dict) -> dict:
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=json.dumps(data).encode("utf-8"),
        headers={"Content-Type": "application/json"},
    )
    return json.loads(_request_bytes(request))


def _post_form(baseurl: str, path: str, data: dict, accept: str | None = None) -> bytes:
    headers = {"Content-Type": "application/x-www-form-urlencoded"}
    if accept is not None:
        headers["Accept"] = accept
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=urllib.parse.urlencode(data).encode("utf-8"),
        headers=headers,
    )
    return _request_bytes(request)


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _embedding_contract() -> dict:
    return {
        "protocolVersion": os.getenv(
            "TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION", "textus.sie.embedding.v1"
        ),
        "model": os.getenv(
            "TEXTUS_SIE_EMBEDDING_MODEL", "deterministic-sha256-v1"
        ),
        "dimensions": int(os.getenv("TEXTUS_SIE_EMBEDDING_DIMENSIONS", "128")),
        "requestBatchSize": int(
            os.getenv("TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE", "128")
        ),
        "timeoutSeconds": int(
            os.getenv("TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS", "30")
        ),
    }


def _replace_sentinel() -> None:
    result = _post_json(
        "http://127.0.0.1:8081",
        f"/api/v1/collections/{COLLECTION}/datasets/replace",
        {
            "datasetId": DATASET_ID,
            "documents": [
                {
                    "documentId": "p4-41-cleanup-ownership",
                    "content": MARKER,
                    "metadata": "kind=phase4-ownership-probe",
                }
            ],
            "embedding": _embedding_contract(),
        },
    )
    _require(result.get("recordCount") == 1, f"Vector sentinel was not written: {result}")
    _post_form(
        "http://127.0.0.1:9030/ds",
        "/update",
        {
            "update": (
                f"INSERT DATA {{ GRAPH <{DATASET_ID}> {{ "
                f"<urn:textus:sie:phase4:ownership> <urn:textus:sie:marker> {json.dumps(MARKER)} . "
                "} }"
            )
        },
    )


def _sentinel_present() -> bool:
    vector = _post_json(
        "http://127.0.0.1:8081",
        f"/api/v1/collections/{COLLECTION}/query",
        {
            "text": MARKER,
            "sourceId": DATASET_ID,
            "limit": 1,
            "embedding": _embedding_contract(),
        },
    )
    query = f"ASK {{ GRAPH <{DATASET_ID}> {{ ?s <urn:textus:sie:marker> {json.dumps(MARKER)} . }} }}"
    rdf = json.loads(
        _post_form(
            "http://127.0.0.1:9030/ds",
            "/query",
            {"query": query},
            "application/sparql-results+json",
        )
    )
    return bool(vector.get("results")) and rdf.get("boolean") is True


def _remove_sentinel() -> None:
    _post_json(
        "http://127.0.0.1:8081",
        f"/api/v1/collections/{COLLECTION}/datasets/remove",
        {"datasetId": DATASET_ID},
    )
    _post_form(
        "http://127.0.0.1:9030/ds",
        "/update",
        {"update": f"DELETE WHERE {{ GRAPH <{DATASET_ID}> {{ ?s ?p ?o . }} }}"},
    )


def _run(projectroot: Path) -> None:
    lifecycle = projectroot / "docker/ks-14/scripts/run-packaged-car-mcp-demo.sh"
    _require(lifecycle.is_file(), f"Packaged-CAR lifecycle is missing: {lifecycle}")
    listener = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    listener.bind(("127.0.0.1", 0))
    listener.listen(1)
    port = listener.getsockname()[1]
    try:
        _replace_sentinel()
        _require(_sentinel_present(), "Provider sentinel is absent before the early-failure probe.")
        environment = os.environ.copy()
        environment["TEXTUS_SIE_CNCF_PORT"] = str(port)
        completed = subprocess.run(
            [str(lifecycle)],
            cwd=projectroot,
            env=environment,
            capture_output=True,
            text=True,
            timeout=30,
            check=False,
        )
        output = completed.stdout + completed.stderr
        _require(completed.returncode != 0, f"Occupied-port lifecycle unexpectedly succeeded: {output}")
        _require("already in use" in output, f"Lifecycle did not reject the occupied port: {output}")
        _require("SIE_PACKAGED_CAR_MCP_OK" not in output, f"Failure emitted a success marker: {output}")
        _require(_sentinel_present(), "Early lifecycle failure removed unowned provider state.")
    finally:
        listener.close()
        _remove_sentinel()
    _require(not _sentinel_present(), "Ownership probe sentinel remains after probe cleanup.")


def main() -> int:
    projectroot = Path(__file__).resolve().parents[2]
    try:
        _run(projectroot)
    except (
        AssertionError,
        json.JSONDecodeError,
        OSError,
        RuntimeError,
        subprocess.SubprocessError,
    ) as error:
        print(f"SIE_PACKAGED_CAR_CLEANUP_OWNERSHIP_FAILED: {error}", file=sys.stderr)
        return 1

    print("early_failure=occupied-port provider_state=preserved cleanup=complete")
    print("SIE_PACKAGED_CAR_CLEANUP_OWNERSHIP_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
