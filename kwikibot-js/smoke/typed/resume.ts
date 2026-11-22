import assert from "node:assert/strict";
import { existsSync, mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { type PageEdit } from "kwikibot";
import {
  BotReport,
  type BotRunOptions,
  CommonOptions,
  type CommonOptionsInit,
  createCommonOptions,
  createProgress,
  EMPTY_PAGE_SOURCE,
  pageSourceOfTitles,
  parseCommonOptions,
  RunState,
} from "kwikibot/bot";
import { createFakeWiki, FakePageService, type FakeRefusal } from "kwikibot/testing";

const LOCKED: FakeRefusal = { status: "protected", detail: "locked" };

function directory(): string {
  return mkdtempSync(join(tmpdir(), "kwikibot-typed-resume-"));
}

async function aStoppedRunResumesAndRetriesWhatFailed(): Promise<void> {
  let refusing = true;
  const pages = new FakePageService({
    pages: { Volcano: "ash", Etna: "lava", Vesuvius: "pumice" },
    refuse: (title) => (title === "Etna" && refusing ? LOCKED : null),
  });
  const wiki = createFakeWiki({ pages });
  const where = directory();
  const state = new RunState(where);
  try {
    const mark = (page: { text: string }): PageEdit => ({ text: `${page.text}!`, summary: "mark" });
    const first: BotRunOptions = {
      source: pageSourceOfTitles(["Volcano", "Etna", "Vesuvius"]),
      transform: mark,
      dryRun: false,
      readConcurrency: 1,
      state,
      stateVersion: "1",
    };
    const stopped = await wiki.botRun({ ...first, maxEdits: 2 });
    assert.equal(stopped.saved, 1);
    assert.equal(stopped.refused, 1);
    assert.equal(stopped.resumed, 0);
    assert.deepEqual(await state.failedPages(wiki), ["Etna"]);
    assert.match(readFileSync(join(where, "state.json"), "utf8"), /"wiki":"testwiki"/);

    let line = "";
    const progress = createProgress({ total: 3, width: 200, write: (text) => (line += text) });
    let finished: BotReport | undefined;
    const resumed = await wiki.botRun({
      ...first,
      resume: true,
      onOutcome: (outcome) => progress.record(outcome),
      onFinished: (report) => {
        finished = report;
        progress.finishWith(report);
      },
    });
    assert.equal(resumed.resumed, 1);
    assert.equal(finished?.resumed, 1);
    assert.match(resumed.toString(), /resumed=1/);
    assert.match(line, /resumed 1/);
    assert.equal(pages.text("Volcano"), "ash!");

    refusing = false;
    const retried = await wiki.botRun({
      source: EMPTY_PAGE_SOURCE,
      transform: mark,
      dryRun: false,
      state,
      retryFailures: true,
    });
    assert.equal(retried.saved, 1);
    assert.equal(pages.text("Etna"), "lava!");
    assert.deepEqual(await state.failedPages(wiki), []);

    const fresh = await wiki.botRun({ ...first, resume: true, stateVersion: "2" });
    assert.equal(fresh.resumed, 0);
    assert.ok(existsSync(join(where, "previous-1-1", "finished.tsv")));
  } finally {
    state.close();
    wiki.close();
    rmSync(where, { recursive: true, force: true });
  }
}

async function theFlagsRetryFailuresUnderAVersion(): Promise<void> {
  const parsed = parseCommonOptions(["--retry-failures", "--state-version", "2", "--state", "dir"]);
  const options: CommonOptions = parsed.options;
  assert.equal(options.retryFailures, true);
  assert.equal(options.stateVersion, "2");

  const init: CommonOptionsInit = { state: "dir", stateVersion: "3", retryFailures: true };
  const made = createCommonOptions(init);
  assert.deepEqual([made.retryFailures, made.stateVersion], [true, "3"]);
  assert.deepEqual([createCommonOptions().retryFailures, createCommonOptions().stateVersion], [false, null]);
  assert.throws(() => createCommonOptions({ retryFailures: true }));
  assert.throws(() => createCommonOptions({ stateVersion: "1" }));
}

await aStoppedRunResumesAndRetriesWhatFailed();
await theFlagsRetryFailuresUnderAVersion();
