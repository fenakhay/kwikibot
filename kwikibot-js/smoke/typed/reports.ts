import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { type PageEdit } from "kwikibot";
import {
  createCommonOptions,
  createRunReport,
  pageSourceOfTitles,
  parseCommonOptions,
  type ReportFormat,
  RunReporter,
  type RunReportOptions,
} from "kwikibot/bot";
import { createFakeWiki, FakePageService } from "kwikibot/testing";

function directory(): string {
  return mkdtempSync(join(tmpdir(), "kwikibot-typed-reports-"));
}

const tidy = (page: { title: string; text: string }): PageEdit | null => {
  if (page.title === "Etna") return null;
  return { text: `${page.text}\n[[Category:Volcanoes]]`, summary: "adding a <category>" };
};

async function aReportShowsEachEditAndEscapesWhatItQuotes(): Promise<void> {
  const pages = new FakePageService({ pages: { Volcano: "ash", Etna: "lava", "Rock''n''roll": "riff" } });
  const wiki = createFakeWiki({ pages });
  const where = directory();
  try {
    const formats: ReportFormat[] = ["wikitext", "markdown", "html"];
    const reports: RunReporter[] = formats.map((format) => {
      const options: RunReportOptions = { format, maxDiffs: 1, context: 1, title: "Trial", namespaces: wiki.namespaces };
      return createRunReport(options);
    });
    const report = await wiki.botRun({
      source: pageSourceOfTitles(["Volcano", "Etna", "Rock''n''roll", "Atlantis"]),
      transform: tidy,
      onOutcome: (outcome) => reports.forEach((it) => it.record(outcome)),
      onFinished: (finished) => reports.forEach((it) => it.finish(finished)),
    });
    assert.equal(report.pending, 2);

    const [wikitext, markdown, html] = reports.map((it) => it.text());
    assert.match(wikitext, /^== <nowiki>Trial<\/nowiki> ==\n/);
    assert.match(wikitext, /\[\[:Rock&#39;&#39;n&#39;&#39;roll\|<nowiki>Rock''n''roll<\/nowiki>\]\]/);
    assert.match(wikitext, /<nowiki>adding a &lt;category><\/nowiki>/);
    assert.match(wikitext, /<syntaxhighlight lang="diff">/);
    assert.match(wikitext, /1 more page changed, not shown here:\n\* \[\[:Volcano/);
    assert.match(markdown, /\| Rock''n''roll \| would change \| adding a \\<category\\> \| — \|/);
    assert.match(markdown, /- Atlantis: page does not exist/);
    assert.match(html, /<meta charset="utf-8">/);
    assert.match(html, /adding a &lt;category&gt;/);
    assert.doesNotMatch(html, /<script/i);

    const file = join(where, "trial.html");
    reports[2].write(file);
    assert.equal(readFileSync(file, "utf8"), html);
    assert.throws(() => createRunReport({ format: "pdf" as unknown as ReportFormat }), /format cannot be 'pdf'/);
  } finally {
    wiki.close();
    rmSync(where, { recursive: true, force: true });
  }
}

async function theCommonFlagsWriteAReportWhenTheRunEnds(): Promise<void> {
  const parsed = parseCommonOptions(["--report-format", "markdown", "--report", "trial.log"]);
  assert.equal(parsed.options.report, "trial.log");
  const format: ReportFormat | null | undefined = parsed.options.reportFormat;
  assert.equal(format, "markdown");
  assert.throws(() => parseCommonOptions(["--report", "trial.log"]), /--report-format/);
  assert.throws(() => createCommonOptions({ reportFormat: "html" }));

  const where = directory();
  const wiki = createFakeWiki({ pages: new FakePageService({ pages: { Volcano: "ash" } }) });
  try {
    const file = join(where, "reports", "trial.md");
    const common = createCommonOptions({ report: file });
    assert.equal(common.reportFormat, null);
    await wiki.botRun({ source: pageSourceOfTitles(["Volcano"]), transform: tidy, common });
    assert.match(readFileSync(file, "utf8"), /\| Volcano \| would change \| adding a \\<category\\> \| — \|/);
  } finally {
    wiki.close();
    rmSync(where, { recursive: true, force: true });
  }
}

await aReportShowsEachEditAndEscapesWhatItQuotes();
await theCommonFlagsWriteAReportWhenTheRunEnds();
