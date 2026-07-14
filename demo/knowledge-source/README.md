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
