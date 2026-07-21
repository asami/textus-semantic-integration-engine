#!/usr/bin/env python3

import argparse
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path


EXPECTED_TOOLS = (
    "SemanticIntegrationEngine.SemanticRetrieval.query",
    "SemanticIntegrationEngine.SemanticRetrieval.explain",
    "SemanticIntegrationEngine.SemanticRetrieval.status",
    "SemanticIntegrationEngine.SemanticRetrieval.searchTerms",
    "SemanticIntegrationEngine.SemanticRetrieval.explainTerm",
    "SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences",
    "SemanticIntegrationEngine.SemanticRetrieval.getComponentReference",
)


def _request_json(request: urllib.request.Request, timeout: float) -> dict:
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(
            f"HTTP {error.code} from {request.full_url}: {detail}"
        ) from error


def _post_form(baseurl: str, path: str, data: dict, timeout: float) -> dict:
    body = urllib.parse.urlencode(data).encode("utf-8")
    request = urllib.request.Request(
        f"{baseurl}{path}",
        data=body,
        headers={"Content-Type": "application/x-www-form-urlencoded"},
    )
    return _request_json(request, timeout)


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


def _mcp_call(
    baseurl: str, requestid: str, name: str, arguments: dict, timeout: float
) -> dict:
    envelope = _post_json(
        baseurl,
        "/mcp",
        {
            "jsonrpc": "2.0",
            "id": requestid,
            "method": "tools/call",
            "params": {"name": name, "arguments": arguments},
        },
        timeout,
    )
    _require("error" not in envelope, f"MCP {requestid} failed: {envelope}")
    content = envelope.get("result", {}).get("content", [])
    _require(len(content) == 1, f"MCP {requestid} returned unexpected content: {envelope}")
    text = content[0].get("text")
    _require(isinstance(text, str), f"MCP {requestid} returned no text payload: {envelope}")
    return json.loads(text)


def _evidence_present(result: dict) -> bool:
    evidenceuri = result.get("evidence_uri")
    return isinstance(evidenceuri, str) and bool(evidenceuri)


