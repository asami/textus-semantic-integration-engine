#!/usr/bin/env python3

import argparse
import json
import sys
import threading
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path


COMPONENT_DATASET_ID = (
    "urn:textus:sie:bok-components:bok-site-phase4-html-boundary"
)
DATASET_ID = "urn:textus:sie:phase4-html-site"
HTML_MARKER = "P4-33 explicit HTML indexing marker"
INDEX_PATH = (
    "/rest/v1/semantic-integration-engine/knowledge-store-admin/index-html-site"
)
INGEST_PATH = (
    "/rest/v1/semantic-integration-engine/knowledge-store-admin/"
    "ingest-bok-knowledge-source"
)
TERM_DATASET_ID = "urn:textus:sie:bok-terms:bok-site-phase4-html-boundary"


class _BoundaryHandler(BaseHTTPRequestHandler):
    request_counts = {
        "manifest": 0,
        "terms": 0,
        "site": 0,
        "html": 0,
    }

    def do_GET(self) -> None:
        endpoint = f"http://127.0.0.1:{self.server.server_address[1]}"
        if self.path == "/metadata/cncf/knowledge-source.json":
            self.request_counts["manifest"] += 1
            self._send_json(
                {
                    "schemaVersion": "cncf.knowledge-source.v1",
                    "kind": "bok-site",
                    "id": "phase4-html-boundary",
                    "label": "Phase 4 HTML Boundary",
                    "sourceRef": {
                        "kind": "bok-site",
                        "value": "phase4-html-boundary",
                        "uri": f"{endpoint}/",
                    },
                    "resources": [
                        {
                            "kind": "glossary-terms",
                            "href": "metadata/glossary/terms.json",
                            "mediaType": "application/json",
                        }
                    ],
                }
            )
        elif self.path == "/metadata/glossary/terms.json":
            self.request_counts["terms"] += 1
            self._send_json(
                {
                    "terms": [
                        {
                            "id": "architecture:runtime",
                            "slug": "runtime",
                            "title": "Runtime",
                            "source_path": "glossary/runtime.dox",
                            "public_path": "glossary/runtime.html",
                            "definition_html": "<p>Metadata-only runtime definition.</p>",
                        }
                    ]
                }
            )
        elif self.path == "/site.jsonld":
            self.request_counts["site"] += 1
            self._send_json(
                {"@graph": [{"@id": f"{endpoint}/glossary/runtime.html"}]}
            )
        elif self.path == "/glossary/runtime.html":
            self.request_counts["html"] += 1
            self._send(
                200,
                "text/html; charset=utf-8",
                (
                    "<html><head><title>Runtime</title></head>"
                    f"<body><main>{HTML_MARKER}</main></body></html>"
                ),
            )
        else:
            self._send(404, "text/plain; charset=utf-8", "missing")

    def log_message(self, format: str, *args: object) -> None:
        return

    def _send_json(self, data: dict) -> None:
        self._send(200, "application/json; charset=utf-8", json.dumps(data))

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
        raise RuntimeError(
            f"HTTP {error.code} from {request.full_url}: {detail}"
        ) from error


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


def _post_form_empty(baseurl: str, path: str, data: dict, timeout: float) -> None:
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=urllib.parse.urlencode(data).encode("utf-8"),
        headers={"Content-Type": "application/x-www-form-urlencoded"},
    )
    _request_bytes(request, timeout)


def _post_json(baseurl: str, path: str, data: dict, timeout: float) -> dict:
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=json.dumps(data).encode("utf-8"),
        headers={"Content-Type": "application/json"},
    )
    return _request_json(request, timeout)


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _provider_dataset_inventory(
    chromaurl: str,
    collection: str,
    datasetid: str,
    timeout: float,
) -> dict:
    return _post_json(
        chromaurl,
        f"/api/v1/collections/{collection}/datasets/inspect",
        {"datasetId": datasetid},
        timeout,
    )


def _remove_vector_dataset(
    chromaurl: str,
    collection: str,
    datasetid: str,
    timeout: float,
) -> dict:
    return _post_json(
        chromaurl,
        f"/api/v1/collections/{collection}/datasets/remove",
        {"datasetId": datasetid},
        timeout,
    )


def _remove_probe_datasets(
    chromaurl: str,
    collection: str,
    fusekiurl: str,
    timeout: float,
) -> None:
    for datasetid in (DATASET_ID, COMPONENT_DATASET_ID, TERM_DATASET_ID):
        _remove_vector_dataset(chromaurl, collection, datasetid, timeout)
    for datasetid in (COMPONENT_DATASET_ID, TERM_DATASET_ID):
        _post_form_empty(
            fusekiurl,
            "/update",
            {"update": f"DELETE WHERE {{ GRAPH <{datasetid}> {{ ?s ?p ?o . }} }}"},
            timeout,
        )


