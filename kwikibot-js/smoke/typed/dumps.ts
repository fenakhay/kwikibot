import assert from "node:assert/strict";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { Worker } from "node:worker_threads";
import { gzipSync } from "node:zlib";
import { describeError } from "kwikibot";
import {
  availableDumpWorkers,
  type DumpBlobOptions,
  DumpNamespace,
  DumpPage,
  dumpPages,
  dumpPagesById,
  dumpPagesByTitle,
  dumpPagesOf,
  dumpPagesOfBlob,
  dumpPagesOfBlobByTitle,
  type DumpRevisions,
  DumpSiteInfo,
  dumpSiteInfo,
  dumpSiteInfoOf,
  dumpSiteInfoOfBlob,
  type KwikibotWorker,
  scanDump,
} from "kwikibot/dumps";
import { assertArray, assertDate, assertNone, collect } from "./support.js";

const XML = [
  "<mediawiki>",
  "<page><title>Volcano</title><ns>0</ns><id>1</id><revision><id>2</id>",
  "<timestamp>2026-10-01T12:00:00Z</timestamp><contributor><username>Alice</username></contributor>",
  "<comment>adding lava</comment><text>lava</text></revision></page>",
  "<page><title>Talk:Volcano</title><ns>1</ns><id>3</id><redirect title=\"Volcano\" /><revision><id>4</id>",
  "<text>#REDIRECT [[Volcano]]</text></revision></page>",
  "</mediawiki>",
].join("");

const BZIP2 =
  "QlpoOTFBWSZTWZ9T9UsAARXf9dAQUQP9nwAEDRA/79/gAAwAAIAgCAACAEAIQAI8AABgABoAAyaAAANAYAAaAAMmgAADQGAAGgADJoAAA0AiimjUyNGKaaaNU80mKPSeiafooaeliCb1UhRWiqeve1oP2etLGYT0/2u9y06PcHt6MoYh5nnpu4vJwZOmePhr38x9oATTY/XU9nfgMPN2ts+OhRoWtniejKda3MhDcy4N7L5P3sbn7aBlaEP8up4OWzDB1upmkcCXzO0wu2/Hs+XVHi/wJhERF7+bGxxZZCCaSNjL59GvfMuSSy8Hwl6Pa9ze72rCQyXGXIwLSIdTAloW3srqaw3ussxCWCY58X46LGL7QnjrzA+4SONzcPuNn48zh6yPJzYue9m59WGHhY1AeI2Ojm37mHkm4JhiI7ZI0O4e2Sg0GHkOENGj2WjKZ0U2EubpbSU7C9df0TEqN44OBDCy/UCwdC8a7kkL21cjeBkmof248Gq6F2hmNgGfraNXWPoMj1NzUTGgxeMS1KBtq1bgbh6+MHubB933bR2DqZHMctQ87LxODi7Uh07nIcaaDgy1LcBgdqxA5r8DL4NxU69aWWRHFuXa9VZfDsIl0xZM2WHnQcQ/xxaNjtKjDR3Sy0XIdLh8rm5/sdhk4aJ9KH4drZfxYbCKpUH5GnUia3/vz8/PO7CB/Qu5IpwoSE+p+qWAQlpoOTFBWSZTWY7VQPUAAChZkNAQQACgBSbr3cAAAgAIIABIaR6UZNAaG0agaU0wAAACJIIBFSEkEwTlh50v5xVaixXv1tOrhmcvrh4xLZsfydw3QC6kAgXhdyRThQkI7VQPUA==";

