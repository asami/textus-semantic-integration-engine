# Why SIE builds the IdeaSpace and leaves rules to others

Date: 2026-12-25\
Status: design rationale, not a contract\
Related: [IdeaSpace note](../../../notes/idea-space.md), [Phase 8](../../../phase/phase-8.md)

## Problem

Three kinds of inference are to work together: inference over RDF knowledge,
inference by rules, and generative AI. They need a common input made from terms,
Entities and Information, and it has to be clear which component builds it.

## How the direction changed

The first direction, on 2026-12-24, gave SIE the whole task: SIE would operate
both the RDF graph engine and the Rule Engine and provide the resulting fact
model. Three considerations changed it.

1. **Stages.** Knowledge made from sources and Facts derived for reasoning are
   different stages. The abstraction over terms, Entities and Information was
   named Idea, and Facts were placed above it.
2. **Application context.** Reasoning input depends on who asks and for what,
   including permissions. SIE is a domain-neutral search engine without user
   permissions. A separate component, `textus-fact-lens`, therefore holds the
   FactSpace and provides a FactScene through MCP.
3. **The Rule Engine takes Facts.** A component that manages Ideas has no Facts
   to give to the engine. Using the engine from SIE was considered and dropped.

SIE was then specialized in building and searching the IdeaSpace.

## Alternatives

| Question | Selected | Considered and not selected | Reason |
| --- | --- | --- | --- |
| How terms reach SIE | `textus-bok` makes its Ideas and passes them | SIE reads `textus-bok`; CNCF reads every source and passes the result | The owner knows the meaning of its source. The existing rule against an SIE dependency on `textus-bok` also stays valid |
| Who makes Entity Ideas | CNCF, for the Entities and attributes a Component declares | Each component by itself; SIE | One conversion can serve every component, and internal data is not passed by accident |
| Where rules run | CNCF Operations and `textus-fact-lens` | SIE | Rules extend Facts, not Ideas |
| Where RDF information is connected to derive new Facts | SIE | `textus-fact-lens` | SIE already owns the graph and its providers |

## Tradeoffs

- Two versions exist, one for the IdeaSpace and one for the FactSpace, and they
  can differ for a time. The FactSpace has to name the IdeaSpace version it was
  built from.
- A rule can derive a type that SIE does not know. Combining such a conclusion
  with Ideas is work for `textus-fact-lens`, either through another search in
  SIE or by writing the relation as a rule.
- Derived search results can reveal a premise that a user may not read. SIE does
  not judge this, so the callers of such a search must be limited.

Compatibility of the present Information publication route is not a goal. Rules
are not in operation yet, and a simple structure has priority. Whether the same
applies to existing federation datasets, which `textus-bok` can use today, is to
be confirmed in Phase 8.
