---
name: concise-release-docs
description: >-
  Enforces concise, zero-slop, high-signal technical writing with full detail preservation
  for git commits, CHANGELOG.md, README.md, git tags, and GitHub release notes.
  Use before writing or editing any commit message, changelog entry, README section,
  tag annotation, or release description in this repository.
---

# Concise Release & Repository Docs

Minimize reading time while maximizing information density. Never sacrifice technical accuracy or drop concrete change details for brevity.

## Scope

Apply to all project text written or updated during development:
- Git commit messages
- `CHANGELOG.md`
- `README.md`
- Git tag annotations and GitHub Release descriptions (including CI templates in `.github/workflows/build-apk.yml`)

## Rules

1. **Zero AI Slop:**
   - Cut filler adjectives and marketing fluff: `comprehensive`, `modern`, `robust`, `seamless`, `resilience`, `hardened`, `enhanced`, `cleanly`, `effortlessly`, `holistic`, `leveraging`, `ensuring`.
   - Cut padded transitions: `in order to`, `so that`, `which allows for`, `while preserving`, `as well as`, `designed to`.
   - Prefer direct technical phrasing (`Set X = Y`, `Fix Z when W`, `34 -> 36`) over narrative prose.

2. **Preserve Every Technical Detail:**
   - Never drop file names, class/method/config keys, type IDs (`t231`, `t806`), API ranges (`API 21–36`), version transitions (`1.12.1 -> 1.14.0`), or numeric thresholds (`120ms`, `50%`, `175px`).
   - For bug fixes, state **cause -> fix** directly in one tight line so the exact change stays obvious without reading the diff.
   - If shortening a bullet hides *what* changed or *where*, keep the detail.

3. **Scannable Structure:**
   - **Commits:** `<type>(<scope>): <exact change>` (imperative, concise, specific).
   - **CHANGELOG / Release Notes:** Flat grouped bullets:
     `- **Topic (\`File.java\`):** Exact change with key identifiers/values.`
     Keep each bullet to 1–2 lines; avoid nested multi-sentence paragraphs.
   - **README:** Crisp lists/tables for overview, build commands, and roadmap—one compact line per stage.
   - **Tags / Pre-Release headers:** One compact metadata line (branch, commit, APK) + exact changelog section.

## Pre-Commit Check

Before committing any commit message, changelog, README, tag, or release note:
1. Check every line for filler words that add zero technical information—delete them.
2. Verify every modified component, version bump, threshold, and bug fix is still explicitly identifiable.
3. Confirm a reader can scan the full entry in seconds and know exactly what changed.