def _run(
    baseurl: str,
    knowledgesource: Path,
    sourcebaseuri: str | None,
    timeout: float,
) -> None:
    manifest = knowledgesource / "metadata/cncf/knowledge-source.json"
    _require(manifest.is_file(), f"KnowledgeSource manifest is missing: {manifest}")
    ingestionbaseuri = sourcebaseuri or knowledgesource.resolve().as_uri() + "/"
    _require(ingestionbaseuri.endswith("/"), f"Source base URI must end with '/': {ingestionbaseuri}")

    ingestion = _post_form(
        baseurl,
        "/rest/v1/semantic-integration-engine/knowledge-store-admin/ingest-bok-knowledge-source",
        {
            "baseUri": ingestionbaseuri,
            "registerKnowledgeSpace": "true",
            "includeKnowledgeFrame": "false",
        },
        timeout,
    )
    _require(ingestion.get("knowledge_space_state") == "ready", f"Ingestion is not ready: {ingestion}")
    _require(ingestion.get("term_count") == 3, f"Expected three terms: {ingestion}")
    _require(ingestion.get("component_count") == 2, f"Expected two components: {ingestion}")
    _require(
        ingestion.get("overall_provider_publication_state") == "complete",
        f"Provider publication is incomplete: {ingestion}",
    )

    listed = _post_json(
        baseurl,
        "/mcp",
        {"jsonrpc": "2.0", "id": "tools", "method": "tools/list", "params": {}},
        timeout,
    )
    tools = listed.get("result", {}).get("tools", [])
    toolnames = tuple(tool.get("name") for tool in tools)
    _require(
        len(toolnames) == len(EXPECTED_TOOLS) and set(toolnames) == set(EXPECTED_TOOLS),
        f"Unexpected public MCP tools: {toolnames}",
    )

    exact = _mcp_call(
        baseurl,
        "exact",
        "SemanticIntegrationEngine.SemanticRetrieval.searchTerms",
        {"query": "Execution Runtime"},
        timeout,
    )
    exactresults = exact.get("results", [])
    _require(exact.get("status") == "matched", f"Exact result is not matched: {exact}")
    _require(len(exactresults) == 1, f"Exact result count is unstable: {exact}")
    _require(exactresults[0].get("id") == "architecture:runtime", f"Wrong exact term: {exact}")
    _require(exactresults[0].get("match_kind") == "exact", f"Wrong exact classification: {exact}")
    _require(_evidence_present(exactresults[0]), f"Exact result has no evidence: {exact}")

    candidate = _mcp_call(
        baseurl,
        "candidate",
        "SemanticIntegrationEngine.SemanticRetrieval.searchTerms",
        {"query": "Runtime Article"},
        timeout,
    )
    candidateresults = candidate.get("results", [])
    _require(candidate.get("status") == "matched", f"Candidate result is not matched: {candidate}")
    runtimecandidates = [
        result for result in candidateresults if result.get("id") == "architecture:runtime"
    ]
    _require(len(runtimecandidates) == 1, f"Runtime candidate is missing or duplicated: {candidate}")
    runtimecandidate = runtimecandidates[0]
    _require(
        runtimecandidate.get("match_kind") == "candidate",
        f"Wrong candidate classification: {candidate}",
    )
    _require(bool(runtimecandidate.get("rationale")), f"Candidate result has no rationale: {candidate}")
    _require(_evidence_present(runtimecandidate), f"Candidate result has no evidence: {candidate}")

    ambiguity = _mcp_call(
        baseurl,
        "ambiguity",
        "SemanticIntegrationEngine.SemanticRetrieval.explainTerm",
        {"term": "Platform"},
        timeout,
    )
    ambiguityresults = ambiguity.get("results", [])
    ambiguityids = {result.get("id") for result in ambiguityresults}
    _require(ambiguity.get("status") == "ambiguous", f"Ambiguity is not explicit: {ambiguity}")
    _require(
        ambiguityids == {"architecture:platform-a", "architecture:platform-b"},
        f"Ambiguous candidates are unstable: {ambiguity}",
    )
    _require(
        all(result.get("match_kind") == "exact" for result in ambiguityresults),
        f"Ambiguous aliases are not exact matches: {ambiguity}",
    )
    _require(
        all(_evidence_present(result) for result in ambiguityresults),
        f"Ambiguous results have no evidence: {ambiguity}",
    )

    missing = _mcp_call(
        baseurl,
        "missing",
        "SemanticIntegrationEngine.SemanticRetrieval.explainTerm",
        {"term": "Missing Platform"},
        timeout,
    )
    _require(missing.get("status") == "no-match", f"No-match is not explicit: {missing}")
    _require(not missing.get("results"), f"No-match fabricated results: {missing}")

    carsearch = _mcp_call(
        baseurl,
        "car-search",
        "SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences",
        {"query": "signup", "kind": "car"},
        timeout,
    )
    carresults = carsearch.get("results", [])
    _require(carsearch.get("status") == "matched", f"CAR search is not matched: {carsearch}")
    _require(len(carresults) == 1, f"CAR search result count is unstable: {carsearch}")
    _require(carresults[0].get("match_kind") == "exact", f"CAR match is not exact: {carsearch}")
    _require(bool(carresults[0].get("rationale")), f"CAR match has no rationale: {carsearch}")
    carreference = carresults[0].get("reference", {})
    _require(carreference.get("name") == "textus-account", f"Wrong CAR identity: {carsearch}")
    _require(carreference.get("kind") == "car", f"Wrong CAR kind: {carsearch}")
    _require(carreference.get("version") == "0.2.0", f"Wrong CAR version: {carsearch}")
    _require(_evidence_present(carreference), f"CAR result has no evidence: {carsearch}")
    _require("capabilities" not in carreference, f"CAR reference leaks CBD capabilities: {carsearch}")
    _require("dependencies" not in carreference, f"CAR reference leaks CBD dependencies: {carsearch}")

    sarsearch = _mcp_call(
        baseurl,
        "sar-search",
        "SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences",
        {"query": "executeWorkflow", "kind": "sar"},
        timeout,
    )
    sarresults = sarsearch.get("results", [])
    _require(sarsearch.get("status") == "matched", f"SAR search is not matched: {sarsearch}")
    _require(len(sarresults) == 1, f"SAR search result count is unstable: {sarsearch}")
    _require(sarresults[0].get("match_kind") == "exact", f"SAR match is not exact: {sarsearch}")
    _require(bool(sarresults[0].get("rationale")), f"SAR match has no rationale: {sarsearch}")
    sarreference = sarresults[0].get("reference", {})
    _require(sarreference.get("name") == "textus-runtime", f"Wrong SAR identity: {sarsearch}")
    _require(sarreference.get("kind") == "sar", f"Wrong SAR kind: {sarsearch}")
    _require(sarreference.get("version") == "1.0.0", f"Wrong SAR version: {sarsearch}")
    _require(_evidence_present(sarreference), f"SAR result has no evidence: {sarsearch}")
    _require("capabilities" not in sarreference, f"SAR reference leaks CBD capabilities: {sarsearch}")
    _require("dependencies" not in sarreference, f"SAR reference leaks CBD dependencies: {sarsearch}")

    lookup = _mcp_call(
        baseurl,
        "car-lookup",
        "SemanticIntegrationEngine.SemanticRetrieval.getComponentReference",
        {"name": "textus-account", "version": "0.2.0"},
        timeout,
    )
    lookupreference = lookup.get("reference", {})
    _require(lookup.get("status") == "matched", f"CAR lookup is not matched: {lookup}")
    _require(lookupreference.get("name") == "textus-account", f"Wrong lookup identity: {lookup}")
    _require(lookupreference.get("version") == "0.2.0", f"Wrong lookup version: {lookup}")
    _require(_evidence_present(lookupreference), f"CAR lookup has no evidence: {lookup}")
    _require("capabilities" not in lookupreference, f"CAR lookup leaks CBD capabilities: {lookup}")
    _require("dependencies" not in lookupreference, f"CAR lookup leaks CBD dependencies: {lookup}")

    missingcomponent = _mcp_call(
        baseurl,
        "missing-component",
        "SemanticIntegrationEngine.SemanticRetrieval.getComponentReference",
        {"name": "missing-component"},
        timeout,
    )
    _require(
        missingcomponent.get("status") == "no-match",
        f"Component no-match is not explicit: {missingcomponent}",
    )
    _require(
        "reference" not in missingcomponent,
        f"Component no-match fabricated a reference: {missingcomponent}",
    )

    print("ingestion=ready terms=3 components=2 providers=complete")
    print("mcp_tools=7 visibility=read-only")
    print("term_results=exact,candidate,ambiguous,no-match evidence=present")
    print("component_results=car-exact,sar-exact,lookup,no-match evidence=present cbd_detail=excluded")
    print("SIE_BOK_FIXTURE_PROBE_OK")


def main() -> int:
    projectroot = Path(__file__).resolve().parents[2]
    defaultport = os.environ.get("CNCF_SERVER_PORT", "18005")
    parser = argparse.ArgumentParser(
        description="Ingest and verify the deterministic SIE BoK fixture against a live CNCF server."
    )
    parser.add_argument(
        "--base-url",
        default=os.environ.get("CNCF_HTTP_BASEURL", f"http://127.0.0.1:{defaultport}"),
    )
    parser.add_argument(
        "--knowledge-source",
        type=Path,
        default=projectroot / "demo/knowledge-source",
    )
    parser.add_argument(
        "--source-base-uri",
        help="KnowledgeSource base URI visible to the target CNCF runtime.",
    )
    parser.add_argument(
        "--timeout",
        type=float,
        default=float(os.environ.get("SIE_DEMO_TIMEOUT_SECONDS", "10")),
    )
    arguments = parser.parse_args()

    try:
        _run(
            arguments.base_url.rstrip("/"),
            arguments.knowledge_source,
            arguments.source_base_uri,
            arguments.timeout,
        )
        return 0
    except (AssertionError, OSError, RuntimeError, ValueError, json.JSONDecodeError) as error:
        print(f"SIE BoK fixture probe failed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
