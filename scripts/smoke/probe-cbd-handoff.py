#!/usr/bin/env python3

import argparse
import json
import urllib.error
import urllib.request


EXPECTED_TOOLS = {
    "CbdSupport.CbdRetrieval.searchComponents",
    "CbdSupport.CbdRetrieval.getComponent",
    "CbdSupport.CbdRetrieval.getUsage",
    "CbdSupport.CbdRetrieval.resolveDependencies",
    "CbdSupport.CbdRetrieval.listCatalogs",
    "CbdSupport.CbdRetrieval.status",
}

OPTIONAL_REVIEW_TOOLS = {
    "CbdSupport.CbdRetrieval.getReviewRun",
    "CbdSupport.CbdRetrieval.getReviewReport",
    "CbdSupport.CbdRetrieval.getReviewSummary",
    "CbdSupport.CbdRetrieval.getReviewViews",
    "CbdSupport.CbdRetrieval.listReviewFindings",
    "CbdSupport.CbdRetrieval.listReviewAssurances",
}


def _request(baseurl: str, payload: dict, timeout: float) -> dict:
    request = urllib.request.Request(
        f"{baseurl}/mcp",
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {error.code} from {request.full_url}: {detail}") from error


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _call(baseurl: str, requestid: str, name: str, arguments: dict, timeout: float) -> dict:
    envelope = _request(
        baseurl,
        {
            "jsonrpc": "2.0",
            "id": requestid,
            "method": "tools/call",
            "params": {"name": name, "arguments": arguments},
        },
        timeout,
    )
    _require("error" not in envelope, f"CBD MCP call failed: {envelope}")
    content = envelope.get("result", {}).get("content", [])
    _require(len(content) == 1, f"Unexpected CBD MCP content: {envelope}")
    return json.loads(content[0]["text"])


def _run(baseurl: str, timeout: float) -> None:
    listed = _request(
        baseurl,
        {"jsonrpc": "2.0", "id": "tools", "method": "tools/list", "params": {}},
        timeout,
    )
    toolnames = {x.get("name") for x in listed.get("result", {}).get("tools", [])}
    _require(EXPECTED_TOOLS <= toolnames, f"Required CBD MCP tools are missing: {toolnames}")
    _require(toolnames <= EXPECTED_TOOLS | OPTIONAL_REVIEW_TOOLS,
             f"Unexpected CBD MCP tools: {toolnames}")

    search = _call(
        baseurl,
        "search",
        "CbdSupport.CbdRetrieval.searchComponents",
        {
            "requirement": "nict-knowledgehub",
            "kind": "car",
            "sourceId": "knowledgehub",
            "limit": 10,
        },
        timeout,
    )
    _require(search.get("status") == "matched", f"CBD search did not match the actual CAR: {search}")
    results = search.get("results", [])
    references = [x.get("reference", {}) for x in results]
    _require(any(x.get("name") == "nict-knowledgehub" for x in references), f"CBD CAR reference is missing: {search}")

    usage = _call(
        baseurl,
        "usage",
        "CbdSupport.CbdRetrieval.getUsage",
        {
            "name": "nict-knowledgehub",
            "kind": "car",
            "version": "0.1.0-smoke",
            "catalogId": "knowledgehub",
            "intent": "search knowledge",
        },
        timeout,
    )
    _require(usage.get("status") == "matched", f"CBD usage handoff failed: {usage}")
    _require(usage.get("reference", {}).get("name") == "nict-knowledgehub", f"CBD selected the wrong component: {usage}")
    _require(usage.get("references"), f"CBD usage response has no evidence references: {usage}")
    print("handoff=nict-knowledgehub:car@0.1.0-smoke")
    print("CBD_ACTUAL_HANDOFF_SMOKE_OK")


def main() -> None:
    parser = argparse.ArgumentParser(description="Verify the actual SIE-to-CBD component handoff.")
    parser.add_argument("--base-url", default="http://127.0.0.1:19534")
    parser.add_argument("--timeout", default=30.0, type=float)
    args = parser.parse_args()
    _run(args.base_url.rstrip("/"), args.timeout)


if __name__ == "__main__":
    main()
