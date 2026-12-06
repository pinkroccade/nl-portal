---
name: implement
description: "Implement a piece of work based on a spec or set of tickets."
disable-model-invocation: true
---

Implement the work described by the user in the spec or tickets.

If the user passes a ticket reference, fetch it from the issue tracker and state its title before starting. If the reference is ambiguous, ask.

**Outsource first.** When the ticket has the label `uitvoerder:opencode` and `mise run agent:beschikbaar` prints `ja`, the external model builds it: check the ticket's `## Werkpakket` against main with the checklist in [`site/development/workflows/uitbesteden.md`](../../../site/development/workflows/uitbesteden.md), run `mise run agent:uitbesteden -- <issue> --werkpakket <file>` in the background, and follow its table "Na de run" (the review there is `code-review`). Otherwise, build it yourself as below.

Call the Skill tool with "tdd" where possible, at pre-agreed seams.

Run typechecking regularly, single test files regularly, and the full test suite once at the end.

Once done, call the Skill tool with "code-review" to review the work.

Commit your work to the current branch.
