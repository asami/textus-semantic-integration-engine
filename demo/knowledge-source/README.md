# SIE Demo KnowledgeSource

This directory is the deterministic metadata-only BoK source shared by SIE
component specifications and Phase 4 operator demos.

It contains:

- one exact terminology record for `architecture:runtime`;
- two terminology records sharing the `Platform` alias and definition so
  ambiguity remains observable;
- one CAR existence record for `textus-account`;
- one SAR existence record for `textus-runtime`.

Use this directory's absolute `file:` URI as the
`KnowledgeStoreAdmin.ingestBokKnowledgeSource` `baseUri`. Ingestion is an
administration step and is intentionally not exposed through public MCP.

The source contains no rendered HTML. Default ingestion must remain
metadata-only and must not invoke HtmlIndexer.

With a local CNCF server running, verify ingestion and the public MCP grounding
contract with:

```sh
scripts/demo/probe-bok-knowledge.py
```

Set `CNCF_HTTP_BASEURL` or pass `--base-url` when the server does not use the
default `http://127.0.0.1:18005` address. A successful probe ends with
`SIE_BOK_FIXTURE_PROBE_OK`.
