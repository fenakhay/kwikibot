"""Tests for man_commands.py, run against a stand-in for the tool."""

import os
import pathlib
import stat
import subprocess
import sys
import tempfile
import unittest

SCRIPTS = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(SCRIPTS))

import man_commands

FAKE = '''#!{python}
import sys
helps = {{
    (): "Usage: tool [<options>] <command>\\n\\nOptions:\\n  -h, --help  Show this message\\n\\nCommands:\\n  get   Print a page.\\n  group  Manage things.\\n",
    ("get",): "Usage: tool get <title>\\n\\n.starts with a dot and has a \\\\ backslash\\n",
    ("group",): "Usage: tool group <command>\\n\\nCommands:\\n  init  Write a file.\\n",
    ("group", "init"): "Usage: tool group init\\n",
}}
print(helps[tuple(sys.argv[1:-1])], end="")
'''


class ManCommands(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.binary = pathlib.Path(self.directory.name) / "tool"
        self.binary.write_text(FAKE.format(python=sys.executable), encoding="utf-8")
        self.binary.chmod(self.binary.stat().st_mode | stat.S_IXUSR)

    def tearDown(self):
        self.directory.cleanup()

    def include(self) -> str:
        out = pathlib.Path(self.directory.name) / "commands.h2m"
        subprocess.run([sys.executable, str(SCRIPTS / "man_commands.py"), str(self.binary), str(out)], check=True)
        return out.read_text(encoding="utf-8")

    def test_every_command_and_nested_command_gets_a_subsection_in_order(self):
        text = self.include()
        self.assertTrue(text.startswith("[COMMANDS]\n"))
        headings = [line for line in text.splitlines() if line.startswith(".SS ")]
        self.assertEqual([".SS get", ".SS group", ".SS group init"], headings)

    def test_the_help_is_set_as_it_is(self):
        text = self.include()
        self.assertIn("\\&.starts with a dot and has a \\e backslash", text)
        self.assertIn(".nf\nUsage: tool get <title>", text)

    def test_the_commands_list_ends_at_the_next_heading(self):
        listing = "Commands:\n  one  First.\n  two\nOptions:\n  three  Not a command.\n"
        self.assertEqual(["one", "two"], man_commands.commands_in(listing))

    def test_a_tool_without_commands_is_refused(self):
        self.binary.write_text(f"#!{sys.executable}\nprint('Usage: tool')\n", encoding="utf-8")
        out = pathlib.Path(self.directory.name) / "commands.h2m"
        result = subprocess.run(
            [sys.executable, str(SCRIPTS / "man_commands.py"), str(self.binary), str(out)],
            capture_output=True,
            text=True,
        )
        self.assertNotEqual(0, result.returncode)
        self.assertIn("lists no commands", result.stderr)
        self.assertFalse(os.path.exists(out))


if __name__ == "__main__":
    unittest.main()
