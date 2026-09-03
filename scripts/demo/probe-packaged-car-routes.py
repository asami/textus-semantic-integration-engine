#!/usr/bin/env python3

import argparse
import json
import os
import sys
import urllib.error
import urllib.request


SIE_ROUTE = "semantic-integration-engine"
BOK_ROUTE = "bok"
# Documentation aliases and canonical OpenAPI component identities are intentionally distinct.
SIE_OPENAPI_COMPONENT_ROUTE = "org-simplemodeling-textus-semantic-integration-engine"
BOK_OPENAPI_COMPONENT_ROUTE = "org-simplemodeling-textus-bok"
EXPECTED_TOOLS = {
    "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.query",
    "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.explain",
    "org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.status",
    "org.simplemodeling.textus.Bok.BokRetrieval.searchTerms",
    "org.simplemodeling.textus.Bok.BokRetrieval.explainTerm",
    "org.simplemodeling.textus.Bok.BokRetrieval.searchComponentReferences",
    "org.simplemodeling.textus.Bok.BokRetrieval.getComponentReference",
    "org.simplemodeling.textus.Bok.BokRetrieval.searchSemanticKnowledge",
    "org.simplemodeling.textus.Bok.BokRetrieval.getSemanticManifest",
    "org.simplemodeling.textus.Bok.BokRetrieval.getSemanticResource",
    "org.simplemodeling.textus.Bok.BokRetrieval.getSemanticSection",
    "org.simplemodeling.textus.Bok.BokRetrieval.discoverSemanticKnowledge",
}
EXPECTED_SIE_OPENAPI_OPERATIONS = {
    "query",
    "explain",
    "status",
}
EXPECTED_BOK_OPENAPI_OPERATIONS = {
    "replace-knowledge-source",
    "search-terms",
    "explain-term",
    "search-component-references",
    "get-component-reference",
}


def _request_bytes(
    request: urllib.request.Request, timeout: float
) -> tuple[bytes, str]:
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.read(), response.headers.get_content_type()
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(
            f"HTTP {error.code} from {request.full_url}: {detail}"
        ) from error


def _get_text(baseurl: str, path: str, timeout: float) -> tuple[str, str]:
    body, contenttype = _request_bytes(
        urllib.request.Request(f"{baseurl}{path}"), timeout
    )
    return body.decode("utf-8"), contenttype


def _get_json(baseurl: str, path: str, timeout: float) -> tuple[dict, str]:
    body, contenttype = _request_bytes(
        urllib.request.Request(f"{baseurl}{path}"), timeout
    )
    return json.loads(body), contenttype


def _post_json(baseurl: str, path: str, data: dict, timeout: float) -> dict:
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=json.dumps(data).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            "MCP-Protocol-Version": "2025-11-25",
        },
    )
    body, contenttype = _request_bytes(request, timeout)
    _require(
        contenttype == "application/json",
        f"MCP route returned unexpected content type: {contenttype}",
    )
    return json.loads(body)


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _run(baseurl: str, timeout: float) -> None:
    helppath = f"/help/{BOK_ROUTE}"
    manualpath = f"/man/{BOK_ROUTE}"
    helpbody, helpcontenttype = _get_text(baseurl, helppath, timeout)
    _require(helpcontenttype == "text/html", f"Help content type is {helpcontenttype}.")
    _require(
        "Bok Specification" in helpbody,
        "Component Help does not identify Bok.",
    )
    for route in (manualpath, "/openapi.json", "/mcp"):
        _require(
            f'href="{route}"' in helpbody,
            f"Component Help does not link to canonical route {route}.",
        )

    manualbody, manualcontenttype = _get_text(baseurl, manualpath, timeout)
    _require(
        manualcontenttype == "text/html",
        f"Manual content type is {manualcontenttype}.",
    )
    _require(
        "Bok Documents" in manualbody,
        "Component Manual does not identify Bok.",
    )
    _require(
        f'href="{helppath}"' in manualbody,
        "Component Manual does not link to canonical Help.",
    )
    for route in ("/openapi.json", "/mcp"):
        _require(
            f'href="{route}"' in manualbody,
            f"Component Manual does not link to canonical route {route}.",
        )

    expectedpaths = {
        f"/rest/v1/{SIE_OPENAPI_COMPONENT_ROUTE}/semantic-retrieval/{operation}"
        for operation in EXPECTED_SIE_OPENAPI_OPERATIONS
    } | {
        f"/rest/v1/{BOK_OPENAPI_COMPONENT_ROUTE}/bok-retrieval/{operation}"
        for operation in EXPECTED_BOK_OPENAPI_OPERATIONS
    }
    openapi, openapicontenttype = _get_json(baseurl, "/openapi.json", timeout)
    paths = openapi.get("paths", {})
    _require(
        openapicontenttype == "application/json",
        f"OpenAPI content type is {openapicontenttype}.",
    )
    _require(openapi.get("openapi") == "3.0.0", f"Unexpected OpenAPI version: {openapi}")
    for path in expectedpaths:
        _require(path in paths, f"OpenAPI omits {path}.")
        _require("POST" in {method.upper() for method in paths[path]}, f"OpenAPI omits POST {path}.")

    listed = _post_json(
        baseurl,
        "/mcp",
        {"jsonrpc": "2.0", "id": "packaged-routes", "method": "tools/list", "params": {}},
        timeout,
    )
    _require("error" not in listed, f"MCP tools/list failed: {listed}")
    tools = listed.get("result", {}).get("tools", [])
    toolnames = {tool.get("name") for tool in tools}
    componenttools = {
        name
        for name in toolnames
        if name and not name.startswith("org.goldenport.cncf.Tool.")
    }
    platformtools = toolnames - componenttools
    _require(componenttools == EXPECTED_TOOLS, f"Unexpected component MCP tools: {componenttools}")
    _require(
        all(name and name.startswith("org.goldenport.cncf.Tool.") for name in platformtools),
        f"Unexpected platform MCP tools: {platformtools}",
    )
    _require(
        all(isinstance(tool.get("inputSchema"), dict) for tool in tools),
        f"MCP tools do not expose JSON input schemas: {tools}",
    )

    print(f"help={helppath} manual={manualpath} openapi_operations={len(expectedpaths)}")
    print(f"mcp=/mcp protocol=json-rpc component_tools={len(componenttools)} visibility=read-only")
    print("SIE_PACKAGED_CAR_ROUTES_OK")


def main() -> int:
    defaultport = os.environ.get("TEXTUS_SIE_CNCF_PORT", "18006")
    parser = argparse.ArgumentParser(
        description="Verify canonical documentation and MCP routes for a packaged BoK/SIE SAR."
    )
    parser.add_argument(
        "--base-url",
        default=os.environ.get("CNCF_HTTP_BASEURL", f"http://127.0.0.1:{defaultport}"),
    )
    parser.add_argument(
        "--timeout",
        type=float,
        default=float(os.environ.get("SIE_DEMO_TIMEOUT_SECONDS", "10")),
    )
    arguments = parser.parse_args()

    try:
        _run(arguments.base_url.rstrip("/"), arguments.timeout)
        return 0
    except (AssertionError, json.JSONDecodeError, OSError, RuntimeError, ValueError) as error:
        print(f"SIE_PACKAGED_CAR_ROUTES_FAILED: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
