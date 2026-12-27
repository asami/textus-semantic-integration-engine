# IdeaSpace in SIE

Status: working note, not a contract\
Date: 2026-12-25\
Plan: [Phase 8](../phase/phase-8.md)\
Rationale: [Why SIE builds the IdeaSpace](../journal/2026/12/2026-12-25-idea-space-direction.md)

This note describes what SIE does in the architecture centered on Ideas, and
which parts of SIE 0.2.0 it can build on. SIE is the middle of three stages: people
confirm Information in `textus-knowledge-workbench`, SIE joins Ideas, and
`textus-fact-lens` provides Facts. Statements marked *proposal* or
*open* are not decided.

## Terms

| Term | Meaning | Who makes it |
| --- | --- | --- |
| Information | Knowledge that a person has confirmed and registered through the Workbench. CNCF stores it. | `textus-knowledge-workbench` |
| Idea | The common abstraction over a BoK term, an Entity and an Information record. It is a projection; the source stays authoritative. | The owner of the source |
| IdeaSpace | The whole of the Ideas after they are joined. | SIE |
| Fact | The basic unit of meaning that the Rule Engine handles: an object, or a term/predicate/term triple. | `textus-fact-lens` |
| FactSpace | The Facts made from the IdeaSpace under criteria common to every user. | `textus-fact-lens` |
| FactScene | The Facts selected for one user context and interest. | `textus-fact-lens` |

SIE works with Ideas. Facts belong to the stage above, so SIE holds neither a
FactSpace nor a FactScene.

## Flow

```text
textus-bok ---- Ideas for terms -----------------+
                                                 |
CNCF ---------- Ideas for Information ---------> SIE ---> IdeaSpace
        \------ Ideas for declared Entities ---/  |
                                                  | snapshot, search,
                                                  | connected RDF information
                                                  v
                                           textus-fact-lens
                                                  |
                                   FactSpace -> FactScene -> MCP
```

Each owner pushes its own Ideas to SIE. SIE does not read textus-bok, so the
dependency direction in
[Knowledge Federation and BoK Ownership Boundary](../design/knowledge-federation-bok-boundary.md)
stays as it is.

## Responsibilities

Decided:

- SIE specializes in building and searching the IdeaSpace.
- SIE does not use the Rule Engine. The engine works on Facts, which are a
  stage above the IdeaSpace.
- SIE has the function that connects RDF information and derives the basis of
  new Facts from it. `textus-fact-lens` uses it when it builds the FactSpace.
- CNCF connects to SIE through an SPI that CNCF defines.
- SIE proposes candidates for the meaning of Information (2026-12-27). A person decides in
  `textus-knowledge-workbench`, and CNCF makes the Idea. SIE neither approves a meaning nor
  makes an Idea for Information.

Proposals:

- An Idea is never edited in SIE. A correction is made in the source, and the
  owner passes the Idea again.
- SIE does not decide what a user may read. `textus-fact-lens` narrows the
  result. A search result that contains derived content is therefore returned
  only to service callers, not through the generic MCP `query` and `explain`.
- Conclusions of the Rule Engine are not written back to the IdeaSpace.

## What SIE does with the Ideas

1. **Receive** a versioned set of Ideas from one owner, including updates and
   withdrawals. Receiving the same version twice changes nothing.
2. **Match across sources.** Decide whether a term, an Entity and an Information
   record refer to the same thing, using identifiers and the RDF graph. A match
   that rests on similarity stays a candidate. The source identifiers are kept
   and never collapsed into one.
3. **Version the joined result.** Expose only a complete version, keep the last
   complete one when a rebuild fails, and offer an immutable snapshot.
4. **Translate to RDF.** The RDF and Vector stores are indexes made from a
   version, not the authoritative form.
5. **Search with meaning.** Follow types and relations, and separate recorded
   content from derived content. A derived result names its premises and the
   version of the type definitions used. The common criteria, such as version and
   validity period, are conditions of the search. Applying them only afterwards
   could leave a conclusion whose premise does not meet them.