const MULTISTREAM =
  "QlpoOTFBWSZTWfVdL5IAAB7bgAAQUAPgFwQAL+/d4DAAprCURTJ6myniDSNpPU9TQSinpAyNAAAAlNUaA0NAAAHitapMU25ye9YpxgwLBiXd3nDOqhD3E0VxqWdPmhmtFSK9UWO5eV2tVdGN7MHEkOMkSfIeiI/fhh5KWC8iSRgQTHsg5iytn5E5daZqNx2ckCV0UH6mxItZKNU3+MQ6SFVMCguRjCI3xWs0IQSpZ0kyYgGcYqrkGRVpCgHg5PsMXivGJU/F3JFOFCQ9V0vkgEJaaDkxQVkmU1miwRJJAAAtX4BQEEAA8BUgAAQANq3dQCAAlQSqfoUAaBoAAqimieo9EDQYIoiLIJQhegkxOzJEWxqj0pTKLuazdaYOlRAhhEHhMmI5GEMO4kQ6WuIkdntiaDVqS3LI2NjQ7nBgVScnBVVYlclLMofkdV7BKV5mh/F3JFOFCQosESSQQlpoOTFBWSZTWaVxTz0AAC1dgFAQQADMFQgEJqXdQCAAlQSqfoiDJoDQ0Aqip6ag/VPSGgYiyIpBKEMkEmfbCIrryRmtbBzU2dKxBK6IhhESxuYCOhhDDjhB0qB6WCpV9GrUluUjQ2NTuYLjcuuolwSloWPyPjJdKWRTyh/F3JFOFCQpXFPPQEJaaDkxQVkmU1mP19tiAAAtX4BQEEAA4xUABAQQJq3dQCAAlQSqfoiAaAAaAVRUw1D0Ro0aHpC5EVQShC9BJppmiK5UR4XXZM55Kt1ayglREQwiJM2KhHQwhhxwg6WhiHpMNmzF8FliVn0yRqbljsdDA4pMX0ooqS4JS1Lj8j0vYJSvKOqH8XckU4UJCP19tiBCWmg5MUFZJlNZ7b5zqgAAAVmAABAAAIAFJioAgCAAIgaGmggGmmgCSxSXWu8XckU4UJDtvnOq";
const MULTISTREAM_INDEX = "208:1:A b\n208:2:Talk:A b\n348:3:C:d\n348:4:Lava\n484:5:Talk:Lava\n484:6:Zed\n";

const bytes = new TextEncoder().encode(XML);
const directory = mkdtempSync(join(tmpdir(), "kwikibot-typed-dump-"));

function describe(page: DumpPage): string {
  return `${page.namespace}:${page.title}#${page.pageId}/${page.revisionId}`;
}

