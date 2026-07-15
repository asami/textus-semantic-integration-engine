#!/usr/bin/env python3

"""Exercise the P5-43 provider migration path without adopting legacy state."""

import argparse
import json
import sys
import threading
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse


INITIALIZE_FUSEKI_PATH = (
    "/rest/v1/semantic-integration-engine/knowledge-store-admin/initialize-fuseki"
)
INITIALIZE_CHROMA_PATH = (
    "/rest/v1/semantic-integration-engine/knowledge-store-admin/initialize-chroma"
)
DRY_RUN_DATASET_PREFIX = "urn:textus:sie:dry-run:"
SOURCE_ID = "phase5-migration-dry-run"


class _SourceHandler(BaseHTTPRequestHandler):
    request_counts = {"site": 0, "ontology": 0}

    def do_GET(self) -> None:
        if self.path == "/site.jsonld":
            self.request_counts["site"] += 1
            self._send(
                200,
                "application/ld+json; charset=utf-8",
                json.dumps(
                    {
                        "@context": {
                            "rdfs": "http://www.w3.org/2000/01/rdf-schema#",
                            "label": "rdfs:label",
                        },
                        "@id": "urn:textus:sie:dry-run:source",
                        "@type": "https://www.simplemodeling.org/ontology/Component",
                        "label": "P5-43 migration dry run",
                    }
                ),
            )
        elif self.path == "/ontology.ttl":
            self.request_counts["ontology"] += 1
            self._send(
                200,
                "text/turtle; charset=utf-8",
                "@prefix ex: <https://example.test/> .\nex:dry-run ex:label \"P5-43\" .\n",
            )
        else:
            self._send(404, "text/plain; charset=utf-8", "missing")

    def log_message(self, format: str, *args: object) -> None:
        return

    def _send(self, status: int, contenttype: str, body: str) -> None:
        encoded = body.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", contenttype)
        self.send_header("Content-Length", str(len(encoded)))
        self.end_headers()
        self.wfile.write(encoded)


def _request_bytes(request: urllib.request.Request, timeout: float) -> bytes:
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {error.code} from {request.full_url}: {detail}") from error


def _request_json(request: urllib.request.Request, timeout: float) -> dict:
    return json.loads(_request_bytes(request, timeout))


def _get_json(baseurl: str, path: str, timeout: float) -> dict:
    return _request_json(urllib.request.Request(f"{baseurl}{path}"), timeout)


def _post_form(baseurl: str, path: str, data: dict, timeout: float) -> dict:
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=urllib.parse.urlencode(data).encode("utf-8"),
        headers={
            "Accept": "application/json, application/sparql-results+json",
            "Content-Type": "application/x-www-form-urlencoded",
        },
    )
    return _request_json(request, timeout)


def _post_json(baseurl: str, path: str, data: dict, timeout: float) -> dict:
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=json.dumps(data).encode("utf-8"),
        headers={"Content-Type": "application/json"},
    )
    return _request_json(request, timeout)


def _post_form_empty(baseurl: str, path: str, data: dict, timeout: float) -> None:
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=urllib.parse.urlencode(data).encode("utf-8"),
        headers={"Content-Type": "application/x-www-form-urlencoded"},
    )
    _request_bytes(request, timeout)


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _validate_endpoint(value: str, label: str) -> str:
    parsed = urlparse(value)
    _require(parsed.scheme in {"http", "https"}, f"{label} must be an HTTP(S) endpoint")
    _require(bool(parsed.hostname), f"{label} must include a host")
    _require(
        not (parsed.username or parsed.password or parsed.query or parsed.fragment),
        f"{label} must not contain credentials, query, or fragment data",
    )
    return value.rstrip("/")


def _validate_dataset_id(value: str) -> str:
    _require(
        value.startswith(DRY_RUN_DATASET_PREFIX) and len(value) > len(DRY_RUN_DATASET_PREFIX),
        f"Dry-run dataset ID must start with {DRY_RUN_DATASET_PREFIX}",
    )
    return value


def _assert_job_result(response: dict, datasetid: str, minimumcount: int) -> None:
    status = str(response.get("status", ""))
    processed = response.get("processed_count")
    _require("replaced" in status, f"Administration command did not replace its target: {response}")
    _require(f"datasetId={datasetid}" in status, f"Administration result omitted dataset identity: {response}")
    _require(isinstance(processed, int) and processed >= minimumcount, f"Wrong processed count: {response}")


def _provider_urls(fusekiendpoint: str, fusekidataset: str, chromaendpoint: str) -> tuple[str, str]:
    return f"{fusekiendpoint}/{fusekidataset}", chromaendpoint


def _remove_owned_state(
    fusekiurl: str,
    chromaurl: str,
    collection: str,
    datasetid: str,
    timeout: float,
) -> None:
    _post_json(
        chromaurl,
        f"/api/v1/collections/{collection}/datasets/remove",
        {"datasetId": datasetid},
        timeout,
    )
    _post_form_empty(
        fusekiurl,
        "/update",
        {"update": f"DELETE WHERE {{ GRAPH <{datasetid}> {{ ?s ?p ?o . }} }}"},
        timeout,
    )


