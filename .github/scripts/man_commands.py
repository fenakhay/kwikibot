"""Write the help2man include that gives the manual page a section on each of a tool's commands.

Usage: man_commands.py <binary> <out>

help2man reads only the tool's own --help, so the commands under it, and theirs, are found in each Commands:
list and their --help is set in a COMMANDS section, word for word.
"""

import re
import subprocess
import sys

COMMAND = re.compile(r"^  ([a-z][a-z0-9-]*)(?:\s{2,}|$)")


def help_of(binary: str, path: list[str]) -> str:
    """The --help of the command at [path] under [binary]."""
    return subprocess.run([binary, *path, "--help"], capture_output=True, text=True, check=True).stdout


def commands_in(help_text: str) -> list[str]:
    """The names a Commands: list in [help_text] gives, in order."""
    names: list[str] = []
    listing = False
    for line in help_text.splitlines():
        if line.strip() == "Commands:":
            listing = True
        elif listing and line and not line.startswith(" "):
            listing = False
        elif listing and (found := COMMAND.match(line)):
            names.append(found.group(1))
    return names


def roff(text: str) -> str:
    """
    [text] as roff that shows it as it is: no escape or request in it is read, and no line of it is taken by
    help2man for a section, `[name]`, or a pattern, `/regex/`.
    """
    lines = []
    for line in text.rstrip().splitlines():
        line = line.replace("\\", "\\e")
        bare = line.strip()
        marker = bare.startswith("[") and bare.endswith("]") or len(bare) > 1 and bare[0] == bare[-1] == "/"
        lines.append("\\&" + line if line.startswith((".", "'")) or marker else line)
    return "\n".join(lines)


def sections(binary: str, path: list[str]) -> list[str]:
    """A subsection for each command under [path], then for each of theirs."""
    found: list[str] = []
    for name in commands_in(help_of(binary, path)):
        child = [*path, name]
        found.append(f".SS {' '.join(child)}\n.nf\n{roff(help_of(binary, child))}\n.fi")
        found.extend(sections(binary, child))
    return found


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(__doc__.strip())
    binary, out = sys.argv[1:]
    found = sections(binary, [])
    if not found:
        raise SystemExit(f"{binary} --help lists no commands")
    with open(out, "w", encoding="utf-8") as include:
        include.write("[COMMANDS]\n" + "\n".join(found) + "\n")


if __name__ == "__main__":
    main()
