"""Point the installation instructions at a release, leaving any that name a newer one alone.

Usage: update_readme.py <version>

The instructions are in the README and on the documentation site's installing page. Fails when a kind of
instruction it expects is in neither, so reworded instructions cannot quietly keep an old version.
"""

import pathlib
import re
import sys

from release_version import is_older

FILES = ("README.md", "docs/getting-started/installing.md")

PATTERNS = (
    r'(com\.fenakhay\.kwikibot:kwikibot(?:-testkit)?:)(\d+\.\d+\.\d+)',
    r'(^kwikibot = ")(\d+\.\d+\.\d+)',
    r'(<version>)(\d+\.\d+\.\d+)',
)


def updated(text: str, version: str) -> str:
    """[text] with each instruction it holds moved forward to [version], failing if it lacks a kind of one."""
    return updated_all({"README.md": text}, version)["README.md"]


def updated_all(texts: dict[str, str], version: str) -> dict[str, str]:
    """[texts], by file name, with each instruction moved forward, failing if none of them has a kind of one."""

    def forward(found: re.Match[str]) -> str:
        return found.group(0) if is_older(version, found.group(2)) else found.group(1) + version

    moved = dict(texts)
    for pattern in PATTERNS:
        total = 0
        for name, text in moved.items():
            moved[name], count = re.subn(pattern, forward, text, flags=re.MULTILINE)
            total += count
        if total == 0:
            raise SystemExit(f"{', '.join(texts)} have nothing matching {pattern}")
    return moved


def main() -> None:
    version = sys.argv[1]

    paths = [pathlib.Path(name) for name in FILES if pathlib.Path(name).exists()]
    texts = {str(path): path.read_text(encoding="utf-8") for path in paths}
    for name, text in updated_all(texts, version).items():
        pathlib.Path(name).write_text(text, encoding="utf-8")
    print(f"{', '.join(texts)} install {version} or newer")


if __name__ == "__main__":
    main()