def _assert_owned_state_absent(
    fusekiurl: str,
    chromaurl: str,
    collection: str,
    datasetid: str,
    timeout: float,
) -> None:
    inventory = _post_json(
        chromaurl,
        f"/api/v1/collections/{collection}/datasets/inspect",
        {"datasetId": datasetid},
        timeout,
    )
    _require(
        inventory.get("recordCount") == 0 and not inventory.get("documentIds"),
        f"Dry-run Vector dataset remains after cleanup: {inventory}",
    )
    response = _post_form(
        fusekiurl,
        "/query",
        {"query": f"ASK {{ GRAPH <{datasetid}> {{ ?s ?p ?o . }} }}"},
        timeout,
    )
    _require(response.get("boolean") is False, f"Dry-run RDF graph remains after cleanup: {response}")


def _assert_owned_state_present(
    fusekiurl: str,
    chromaurl: str,
    collection: str,
    datasetid: str,
    timeout: float,
) -> None:
    inventory = _post_json(
        chromaurl,
        f"/api/v1/collections/{collection}/datasets/inspect",
        {"datasetId": datasetid},
        timeout,
    )
    _require(
        inventory.get("documentIds") == [SOURCE_ID] and inventory.get("recordCount") == 1,
        f"Dry-run Vector inventory is not exact: {inventory}",
    )
    response = _post_form(
        fusekiurl,
        "/query",
        {"query": f"ASK {{ GRAPH <{datasetid}> {{ ?s ?p ?o . }} }}"},
        timeout,
    )
    _require(response.get("boolean") is True, f"Dry-run RDF graph is absent: {response}")


def _run(
    baseurl: str,
    fusekiendpoint: str,
    fusekidataset: str,
    chromaendpoint: str,
    collection: str,
    datasetid: str,
    timeout: float,
) -> None:
    fusekiurl, chromaurl = _provider_urls(fusekiendpoint, fusekidataset, chromaendpoint)
    _SourceHandler.request_counts = {"site": 0, "ontology": 0}
    server = ThreadingHTTPServer(("127.0.0.1", 0), _SourceHandler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    sourceurl = f"http://127.0.0.1:{server.server_address[1]}"

    try:
        openapi = _get_json(baseurl, "/openapi.json", timeout)
        paths = openapi.get("paths", {})
        _require(INITIALIZE_FUSEKI_PATH in paths, "Fuseki administration route is missing")
        _require(INITIALIZE_CHROMA_PATH in paths, "Chroma administration route is missing")

        _remove_owned_state(fusekiurl, chromaurl, collection, datasetid, timeout)
        _assert_owned_state_absent(fusekiurl, chromaurl, collection, datasetid, timeout)

        fuseki = _post_form(
            baseurl,
            INITIALIZE_FUSEKI_PATH,
            {
                "endpoint": fusekiendpoint,
                "dataset": fusekidataset,
                "datasetId": datasetid,
                "siteJsonldUrl": f"{sourceurl}/site.jsonld",
                "ontologyPaths": f"{sourceurl}/ontology.ttl",
                "skipIfNotEmpty": "false",
            },
            timeout,
        )
        _assert_job_result(fuseki, datasetid, 1)

        chroma = _post_form(
            baseurl,
            INITIALIZE_CHROMA_PATH,
            {
                "endpoint": chromaendpoint,
                "collection": collection,
                "datasetId": datasetid,
                "sourceKind": SOURCE_ID,
                "sourceUrl": f"{sourceurl}/site.jsonld",
            },
            timeout,
        )
        _assert_job_result(chroma, datasetid, 1)
        _require(
            _SourceHandler.request_counts == {"site": 2, "ontology": 1},
            f"Unexpected canonical-source access: {_SourceHandler.request_counts}",
        )
        _assert_owned_state_present(fusekiurl, chromaurl, collection, datasetid, timeout)
    finally:
        try:
            _remove_owned_state(fusekiurl, chromaurl, collection, datasetid, timeout)
            _assert_owned_state_absent(fusekiurl, chromaurl, collection, datasetid, timeout)
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=timeout)


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Run an owned P5-43 Fuseki/Chroma migration dry run through SIE administration routes."
    )
    parser.add_argument("--base-url", required=True)
    parser.add_argument("--fuseki-endpoint", default="http://127.0.0.1:9030")
    parser.add_argument("--fuseki-dataset", default="ds")
    parser.add_argument("--chroma-endpoint", default="http://127.0.0.1:8081")
    parser.add_argument("--collection", default="simplemodeling-v2-dry-run")
    parser.add_argument("--dataset-id", default="urn:textus:sie:dry-run:ks14")
    parser.add_argument("--timeout-seconds", type=float, default=10.0)
    args = parser.parse_args()

    try:
        baseurl = _validate_endpoint(args.base_url, "SIE base URL")
        fusekiendpoint = _validate_endpoint(args.fuseki_endpoint, "Fuseki endpoint")
        chromaendpoint = _validate_endpoint(args.chroma_endpoint, "Chroma endpoint")
        _require(args.fuseki_dataset.strip(), "Fuseki dataset must not be empty")
        _require(args.collection.strip(), "Chroma collection must not be empty")
        _require(args.timeout_seconds > 0, "Timeout must be positive")
        datasetid = _validate_dataset_id(args.dataset_id)
        _run(
            baseurl,
            fusekiendpoint,
            args.fuseki_dataset.strip(),
            chromaendpoint,
            args.collection.strip(),
            datasetid,
            args.timeout_seconds,
        )
    except (AssertionError, RuntimeError, OSError, ValueError, json.JSONDecodeError, urllib.error.URLError) as error:
        print(f"SIE_PROVIDER_MIGRATION_DRY_RUN_FAILED: {error}", file=sys.stderr)
        return 1

    print("SIE_PROVIDER_MIGRATION_DRY_RUN_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
