# The kwikibot tool

`kwikibot` answers the first question of any misbehaving bot: is it me or the wiki? It reads a page, says
which account the wiki sees and which configuration is in effect, and runs bot scripts. It is a
Kotlin/Native binary, so it needs no JDK and starts in milliseconds.

## Installing

With Homebrew:

```bash
brew install fenakhay/tap/kwikibot
```

With Scoop, on Windows:

```bash
scoop bucket add kwikibot https://github.com/fenakhay/kwikibot
scoop install kwikibot
```

Debian, RPM and Arch Linux packages for x64 Linux are attached to each
[release](https://github.com/fenakhay/kwikibot/releases), as are plain archives for macOS on Apple Silicon,
Linux and Windows. [Linux packages](#linux-packages) and [Checking a download](#checking-a-download) give
the details.

## First commands

Without a `kwikibot.toml`, a command that talks to a wiki needs `--contact`, a URL or email address the
wiki's operators can reach you at. The wiki is English Wiktionary unless `--lang` and `--family` say
otherwise:

```bash
kwikibot get volcano --contact https://en.wiktionary.org/wiki/User:MyBot
kwikibot get "Mount Etna" --lang fr --family wikipedia --contact https://en.wiktionary.org/wiki/User:MyBot
```

`get` prints the wikitext of a page. `detect` finds the `api.php` of the wiki at a URL, any of its pages,
which helps with a wiki outside Wikimedia's families:

```bash
$ kwikibot detect https://en.wiktionary.org
api:        https://en.wiktionary.org/w/api.php
server:     en.wiktionary.org
scriptPath: /w
```

`whoami` and `login` say what the wiki makes of your credentials, `config` shows the configuration
actually in effect, and `version` gives you the line to paste into a bug report.

## Choosing the wiki and the account

The commands that talk to a wiki take `--lang`, `--family`, `--contact`, `--config`, `--account` and
`--bot-name`. With `--account` and `--bot-name`, the password is read from `KWIKIBOT_PASSWORD`:

```bash
export KWIKIBOT_PASSWORD=...
kwikibot whoami --account MyAccount --bot-name MyBot --contact https://en.wiktionary.org/wiki/User:MyBot
```

Without them, the login comes from `kwikibot.toml`, which `kwikibot init-config` writes and
[Configuration](configuration.md) describes. `--config` names the file; otherwise the first
`kwikibot.toml` on the search path is used. Flags win over the file. Without a `kwikibot.toml`,
`--contact` is required.

A `kwikibot.toml` found in the working directory, rather than named with `--config`, may not choose the
server a login goes to, since anyone who can write to that directory could have put it there. Pass
`--config kwikibot.toml` if you trust it, or `--lang` and `--family`.

The tool logs to standard error, so what a command prints on standard output can be piped.

## Commands

```
$ kwikibot --help
Usage: kwikibot [<options>] <command> [<args>]...

  Talk to a MediaWiki wiki.

Commands:
  whoami          Show the account the wiki sees.
  get             Print the wikitext of a page.
  login           Log in and report the result.
  init-config     Write a starter kwikibot.toml.
  config          Show the configuration in effect.
  detect          Find the api.php of the wiki at a URL.
  version         Show the library and runtime versions.
  toolforge       Run a bot on Wikimedia Toolforge.
  dump            Download Wikimedia's dumps and keep them on disk.
  run             Run a bot script, a .bot.kts file.
  shell           Run Kotlin a line at a time against the wiki.
  undo-run        Undo the edits a run saved, from its --state directory.
  compare-render  Show how pages render with changed templates and modules.
  wikt            Look up Wiktionary's languages, entries and term pages.
  init-script     Write a starter bot script to run with kwikibot run.
  scripts         List the bot scripts kwikibot run knows by name.
  completion      Print the tab-completion script for bash, zsh or fish.
```

`kwikibot <command> --help` describes each command's options. These pages cover the larger ones:

- `run`, `init-script`, `scripts`, `shell`, `undo-run` and `compare-render`: [Writing a bot](writing-a-bot.md).
- `toolforge init`, which writes the job that runs a bot on Toolforge: [Deploying to Toolforge](toolforge.md).
- `wikt`: [Wiktionary entries](wiktionary.md#from-the-shell).
- `dump`: [Dumps](#dumps), below.
- `init-config`: [Configuration](configuration.md).

## Dumps

`kwikibot dump` downloads Wikimedia's dumps into a cache and keeps them there:

```bash
kwikibot dump dates enwiktionary --contact https://en.wiktionary.org/wiki/User:MyBot
kwikibot dump get enwiktionary --contact https://en.wiktionary.org/wiki/User:MyBot
kwikibot dump get enwiktionary --set multistream --date 2026-11-01
kwikibot dump list
kwikibot dump verify
kwikibot dump prune --keep 1 --max-size 50G
kwikibot dump rm enwiktionary 2026-10-01
```

`--set` is `current` (every page's current revision, the default), `history`, `articles` or `multistream`.
`get` takes the newest finished release unless `--date` names one, checks each file against Wikimedia's sum,
and prints the directory it is in. A download cut short resumes when the same command is run again; `--mirror`
downloads from a mirror, and `--connections` sets how many files are downloaded at once, at most three, as
Wikimedia allows. `dates` and `get` need a contact, from `--contact` or the configuration.

The cache is in `KWIKIBOT_DUMP_CACHE`, or else `kwikibot/dumps` in `XDG_CACHE_HOME`, `LOCALAPPDATA` or
`~/.cache`. Bot scripts read a cached dump with the `wikidump:` source: `wikidump:@0` for the newest current
dump of the configured wiki, or `wikidump:enwiktionary/articles/2026-11-01@0,14`.

## Linux packages

Each package names what the binary needs, so `apt install ./kwikibot_*.deb`,
`dnf install ./kwikibot-*.rpm` or `pacman -U kwikibot-*.pkg.tar.zst` brings it in: glibc 2.17 or later,
zlib, `libcrypt.so.1` and the system's trusted certificates. The binary is built against glibc, so Alpine
and other musl systems cannot run it.

It finds the certificate bundle where Debian, Fedora, openSUSE and Arch keep it, and `SSL_CERT_FILE` names
another.

## Checking a download

`SHA256SUMS` on each release covers every file. Each release also carries `kwikibot-<version>.spdx.json`,
the SPDX bill of materials of the repository's dependencies, and GitHub attests where every file was built
and which SBOM goes with it. This checks a download:

```bash
gh attestation verify kwikibot_1.5.0_amd64.deb --repo fenakhay/kwikibot
```

## Shell completion

The Linux packages install the bash and fish completions and a manual page, `man kwikibot`, and Homebrew
installs the completions. For any other install, `kwikibot completion bash`, `zsh` or `fish` prints the
script. For zsh, add this to `~/.zshrc`, since the script sets up completion itself and is not one to put
on `fpath`:

```bash
source <(kwikibot completion zsh)
```