The state of an Idea is one of these conditions. The owner sees a need both for using Ideas
for Information before their meaning is approved and for not using them (2026-12-27).
**Decided** (2026-12-28 JST): an Idea before approval holds only the content of the
registered Information. A candidate for its meaning that no person has confirmed never
enters the IdeaSpace as part of it.

Proposal, shared with goldenport-cncf PR 8:

- CNCF passes a basic Idea when Information is registered, and a new version when a person
  approves its meaning. The Idea carries the state, and SIE keeps it in every version.
- A search and a snapshot take the state as a condition. The default is approved only.
  Including others has to be chosen explicitly.
- Every result returns the state. A derived result counts as approved only when all its
  premises are approved.
- SIE never changes the state. Approval belongs to the person who works in
  `textus-knowledge-workbench`. A match between Ideas is confirmed separately and does not
  approve a meaning.

Items 3 to 5 are proposals for how the decided responsibilities work. Whether
item 5 is part of search or an operation of its own is open.

## Proposing a meaning for Information

Before an Idea carries an approved meaning, a person needs candidates: what the Information
describes, and which terms and Entities it refers to. The IdeaSpace holds what is needed to
find them. *Proposal:* a candidate names the version of the Information and of the IdeaSpace
it was made from, its grounds, and whether it is known, ambiguous or unknown. Making a
candidate changes nothing in the IdeaSpace.

Today `proposeSemantics` in the Workbench does this in a simple form: it finds a valid ISBN
in the text. This comes from reading its source at `41056be`. Open points are how the
Workbench reaches SIE, directly or through CNCF, and where a proposal is validated.

## Starting point in SIE 0.2.0

These findings come from reading the source at `984d8a4`. Nothing was run.

| Need | Present state | Gap |
| --- | --- | --- |
| Handover | `KnowledgeFederation.replaceDataset` takes documents, subject/predicate/object assertions and evidence for one source-owned generation | No common Idea type. An assertion has no value type beyond `objectType`, no role, order or class |
| Joining | Datasets are kept apart by source | No matching across sources and no version of the whole |
| Versions | A new generation replaces the old one | Earlier versions are not kept. RDF and Vector can differ, reported as `degraded` |
| Search | Concept search, vector search and explanation of one entity | No snapshot operation and no traversal by meaning |
| RDF derivation | None found; the provider SPI has no inference operation | New work |
| Knowledge types | Results can be projected into CNCF `KnowledgeWorkingSetSnapshot` | The CNCF Knowledge model is the proposed form of an Idea and is extended there |

`replaceDataset` keeps its meaning as generic federation for any knowledge
domain. Whether the Idea handover extends it or becomes a separate operation is
open.

## Points where present documents or code differ

- `InformationKnowledgeEngineProvider.publishInformation` receives an
  Information record and converts it inside SIE, in a form fixed to papers.
  Under the new division CNCF makes the Idea. CNCF P114-11 decides the relation
  between this route and the handover, and Phase 8 replaces it accordingly.
- The June 2026 journals describe a runtime `KnowledgeSpace` with nodes backed
  by Information, by glossary terms and by RDF. The IdeaSpace adds Entities. How
  the IdeaSpace relates to the CNCF `KnowledgeSpace` is open.
- The same journals let SIE read a published BoK site. Phase 6 already moved
  source interpretation to `textus-bok`, and the push direction confirms it.

## Open questions

| Question | Settled by |
| --- | --- |
| Operations and names of the SPI, and the form of a snapshot | CNCF P114-11 |
| Whether the proposal on Ideas before and after approval of their meaning is accepted | The owner, CNCF P114-11.h |
| How proposals of a meaning are requested, and where they are validated | CNCF P114-11.h, with the Workbench plan |
| Whether RDF derivation is a separate operation | CNCF P114-11 |
| How an owner passes changes: a full set, or differences | CNCF P114-11, `textus-bok` Phase 11 |
| Whether existing federation datasets and Ideas share storage | SIE Phase 8 |
| How long earlier versions are kept | SIE Phase 8 |
| Which RDF reasoner is used, and where it runs | SIE Phase 8, with the findings of CNCF Phase 114.2 |

The CNCF items are in
[goldenport-cncf PR 8](https://github.com/asami/goldenport-cncf/pull/8).