def _assert_probe_datasets_absent(
    chromaurl: str,
    collection: str,
    fusekiurl: str,
    timeout: float,
) -> None:
    for datasetid in (DATASET_ID, COMPONENT_DATASET_ID, TERM_DATASET_ID):
        inventory = _provider_dataset_inventory(
            chromaurl,
            collection,
            datasetid,
            timeout,
        )
        _require(
            inventory.get("recordCount") == 0,
            f"Probe Vector dataset was not removed: {datasetid}: {inventory}",
        )
    for datasetid in (COMPONENT_DATASET_ID, TERM_DATASET_ID):
        query = f"ASK {{ GRAPH <{datasetid}> {{ ?s ?p ?o . }} }}"
        response = _post_form(fusekiurl, "/query", {"query": query}, timeout)
        _require(
            response.get("boolean") is False,
            f"Probe RDF dataset was not removed: {datasetid}: {response}",
        )


def _run(
    baseurl: str,
    chromaurl: str,
    collection: str,
    fusekiurl: str,
    metadatasource: Path,
    timeout: float,
) -> None:
    _BoundaryHandler.request_counts = {
        "manifest": 0,
        "terms": 0,
        "site": 0,
        "html": 0,
    }
    server = ThreadingHTTPServer(("127.0.0.1", 0), _BoundaryHandler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    sourceurl = f"http://127.0.0.1:{server.server_address[1]}"
    metadatabaseuri = metadatasource.resolve().as_uri() + "/"

    try:
        _remove_probe_datasets(chromaurl, collection, fusekiurl, timeout)
        _assert_probe_datasets_absent(chromaurl, collection, fusekiurl, timeout)
        openapi = _get_json(baseurl, "/openapi.json", timeout)
        paths = openapi.get("paths", {})
        _require(INDEX_PATH in paths, f"Explicit HTML administration route is missing: {paths.keys()}")

        ingestion = _post_form(
            baseurl,
            INGEST_PATH,
            {
                "baseUri": metadatabaseuri,
                "registerKnowledgeSpace": "false",
                "includeKnowledgeFrame": "false",
            },
            timeout,
        )
        _require(ingestion.get("term_count") == 3, f"Metadata ingestion failed: {ingestion}")
        _require(
            ingestion.get("overall_provider_publication_state") == "complete",
            f"Provider metadata publication is incomplete: {ingestion}",
        )
        _require(
            _BoundaryHandler.request_counts["site"] == 0
            and _BoundaryHandler.request_counts["html"] == 0,
            f"Default metadata ingestion invoked HTML indexing: {_BoundaryHandler.request_counts}",
        )
        _require(
            _provider_dataset_inventory(
                chromaurl,
                collection,
                DATASET_ID,
                timeout,
            ).get("recordCount") == 0,
            "Default metadata ingestion created the explicit HTML dataset.",
        )

        indexed = _post_form(
            baseurl,
            INDEX_PATH,
            {
                "siteJsonldUrl": f"{sourceurl}/site.jsonld",
                "datasetId": DATASET_ID,
                "pageLimit": "5",
            },
            timeout,
        )
        _require(indexed.get("status") == "indexed", f"Explicit HTML indexing failed: {indexed}")
        _require(indexed.get("processed_count") == 1, f"Wrong HTML document count: {indexed}")
        _require(
            _BoundaryHandler.request_counts["site"] == 1
            and _BoundaryHandler.request_counts["html"] == 1,
            f"Explicit HTML command did not own page fetching: {_BoundaryHandler.request_counts}",
        )
        inventory = _provider_dataset_inventory(
            chromaurl,
            collection,
            DATASET_ID,
            timeout,
        )
        _require(
            inventory.get("recordCount") == 1,
            f"Explicit HTML dataset inventory is invalid: {inventory}",
        )

        print(
            "metadata_ingestion=complete html_fetches=0 "
            "explicit_html_indexing=indexed processed_count=1"
        )
    finally:
        try:
            _remove_probe_datasets(chromaurl, collection, fusekiurl, timeout)
            _assert_probe_datasets_absent(chromaurl, collection, fusekiurl, timeout)
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=timeout)


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Verify provider-mode BoK ingestion does not invoke HtmlIndexer."
    )
    parser.add_argument("--base-url", required=True)
    parser.add_argument("--chroma-url", default="http://127.0.0.1:8081")
    parser.add_argument("--collection", default="simplemodeling")
    parser.add_argument("--fuseki-url", default="http://127.0.0.1:9030/ds")
    parser.add_argument(
        "--metadata-source",
        type=Path,
        default=Path(__file__).resolve().parents[2] / "demo/knowledge-source",
    )
    parser.add_argument("--timeout-seconds", type=float, default=10.0)
    args = parser.parse_args()

    try:
        _require(
            (args.metadata_source / "metadata/cncf/knowledge-source.json").is_file(),
            f"BoK metadata source is missing its manifest: {args.metadata_source}",
        )
        _run(
            args.base_url.rstrip("/"),
            args.chroma_url.rstrip("/"),
            args.collection,
            args.fuseki_url.rstrip("/"),
            args.metadata_source,
            args.timeout_seconds,
        )
    except (AssertionError, RuntimeError, urllib.error.URLError, json.JSONDecodeError) as error:
        print(f"SIE_HTML_INDEX_BOUNDARY_FAILED: {error}", file=sys.stderr)
        return 1

    print("SIE_HTML_INDEX_BOUNDARY_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
