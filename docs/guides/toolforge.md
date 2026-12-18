# Deploying to Toolforge

[Toolforge](https://wikitech.wikimedia.org/wiki/Portal:Toolforge) is Wikimedia's hosting for bots
and tools. It runs a bot's jar on its `jdk21` image, which runs the Java 21 the library is built
for, and `kwikibot toolforge init` writes the
[`jobs.yaml`](https://wikitech.wikimedia.org/wiki/Help:Toolforge/Running_jobs#Loading_jobs_from_a_YAML_file)
that runs it: on a schedule, all the time, or once.

!!! note "Kotlin only"
    `kwikibot toolforge init` writes a `java -jar` job, for a bot built from Kotlin for the JVM. The
    npm package does not include this.

Deploying takes three steps: build one jar, write the job beside the bot's `kwikibot.toml`, and
load it on Toolforge.

## Build one jar

The jar holds the bot and everything it needs. A task like this in the bot's `build.gradle.kts`
builds it, and `./gradlew fatJar` runs it:

```kotlin
tasks.register<Jar>("fatJar") {
    archiveClassifier.set("all")
    manifest { attributes("Main-Class" to "com.example.MyBotKt") }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().map { zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
}
```

`Main-Class` names the class holding the bot's `main`, such as one that calls `botMain` (see
[Writing a bot](writing-a-bot.md)). The `exclude` drops the signature files of signed
dependencies, which no longer match once their classes are in another jar.

## Write the job

Run `kwikibot toolforge init` beside the bot's `kwikibot.toml`:

```
$ kwikibot toolforge init --name oldtonew --jar mybot-all.jar --schedule @daily --state state \
    --mem 1Gi --java-option -XX:MaxRAMPercentage=75 --args --save --args transcludes:Template:old
wrote jobs.yaml
Create the envvars the credentials are read from; each command asks for its value:
  toolforge envvars create KWIKIBOT_PASSWORD
Then load the job from the tool's home directory:
  toolforge jobs load jobs.yaml
$ cat jobs.yaml
- name: "oldtonew"
  command: "java '-XX:MaxRAMPercentage=75' -jar mybot-all.jar --state state --resume --save transcludes:Template:old"
  image: "jdk21"
  schedule: "@daily"
  mem: "1Gi"
```

This job runs the bot once a day with `--save transcludes:Template:old`, keeps its state in
`state`, and gives it 1 GiB of memory, three quarters of it for the heap.

## Load it on Toolforge

Copy the jar, `kwikibot.toml` and `jobs.yaml` to the tool's home directory, `become` the tool on
`login.toolforge.org`, and run the lines `kwikibot toolforge init` printed:

```bash
toolforge envvars create KWIKIBOT_PASSWORD
toolforge jobs load jobs.yaml
```

A job starts in the tool's home directory, so the bot finds its `kwikibot.toml` there and `--jar`
is a path relative to it.

## Options

When the job runs:

- `--schedule` takes five cron fields or `@hourly`, `@daily`, `@weekly`, `@monthly` or `@yearly`,
  which Toolforge runs at a time of its choosing within the period.
- `--continuous` runs the bot all the time and starts it again whenever it stops.
- With neither, the job runs once, when it is loaded.

What the bot is given:

- `--state DIR` adds `--state DIR --resume`, so a restarted job or the next scheduled run carries on
  where the last one stopped.
- `--args` are the bot's own arguments, after these; repeat it for each.

What the job may use:

- `--mem` and `--cpu` take Kubernetes quantities such as `1Gi` and `0.5`; Toolforge gives 512Mi and
  0.1 without them.
- The JVM takes a quarter of the memory limit for its heap unless
  `--java-option -XX:MaxRAMPercentage=75` says otherwise.
- `--emails` is `none`, `all`, `onfinish` or `onfailure`: when Toolforge emails the tool's
  maintainers.
- `--mount` is `all` or `none`: whether the job sees Toolforge's shared disk, `/public/dumps` among it.
  The JDK image sees it without being told.

## Reading dumps on Toolforge

Toolforge has Wikimedia's dumps in `/public/dumps/public`, the content exports under
`other/mediawiki_content_current/<wiki>/<date>/xml/bzip2/` and the articles dumps under `<wiki>/<date>/`.
kwikibot reads them there: `wikidump:`, `DumpCache.find` and `fetchLatest`, and `kwikibot dump get`, use a
release found complete in `/public/dumps` without downloading or copying anything.

Download nothing that is there. Every tool shares Toolforge's addresses, and with them Wikimedia's limit of
three connections, and the shared disk is not for large files. When a dump has to be downloaded on Toolforge,
it goes to the job's own scratch directory unless `KWIKIBOT_DUMP_CACHE` says otherwise, and `kwikibot dump get`
refuses one over 1 GB without `--allow-large`.

A content export appears a week or more after the 1st of its month, so a monthly job runs after that; a run
before it finds the previous month's:

```yaml
- name: "monthly"
  command: "java -jar bots/monthly.jar --save --state data/monthly --resume wikidump:@0"
  image: "jdk21"
  schedule: "0 4 12 * *"
  mem: "1Gi"
  cpu: "2"
```

`kwikibot toolforge init --name monthly --jar bots/monthly.jar --schedule "0 4 12 * *" --mem 1Gi --cpu 2
--state data/monthly --args --save --args wikidump:@0` writes it. A run whose state has no version of its own
keeps it under the dump's release, so running again on the same month's dump resumes and the next month's
starts afresh. Reading a dump takes about 64 MB of heap on one processor and 128 MB on eight.

## Credentials

The envvar lines name each variable the bot's `kwikibot.toml` reads a secret from, from `--config`
or the search path, and never a value: `toolforge envvars create` asks for it, which keeps it out of
shell history. The command warns when there is no `kwikibot.toml`, or its `[bot] contact` is empty
or still the one `init-config` writes. [Configuration](configuration.md) lists the variables each
login section reads.

## What the file says

Toolforge runs the command through `/bin/sh`. Every word that needs it is in single quotes, a single
quote in it written `'\''`, so nothing in the jar path or the arguments is expanded:
`$TOOL_DATA_DIR` stays as written. Every string in the YAML is double-quoted with its escapes, so
`@daily`, `0.10` or `yes` reads back as the string it is.

`kwikibot toolforge init` writes one job, to a file of its own, refuses to overwrite one without `--force`,
and never adds to an existing `jobs.yaml`. `--output` names another file, and jobs from several
files can be pasted into one list.
