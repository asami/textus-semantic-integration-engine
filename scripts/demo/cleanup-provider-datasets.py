#!/usr/bin/env python3

import argparse
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request


def _request_bytes(request: urllib.request.Request, timeout: float) -> bytes:
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(
            f"HTTP {error.code} from {request.full_url}: {detail}"
        ) from error


def _post_json(baseurl: str, path: str, data: dict, timeout: float) -> dict:
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=json.dumps(data).encode("utf-8"),
        headers={"Content-Type": "application/json"},
    )
    return json.loads(_request_bytes(request, timeout))


def _post_form(
    baseurl: str,
    path: str,
    data: dict,
    timeout: float,
    accept: str | None = None,
) -> bytes:
    headers = {"Content-Type": "application/x-www-form-urlencoded"}
    if accept is not None:
        headers["Accept"] = accept
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=urllib.parse.urlencode(data).encode("utf-8"),
        headers=headers,
    )
    return _request_bytes(request, timeout)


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


def _cleanup(
    chromaurl: str,
    collection: str,
    fusekiurl: str,
    vectordatasetids: list[str],
    rdfdatasetids: list[str],
    timeout: float,
) -> None:
    for datasetid in vectordatasetids:
        _post_json(
            chromaurl,
            f"/api/v1/collections/{collection}/datasets/remove",
            {"datasetId": datasetid},
            timeout,
        )
    for datasetid in rdfdatasetids:
        _post_form(
            fusekiurl,
            "/update",
            {"update": f"DELETE WHERE {{ GRAPH <{datasetid}> {{ ?s ?p ?o . }} }}"},
            timeout,
        )

    for datasetid in vectordatasetids:
        result = _post_json(
            chromaurl,
            f"/api/v1/collections/{collection}/query",
            {
                "text": "provider dataset cleanup verification",
                "sourceId": datasetid,
                "limit": 1,
                "embedding": _embedding_contract(),
            },
            timeout,
        )
        _require(not result.get("results"), f"Vector dataset remains after cleanup: {datasetid}: {result}")
    for datasetid in rdfdatasetids:
        body = _post_form(
            fusekiurl,
            "/query",
            {"query": f"ASK {{ GRAPH <{datasetid}> {{ ?s ?p ?o . }} }}"},
            timeout,
            "application/sparql-results+json",
        )
        result = json.loads(body)
        _require(result.get("boolean") is False, f"RDF dataset remains after cleanup: {datasetid}: {result}")


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Remove source-owned SIE datasets and verify provider cleanup."
    )
    parser.add_argument("--chroma-url", default="http://127.0.0.1:8081")
    parser.add_argument("--collection", default="simplemodeling")
    parser.add_argument("--fuseki-url", default="http://127.0.0.1:9030/ds")
    parser.add_argument("--vector-dataset-id", action="append", default=[])
    parser.add_argument("--rdf-dataset-id", action="append", default=[])
    parser.add_argument("--timeout-seconds", type=float, default=10.0)
    arguments = parser.parse_args()

    try:
        _require(
            bool(arguments.vector_dataset_id or arguments.rdf_dataset_id),
            "At least one provider dataset id is required.",
        )
        _cleanup(
            arguments.chroma_url.rstrip("/"),
            arguments.collection,
            arguments.fuseki_url.rstrip("/"),
            arguments.vector_dataset_id,
            arguments.rdf_dataset_id,
            arguments.timeout_seconds,
        )
    except (AssertionError, RuntimeError, OSError, ValueError, json.JSONDecodeError) as error:
        print(f"SIE_PROVIDER_DATASET_CLEANUP_FAILED: {error}", file=sys.stderr)
        return 1

    print("SIE_PROVIDER_DATASET_CLEANUP_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
