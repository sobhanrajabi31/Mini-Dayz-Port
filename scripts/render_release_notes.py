#!/usr/bin/env python3
"""Render end-user GitHub Release notes from CHANGELOG.md (two-audience format)."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path
from typing import Dict, List, Tuple

SECTION_RE = re.compile(r"^## \[([^\]]+)\](?:\s*-\s*(.*))?$")
SUBHEAD_RE = re.compile(r"^###\s+(.+?)\s*$")

FORBIDDEN_HIGHLIGHT_PATTERNS: List[Tuple[str, re.Pattern[str]]] = [
    ("file extension", re.compile(r"\b[\w./-]+\.(?:java|gradle|yml|yaml|js|xml|py|png|ogg)\b", re.IGNORECASE)),
    ("type ID (tNNN)", re.compile(r"\bt\d{2,3}\b")),
    ("family ID (FAM_)", re.compile(r"\bFAM_")),
    ("hex magic/constant", re.compile(r"\b0x[0-9A-Fa-f]{4,}\b")),
    ("method call ()", re.compile(r"\b[A-Za-z_][A-Za-z0-9_]*\(\)")),
    ("FBO jargon", re.compile(r"\bFBO\b")),
    ("SOL jargon", re.compile(r"\bSOL\b")),
    ("AABB jargon", re.compile(r"\bAABB\b")),
    ("ShelfAtlas jargon", re.compile(r"\bShelfAtlas\b")),
    ("GL call", re.compile(r"\bglTexSubImage2D\b|\bglBlendFuncSeparate\b")),
    ("internal class/API", re.compile(r"\b(?:EightDir|SoundPool|MediaPlayer|WindowInsetsController|SpriteFont2|OfflinePolicy)\b")),
]


def parse_changelog(text: str) -> Dict[str, Dict[str, object]]:
    sections: Dict[str, Dict[str, object]] = {}
    cur_ver: str | None = None
    cur_sub: str | None = None

    for raw_line in text.splitlines():
        line = raw_line.rstrip()
        m_sec = SECTION_RE.match(line)
        if m_sec:
            cur_ver = m_sec.group(1).strip()
            cur_sub = None
            sections[cur_ver] = {
                "date": (m_sec.group(2) or "").strip(),
                "highlights": [],
                "technical": [],
                "other_subs": [],
            }
            continue
        if cur_ver is None:
            continue
        m_sub = SUBHEAD_RE.match(line)
        if m_sub:
            title = m_sub.group(1).strip()
            low = title.lower()
            if low == "highlights":
                cur_sub = "highlights"
            elif low == "technical changes":
                cur_sub = "technical"
            else:
                cur_sub = "other"
                sections[cur_ver]["other_subs"].append(title)  # type: ignore[union-attr]
            continue
        if cur_sub in ("highlights", "technical") and line.strip():
            if line.strip() == "---":
                continue
            sections[cur_ver][cur_sub].append(line)  # type: ignore[union-attr]

    return sections


def render_notes(
    highlights: List[str],
    tag: str,
    repo: str,
    apk_name: str,
    prerelease: bool,
    branch: str,
    commit: str,
) -> str:
    bullet_block = "\n".join(highlights).strip()
    if apk_name:
        dl_url = f"https://github.com/{repo}/releases/download/{tag}/{apk_name}"
        pkg_cell = f"`{apk_name}`"
    else:
        dl_url = f"https://github.com/{repo}/releases/tag/{tag}"
        pkg_cell = "See release assets"

    badge = (
        f"[![Download APK]"
        f"(https://img.shields.io/badge/Android_APK-Download-3DDC84?style=for-the-badge&logo=android&logoColor=white)]"
        f"({dl_url})"
    )

    if prerelease:
        br = branch or "main"
        cm = commit or "HEAD"
        changelog_url = f"https://github.com/{repo}/blob/{br}/CHANGELOG.md"
        footer = (
            f"<sub>Test Pre-Release · Branch: `{br}` · Commit: `{cm}` · Tag: `{tag}` · "
            f"Full technical details in [CHANGELOG.md]({changelog_url})</sub>"
        )
    else:
        changelog_url = f"https://github.com/{repo}/blob/main/CHANGELOG.md"
        footer = f"<sub>Full technical details in [CHANGELOG.md]({changelog_url}) · Tag: `{tag}`</sub>"

    return (
        "## 🚀 Highlights\n\n"
        f"{bullet_block}\n\n"
        "## 📦 Download\n\n"
        "| Platform | Package | Download |\n"
        "| :--- | :--- | :--- |\n"
        f"| **Android (7–16)** | {pkg_cell} | {badge} |\n\n"
        "---\n"
        f"{footer}\n"
    )


def check_all(sections: Dict[str, Dict[str, object]], repo: str) -> int:
    errors: List[str] = []
    if not sections:
        errors.append("No version sections found in CHANGELOG.md")

    for ver, data in sections.items():
        highlights: List[str] = data["highlights"]  # type: ignore[assignment]
        technical: List[str] = data["technical"]  # type: ignore[assignment]
        if not highlights:
            errors.append(f"[{ver}] missing or empty '### Highlights'")
        if not technical:
            errors.append(f"[{ver}] missing or empty '### Technical Changes'")
        for hline in highlights:
            for label, pat in FORBIDDEN_HIGHLIGHT_PATTERNS:
                m = pat.search(hline)
                if m:
                    errors.append(f"[{ver}] Highlights contains forbidden {label} '{m.group(0)}': {hline}")
        # Smoke-render
        rendered = render_notes(
            highlights=highlights,
            tag=f"v{ver}",
            repo=repo,
            apk_name=f"MiniDayZ_LibGDX_Port_v{ver}.apk",
            prerelease=False,
            branch="main",
            commit="",
        )
        if "## 🚀 Highlights" not in rendered or "## 📦 Download" not in rendered:
            errors.append(f"[{ver}] rendered output missing required sections")

    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        return 1
    print(f"OK: validated {len(sections)} versions (0 audience/structure errors).")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Render GitHub Release notes from CHANGELOG.md.")
    parser.add_argument("--changelog", default="CHANGELOG.md", help="Path to CHANGELOG.md")
    parser.add_argument("--version", help="Version without leading v (e.g. 1.2.12)")
    parser.add_argument("--tag", help="Git tag (e.g. v1.2.12 or v1.2.13-test)")
    parser.add_argument("--repo", default="sobhanrajabi31/Mini-Dayz-Port", help="GitHub owner/repo")
    parser.add_argument("--apk-name", default="", help="Release APK filename")
    parser.add_argument("--prerelease", action="store_true", help="Mark footer as Test Pre-Release")
    parser.add_argument("--branch", default="main", help="Branch name for pre-release footer/link")
    parser.add_argument("--commit", default="", help="Short commit hash for pre-release footer")
    parser.add_argument("--output", default="", help="Output file path (defaults to stdout)")
    parser.add_argument("--check-all", action="store_true", help="Validate all CHANGELOG sections")
    args = parser.parse_args()

    text = Path(args.changelog).read_text(encoding="utf-8")
    sections = parse_changelog(text)

    if args.check_all:
        return check_all(sections, args.repo)

    if not args.version:
        parser.error("--version is required unless --check-all is set")

    ver = args.version.lstrip("v")
    tag = args.tag or (f"v{ver}-test" if args.prerelease else f"v{ver}")
    data = sections.get(ver)
    if not data or not data["highlights"]:
        print(f"ERROR: No '### Highlights' found for version [{ver}] in {args.changelog}", file=sys.stderr)
        return 1

    rendered = render_notes(
        highlights=data["highlights"],  # type: ignore[arg-type]
        tag=tag,
        repo=args.repo,
        apk_name=args.apk_name,
        prerelease=args.prerelease,
        branch=args.branch,
        commit=args.commit,
    )

    if args.output:
        out_path = Path(args.output)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(rendered, encoding="utf-8")
    else:
        sys.stdout.buffer.write(rendered.encode("utf-8"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
