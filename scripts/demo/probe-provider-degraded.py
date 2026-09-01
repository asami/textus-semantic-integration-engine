#!/usr/bin/env python3

import argparse
import json
import sys
import urllib.error
import urllib.request


STATUS_TOOL = "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.status"


def _request_json(request: urllib.request.Request, timeout: float) -> dict:
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(
            f"HTTP {error.code} from {request.full_url}: {detail}"
        ) from error


def _get_json(baseurl: str, path: str, timeout: float) -> dict:
    return _request_json(urllib.request.Request(f"{baseurl}{path}"), timeout)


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


def _status(baseurl: str, requestid: str, timeout: float) -> dict:
    envelope = _post_json(
        baseurl,
        "/mcp",
        {
            "jsonrpc": "2.0",
            "id": requestid,
            "method": "tools/call",
            "params": {
                "name": STATUS_TOOL,
                "arguments": {"detail": "summary"},
            },
        },
        timeout,
    )
    _require("error" not in envelope, f"MCP {requestid} failed: {envelope}")
    content = envelope.get("result", {}).get("content", [])
    _require(
        len(content) == 1,
        f"MCP {requestid} returned unexpected content: {envelope}",
    )
    text = content[0].get("text")
    _require(
        isinstance(text, str),
        f"MCP {requestid} returned no text payload: {envelope}",
    )
    return json.loads(text)


def _assert_degraded(status: dict) -> None:
    detail = str(status.get("detail", "")).lower()
    _require(status.get("overall") == "degraded", f"Runtime is not degraded: {status}")
    _require(status.get("graph") == "fuseki", f"Wrong RDF provider: {status}")
    _require(status.get("vector") == "chroma", f"Wrong Vector provider: {status}")
    _require("rdf=fuseki:unavailable" in detail, f"Fuseki failure is not observable: {status}")
    _require("vector=chroma:ready" in detail, f"Chroma readiness is not observable: {status}")


def _run(baseurl: str, timeout: float) -> None:
    first = _status(baseurl, "degraded-first", timeout)
    _assert_degraded(first)

    openapi = _get_json(baseurl, "/openapi.json", timeout)
    _require(bool(openapi.get("openapi")), f"OpenAPI route is unavailable: {openapi}")

    second = _status(baseurl, "degraded-second", timeout)
    _assert_degraded(second)
    _require(first == second, f"Degraded status changed between calls: {first} != {second}")

    print(
        "provider_status=degraded graph=fuseki:unavailable "
        "vector=chroma:ready runtime=responsive"
    )


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Verify typed SIE degraded status while one provider is unavailable."
    )
    parser.add_argument("--base-url", required=True)
    parser.add_argument("--timeout-seconds", type=float, default=10.0)
    args = parser.parse_args()

    try:
        _run(args.base_url.rstrip("/"), args.timeout_seconds)
    except (AssertionError, RuntimeError, urllib.error.URLError, json.JSONDecodeError) as error:
        print(f"SIE_PROVIDER_DEGRADED_FAILED: {error}", file=sys.stderr)
        return 1

    print("SIE_PROVIDER_DEGRADED_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