try {
  const workers: number = availableDumpWorkers();
  assert.equal(typeof workers, "number");
  assert.ok(Number.isInteger(workers) && workers >= 1);

  const inMemory: DumpPage[] = assertArray(dumpPagesOf(bytes));
  assert.deepEqual(inMemory.map(describe), ["0:Volcano#1/2", "1:Talk:Volcano#3/4"]);
  const first = inMemory[0];
  const second = inMemory[1];
  assert.ok(first != null && second != null);
  assert.ok(first instanceof DumpPage);

  assert.equal(first.text, "lava");
  assert.equal(first.contributor, "Alice");
  assert.equal(first.comment, "adding lava");
  assert.equal(assertDate(first.timestamp).toISOString(), "2026-10-01T12:00:00.000Z");
  assert.equal(first.isRedirect, false);
  assertNone(first.redirectTarget);
  assert.equal(typeof first.pageId, "number");
  assert.equal(typeof first.revisionId, "number");

  assert.equal(second.isRedirect, true);
  assert.equal(second.redirectTarget, "Volcano");
  assertNone(second.timestamp);
  assertNone(second.contributor);
  assertNone(second.comment);

  assertNone(first.model);
  assertNone(first.parentId);
  assertNone(first.contributorId);
  assertNone(first.sha1);
  assertNone(first.format);
  assert.equal(first.isMinor, false);
  assert.equal(first.isTextDeleted, false);
  assert.equal(first.isCommentDeleted, false);
  assert.equal(first.isContributorDeleted, false);

  const history = new TextEncoder().encode(
    "<mediawiki><page><title>A</title><ns>0</ns><id>1</id><revision><id>2</id><text>one</text></revision>" +
      "<revision><id>3</id><parentid>2</parentid><text>two</text></revision></page></mediawiki>",
  );
  assert.deepEqual(dumpPagesOf(history).map((page) => page.text), ["two"]);
  assert.deepEqual(dumpPagesOf(history, "none", null, "first").map((page) => page.text), ["one"]);
  const every: DumpRevisions = "all";
  assert.deepEqual(dumpPagesOf(history, "none", null, every).map((page) => page.text), ["one", "two"]);
  const parent: number | null = dumpPagesOf(history)[0]?.parentId ?? null;
  assert.equal(parent, 2);

  assert.equal(first.inNamespaces([0, 1]), true);
  assert.equal(first.inNamespaces([1]), false);
  assert.equal(first.inNamespaces([]), true);

  assert.deepEqual(dumpPagesOf(bytes, "none", [1]).map((page) => page.title), ["Talk:Volcano"]);
  assert.deepEqual(dumpPagesOf(bytes, "none", null).map((page) => page.title), ["Volcano", "Talk:Volcano"]);
  assert.deepEqual(dumpPagesOf(gzipSync(bytes), "gzip").map((page) => page.title), ["Volcano", "Talk:Volcano"]);
  const compressed = Buffer.from(BZIP2, "base64");
  assert.deepEqual(dumpPagesOf(compressed, "bzip2").map((page) => page.title), ["Volcano", "Talk:Volcano", "Lava"]);

  const plainFile = join(directory, "dump.xml");
  const gzipFile = join(directory, "dump.xml.gz");
  const bzipFile = join(directory, "dump.xml.bz2");
  writeFileSync(plainFile, bytes);
  writeFileSync(gzipFile, gzipSync(bytes));
  writeFileSync(bzipFile, compressed);

  const site: DumpSiteInfo | null | undefined = dumpSiteInfoOf(
    new TextEncoder().encode(
      '<mediawiki version="0.11" xml:lang="en"><siteinfo><sitename>Test</sitename><dbname>testwiki</dbname>' +
        "<base>https://test.example.org/wiki/Main_Page</base><generator>MediaWiki 1.45</generator>" +
        '<case>first-letter</case><namespaces>' +
        '<namespace key="1" case="first-letter">Talk</namespace></namespaces></siteinfo></mediawiki>',
    ),
  );
  assert.ok(site instanceof DumpSiteInfo);
  assert.equal(site.siteName, "Test");
  assert.equal(site.case, "first-letter");
  assert.equal(site.schemaVersion, "0.11");
  assert.equal(site.dbName, "testwiki");
  assert.equal(site.base, "https://test.example.org/wiki/Main_Page");
  assert.equal(site.generator, "MediaWiki 1.45");
  assert.equal(site.language, "en");
  const talk = site.namespaces[0];
  assert.ok(talk instanceof DumpNamespace);
  assert.equal(talk.case, "first-letter");
  assert.deepEqual(site.namespaces.map((namespace) => [namespace.key, namespace.name]), [[1, "Talk"]]);
  assert.equal(site.namespaceMap().byPrefix("talk")?.id, 1);
  assert.equal(dumpSiteInfo(plainFile), null);
  assert.equal(dumpSiteInfo(bzipFile)?.siteName, "Test");

  const multistreamFile = join(directory, "multistream.xml.bz2");
  const indexFile = join(directory, "multistream-index.txt");
  writeFileSync(multistreamFile, Buffer.from(MULTISTREAM, "base64"));
  writeFileSync(indexFile, MULTISTREAM_INDEX);
  const byTitle: DumpPage[] = await collect(dumpPagesByTitle(multistreamFile, indexFile, ["zed", "talk:a_b", "Nowhere"]));
  assert.deepEqual(byTitle.map((page) => page.title), ["Talk:A b", "Zed"]);
  const byId: DumpPage[] = await collect(dumpPagesById(multistreamFile, indexFile, [4, 1], 2));
  assert.deepEqual(byId.map((page) => page.pageId), [1, 4]);
  const byTitleOfBlob: DumpPage[] = await collect(
    dumpPagesOfBlobByTitle(
      new File([Buffer.from(MULTISTREAM, "base64")], "multistream.xml.bz2"),
      new File([MULTISTREAM_INDEX], "multistream-index.txt"),
      ["zed", "talk:a_b", "Nowhere"],
    ),
  );
  assert.deepEqual(byTitleOfBlob.map((page) => page.title), ["Talk:A b", "Zed"]);

  const fromBlob: DumpPage[] = await collect(dumpPagesOfBlob(new Blob([compressed]), { compression: "bzip2" }));
  assert.deepEqual(fromBlob.map((page) => page.title), ["Volcano", "Talk:Volcano", "Lava"]);
  const firstOnly: DumpBlobOptions = { revisions: "first", namespaces: [0], workers: 2 };
  assert.deepEqual((await collect(dumpPagesOfBlob(new Blob([bytes]), firstOnly))).map((page) => page.title), ["Volcano"]);
  assert.equal((await dumpSiteInfoOfBlob(new Blob([compressed]), "bzip2"))?.siteName, "Test");
  const neverStarted: () => KwikibotWorker = () => {
    throw new Error("no worker is started for plain XML");
  };
  await collect(dumpPagesOfBlob(new Blob([bytes]), { createWorker: neverStarted }));
  const started: Worker[] = [];
  const onThread = (): KwikibotWorker => {
    const thread = new Worker(new URL(import.meta.resolve("kwikibot")), { workerData: { kwikibotWorker: true } });
    started.push(thread);
    return {
      postMessage(message, transfer) {
        thread.postMessage(message, transfer);
      },
      addEventListener(type, listener) {
        thread.on(type, (data: unknown) => listener(type === "message" ? { data } : data));
      },
      terminate() {
        void thread.terminate();
      },
    };
  };
  const onThreads: DumpPage[] = await collect(
    dumpPagesOfBlob(new Blob([compressed]), { compression: "bzip2", workers: 2, createWorker: onThread }),
  );
  assert.deepEqual(onThreads.map((page) => page.title), ["Volcano", "Talk:Volcano", "Lava"]);
  assert.ok(started.length > 0);

  const fromPlain: DumpPage[] = await collect(dumpPages(plainFile));
  assert.deepEqual(fromPlain.map(describe), ["0:Volcano#1/2", "1:Talk:Volcano#3/4"]);
  assert.ok(fromPlain[0] instanceof DumpPage);

  const fromGzip = await collect(dumpPages(gzipFile, [0], 1));
  assert.deepEqual(fromGzip.map((page) => page.text), ["lava"]);

  const fromBzip = await collect(dumpPages(bzipFile, null, 2));
  assert.deepEqual(fromBzip.map((page) => page.title), ["Volcano", "Talk:Volcano", "Lava"]);

  let leftEarly = "";
  for await (const page of dumpPages(bzipFile, null, 2)) {
    leftEarly = page.title;
    break;
  }
  assert.equal(leftEarly, "Volcano");

  const synchronously: string[] = [];
  const scanning: Promise<void> = scanDump(plainFile, (page) => {
    synchronously.push(page.title);
  });
  assert.ok(scanning instanceof Promise);
  assert.equal(await scanning, undefined);
  assert.deepEqual(synchronously.sort(), ["Talk:Volcano", "Volcano"]);

  const asynchronously: string[] = [];
  await scanDump(
    bzipFile,
    async (page) => {
      await Promise.resolve();
      asynchronously.push(page.title);
    },
    [0],
    2,
  );
  assert.deepEqual(asynchronously.sort(), ["Lava", "Volcano"]);

  await assert.rejects(
    scanDump(plainFile, () => {
      throw new Error("the bot gave up");
    }),
    /the bot gave up/,
  );

  assert.throws(() => dumpPagesOf(bytes, "gzip"));
  assert.throws(() => dumpPagesOf(bytes, "bzip2"));

  await assert.rejects(collect(dumpPages(join(directory, "absent.xml"))));

  const truncated = new Uint8Array(compressed.subarray(0, compressed.length - 40));
  try {
    dumpPagesOf(truncated, "bzip2");
    assert.fail("a damaged dump read");
  } catch (error) {
    const info = describeError(error);
    assert.ok(info != null);
    assert.equal(info.kind, "dump-format");
    assert.ok(info.dumpProblem === "unexpected-eof" || info.dumpProblem === "bad-checksum" || info.dumpProblem === "bad-data");
  }
} finally {
  rmSync(directory, { recursive: true, force: true });
}

function rejectedDumpShapes(): void {
  // @ts-expect-error a compression nobody has heard of
  void dumpPagesOf(bytes, "zip");
  // @ts-expect-error namespaces are numbers
  void dumpPages("dump.xml", ["0"]);
  // @ts-expect-error revisions are first, latest or all
  void dumpPagesOf(bytes, "none", null, "newest");
}
void rejectedDumpShapes;

console.log("dumps: read plain, gzip and bzip2 dumps in memory and from files, on worker threads");
