# Coding standards

These rules apply to anyone, human or AI, on any model, who changes this repo.
This file is identical in papoose-config, papoose-core, papoose-event,
papoose-http, and papoose-log. Change it in all five repos together.
`AGENTS.md` names the commands of this repo and adds its project rules. If
`AGENTS.md` and this file differ, follow the stricter rule.

## Java style baseline

The Java style baseline is the
[Google Java Style Guide](https://google.github.io/styleguide/javaguide.html),
in its AOSP variant: 4-space indentation instead of 2. Follow it for anything
this file does not cover. Where a rule in this file conflicts with the guide,
this file wins.

`google-java-format --aosp` owns formatting: indentation, braces, line breaks,
the 100-column limit, import order, and unused imports. Do not format by hand
and do not argue with the formatter. Run it, and commit what it writes. The
commands are in `AGENTS.md`.

Checkstyle enforces the rules that the formatter does not: imports, naming,
declarations, braces, empty catch blocks, and Javadoc. Do not suppress a
Checkstyle rule to make a change pass. Fix the code. If a rule is wrong for all
five repos, change `config/checkstyle/checkstyle.xml` in all five.

SpotBugs finds defects in the compiled classes. Fix the code. Do not add an
entry to `config/spotbugs/exclude.xml` to make a change pass. An entry is for a
pattern that does not apply to this code base, or for code that is deliberate,
and it states the reason. If you add or remove an entry, change the file in all
five repos.

The root POM sets `maven.compiler.release` to 8. Do not use a language feature
or a JDK API that is newer than Java 8.

## Scope and review

- Keep each change to one concrete fix, or one directly required refactor.
- Do not combine multiple fixes in one change, even when they share a goal.
- Keep diffs small enough to review end-to-end in a single pass.
- Keep commit boundaries aligned with that single fix.
- Do not mix a formatter run with any other change. A formatter run is its own
  commit. Add its hash to `.git-blame-ignore-revs`.
- A review of a pull request can ask for changes. Make these changes in the
  original commits of the pull request. Do not add commits that fix the pull
  request.
- Write a commit subject in the imperative mood, with no prefix. Do not use
  [Conventional Commits](https://www.conventionalcommits.org/), and do not
  start a subject with `fix:` or a module name.
- Stop after each change for review before continuing.
- Do not use staging or cherry-pick style split workflows unless explicitly
  requested.
- When refactoring a proposed solution, re-scan pending changes and remove code
  that is no longer relevant.

## Analysis depth

- For nontrivial work, do deep analysis before editing.
- Do not stop at first-order reasoning. Check invariants, race and close paths,
  and edge cases.
- State assumptions explicitly and verify them against the code before
  implementation.

## Tests

- Write a test before a fix. Run it against the unfixed code and see it fail.
  Then apply the fix and see it pass. Report both results.
- If behavior changes, add or update tests in the same change.
- Use the test framework that the module already uses.

## Behavior and compatibility

- Preserve existing behavior unless a behavior change is explicitly approved.
- Prefer minimal, targeted edits over broad refactors.
- A public class or member, and a package that a bundle manifest exports, is
  part of the public API. Do not rename, remove, or change the signature of one
  as a side effect of other work. A breaking change needs its own change and
  explicit approval, and the pull request describes it.

## Errors

- Chain the underlying exception as the cause when you throw a new one.
- In tests and call sites, match on the exception type. Do not match message
  text.
- Do not catch an exception only to ignore it. If you must ignore one, say why
  at that point in one bare fact.

## Concurrency and close semantics

- For concurrent close and error paths, default to first-wins semantics.
- If first-wins is changed, document the reason and add focused tests.

## Dependencies and architecture

- Do not add a dependency without a clear need.
- Do not add defensive branches for impossible internal states that public entry
  points guarantee.

## Code comments

These rules apply to each comment that a change adds or changes. Do not rewrite
other comments.

All code comments follow ASD-STE100 (Simplified Technical English). Use the
`asd-ste100` skill to write or check them, if it is available. Do not rely on
general-purpose simplifying.

Document every public and protected type and member with Javadoc. Document
interface methods with concise behavior contracts: inputs, outputs and
exceptions, and lifecycle and concurrency semantics where they apply.

A comment states what the code does and how to use it: the purpose, the
parameters, the return values, usage notes, or a bare fact. A bare fact can be
an invariant, a constraint of a specification or a dependency, or a consequence
that the caller must know. For non-obvious behavior, such as concurrency,
ownership, lifecycle, and invariants, add a concise comment at the point of use.
Do not add comments that only restate the code.

**Never restate rationale.** A comment never says why the authors made a design
decision. Write no "because X" and no "so that Y". The reason goes in the commit
message.

**Anything that is only true relative to an earlier state of the code belongs in
the commit message.** What the code did before, what was tried, which
alternative lost, and how the change was arrived at do not go in the source. The
test is time, not category. A reason that holds for a reader who never saw the
change is a comment. A reason that only makes sense next to the previous version
is commit history.

**Never note future or provisional state.** Do not add a `TODO`, "not
implemented yet", or "will be cleaned up later".

**Self-check before calling a file done.** For every comment you wrote or
touched, apply the audience test. Caller concerns (behavior, contract,
consequences of use) belong in the Javadoc. Maintainer concerns (why
obvious-looking code is wrong) belong at the definition site as a bare fact, not
an essay. That covers invariants the compiler cannot catch, such as an implicit
lock order or a list that must stay sorted.

## Code layout beyond the formatter

The formatter does not enforce these rules. Apply them by hand, in production
and test code alike. The formatter keeps a single blank line and does not move
code between lines, so it does not undo them.

- **Blank-line grouping.** Separate the logical steps of a method with a single
  blank line, so its structure is visible at a glance. For example, set a guard
  clause off from the work it protects. Keep tightly coupled statements
  together. For example, a loop's accumulator seed stays with its loop.
- **No calls inside call arguments.** Hoist a method call out of another call's
  argument list into a named local. There are two reasons, and either alone is
  enough. Stepping into the outer call in a debugger otherwise walks the inner
  calls first. The name given to the result documents what the call returns.
  Skip the hoist only where neither applies: the outer call is one you never
  step into, such as a JDK helper (`Math.max(a, b.size())`) or an assertion
  (`assertEquals(...)`), or the inner call is a trivial accessor whose name
  already says what it returns.

## Before declaring work complete

- Run the formatter, then the tests, as `AGENTS.md` says.
- Keep the README and docs in sync with user-facing changes.
- For any change of nontrivial size, run `/code-review` against the diff. Check
  comment content, test coverage, formatting, and the style baseline. A
  dedicated review pass catches drift that a single pass of authoring misses.
- A change that touches code is not done until the gate command that
  `AGENTS.md` names passes in the actual working tree, not in a scratch copy or
  worktree.
