import assert from "node:assert/strict";
import { existsSync, mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { BotPassword, connectWith } from "kwikibot";
import { type ConnectOptions } from "kwikibot/client";
import { Cassette } from "kwikibot/testing";
import { FakeSite, QUICK } from "./support.js";

const CONTACT = "https://example.org/typed";
const LOGIN = new BotPassword("TestBot", "task", "secret");

const VOLCANO = {
  query: {
    pages: [
      {
        pageid: 1,
        ns: 0,
        title: "Volcano",
        revisions: [{ revid: 7, timestamp: "2026-08-31T21:43:26Z", slots: { main: { content: "ash" } } }],
      },
    ],
  },
};

async function session(cassette: Cassette): Promise<Array<string | number | undefined>> {
  const options: ConnectOptions = { ...QUICK, login: LOGIN, cassette };
  const wiki = await connectWith("test.example.org", CONTACT, options);
  try {
    const page = await wiki.page("Volcano");
    return [wiki.user.name, page?.text, page?.revision];
  } finally {
    wiki.close();
  }
}

async function recordedThenReplayed(): Promise<void> {
  const directory = mkdtempSync(join(tmpdir(), "kwikibot-typed-cassette-"));
  const path = join(directory, "session.json");
  const site = new FakeSite({ "info|revisions": VOLCANO });
  const restore = site.install();
  let recorded: Array<string | number | undefined>;
  try {
    const recorder = Cassette.record(path);
    assert.equal(recorder.path, path);
    assert.equal(recorder.isRecording, true);
    recorded = await session(recorder);
    await recorder.save();
    recorder.close();
  } finally {
    restore();
  }
  assert.deepEqual(recorded, ["TestBot", "ash", 7]);
  const asked = site.requests.length;

  const player = Cassette.replay(path);
  assert.equal(player.isRecording, false);
  assert.deepEqual(await session(player), recorded);
  player.close();
  assert.equal(site.requests.length, asked);

  const text = readFileSync(path, "utf8");
  assert.ok(!text.includes('"secret"'));
  assert.ok(!text.includes("lgpassword"));
  assert.ok(text.includes('"logintoken": "[redacted]+\\\\"'));

  const again = Cassette.auto(path);
  assert.equal(again.isRecording, false);
  again.close();
  const fresh = Cassette.auto(join(directory, "fresh.json"));
  assert.equal(fresh.isRecording, true);
  await fresh.save();
  fresh.close();
  assert.ok(existsSync(join(directory, "fresh.json")));
  rmSync(directory, { recursive: true, force: true });
}

await recordedThenReplayed();

console.log("cassettes: a session recorded through fetch replayed without it");
