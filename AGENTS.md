# AGENTS.md

## Required reads

Before making any code or test edits, read `CODING_STANDARDS.md`. It holds the
rules that apply to every edit. If this file and `CODING_STANDARDS.md` differ,
follow the stricter rule.

## Project overview

- Language: Java, compiled with `release 8`
- Build: Maven, through the wrapper `./mvnw`. The parent POM is
  `org.papoose:papoose-root:3`.
- Primary goals: an OSGi R4 framework implementation
- CI test OS: Linux, JDK 17 (see `.github/workflows/build.yml`)
- Modules: `core`, `framework`, `perm-admin`, `cnd-perm-admin`, `pkg-admin`, `start-level`, `store`, `url-handlers`, `tck`, `assemble`

## Commands

- Format: `google-java-format --aosp --replace $(git ls-files '*.java')`
- Format check: `google-java-format --aosp --dry-run --set-exit-if-changed $(git ls-files '*.java')`
- Tests: `./mvnw test`. This command does not run the `tck` module.
- Tests, including the `tck` module: `./mvnw -Ptck install`. CI runs this command.
- Gate: the format check, then `./mvnw -Ptck install`

Checkstyle runs in the `validate` phase, so `./mvnw test` runs it. Run it alone
with `./mvnw validate`. The rules are in `config/checkstyle/checkstyle.xml`.
This file is identical in all five Papoose repos. A violation fails the build.

SpotBugs runs in the `process-classes` phase of each module that has main code,
so `./mvnw test` runs it. Run it alone with `./mvnw process-classes`. The
exclusions are in `config/spotbugs/exclude.xml`. This file is identical in all
five Papoose repos. A finding that is not excluded fails the build.

## Git

Run this once in each clone, so `git blame` skips the formatter commit:

```sh
git config blame.ignoreRevsFile .git-blame-ignore-revs
```

## Before each commit

Do all of these steps before each commit. Do not ask for permission to do
them.

1. Run the formatter, then `./mvnw -Ptck install`.
2. Check each comment that the change adds or changes against "Code comments"
   in `CODING_STANDARDS.md`. Also check the commit body.
3. Run `/code-review` against the diff, unless the change is trivial.
4. Run the gate in the working tree.

Tell the user which steps you did and which steps you skipped. Give the reason
for each skipped step.
