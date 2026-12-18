import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { Worker } from "node:worker_threads";
import { gzipSync } from "node:zlib";
import { describeError } from "kwikibot";
import {
  availableDumpWorkers,
  CachedDump,
  cachedDumps,
  type DumpBlobOptions,
  dumpDates,
  type DumpFile,
  DumpNamespace,
  DumpPage,
  dumpPages,
  dumpPagesById,
  dumpPagesByTitle,
  dumpPagesOf,
  dumpPagesOfBlob,
  dumpPagesOfBlobByTitle,
  DumpProgress,
  DumpRelease,
  type DumpRevisions,
  type DumpSet,
  DumpSiteInfo,
  dumpSiteInfo,
  dumpSiteInfoOf,
  dumpSiteInfoOfBlob,
  fetchDump,
  type FetchDumpOptions,
  findDump,
  type KwikibotWorker,
  latestDump,
  pruneDumps,
  type PruneDumpsOptions,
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
const MULTISTREAM_INDEX_BZIP2 =
  "QlpoOTFBWSZTWegCPTcAAAXfgAAQQAB/UCgEBBA2DAEAIABUNQAAD1NAlU/VPUaaaaepmo00QKByY8hISKDjaVOhDAiv0m1m/lqAfggghHp4dA+LuSKcKEh0AR6bgA==";
const CONTACT = "https://example.org/typed";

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

  await cachedReleases();
} finally {
  rmSync(directory, { recursive: true, force: true });
}

function sum(algorithm: "sha1" | "sha256", data: Uint8Array): string {
  return createHash(algorithm).update(data).digest("hex");
}

/**
 * Lists, fetches, reads, checks, prunes and removes releases, against a dump server behind a stubbed `fetch`
 * that has one content export of `w` and one multistream dump of it, into a cache in a scratch directory.
 */
async function cachedReleases(): Promise<void> {
  const exportName = "w-2026-11-01-p1p5.xml.bz2";
  const exported = Buffer.from(BZIP2, "base64");
  const streamName = "w-20261101-pages-articles-multistream.xml.bz2";
  const indexName = "w-20261101-pages-articles-multistream-index.txt.bz2";
  const stream = Buffer.from(MULTISTREAM, "base64");
  const index = Buffer.from(MULTISTREAM_INDEX_BZIP2, "base64");
  const exports = "/other/mediawiki_content_current/w/";
  const release = `${exports}2026-11-01/xml/bzip2/`;
  const status = {
    jobs: {
      articlesmultistreamdumprecombine: {
        status: "done",
        files: {
          [streamName]: { size: stream.length, sha1: sum("sha1", stream) },
          [indexName]: { size: index.length, sha1: sum("sha1", index) },
        },
      },
    },
  };
  const routes: Record<string, string | Uint8Array> = {
    [exports]: `<a href="2026-11-01/">2026-11-01/</a>`,
    [`${release}SHA256SUMS`]: `${sum("sha256", exported)}  ${exportName}\n`,
    [release]: `<a href="${exportName}">${exportName}</a>   08-Nov-2026 09:22   ${exported.length}`,
    [`${release}${exportName}`]: exported,
    "/w/": `<a href="20261101/">20261101/</a>`,
    "/w/20261101/dumpstatus.json": JSON.stringify(status),
    [`/w/20261101/${streamName}`]: stream,
    [`/w/20261101/${indexName}`]: index,
  };
  const asked: string[] = [];
  const original = globalThis.fetch;
  globalThis.fetch = async (input: string | URL | Request): Promise<Response> => {
    const url = new URL(input instanceof Request ? input.url : input.toString());
    asked.push(url.href);
    const body = routes[url.pathname];
    if (body === undefined) return new Response("", { status: 404 });
    const data = new Uint8Array(typeof body === "string" ? new TextEncoder().encode(body) : body);
    return new Response(data, { status: 200, headers: { "Content-Length": String(data.length) } });
  };
  const cache = join(directory, "cache");
  try {
    const dates: string[] = assertArray(await dumpDates("w", CONTACT));
    assert.deepEqual(dates, ["2026-11-01"]);
    const sets: DumpSet[] = ["current", "history", "articles", "multistream"];
    assert.deepEqual(await dumpDates("w", CONTACT, sets[3]), ["2026-11-01"]);
    const latest = await latestDump("w", CONTACT);
    assert.ok(latest instanceof DumpRelease);
    assert.deepEqual([latest.wiki, latest.set, latest.date, latest.size], ["w", "current", "2026-11-01", exported.length]);
    const file: DumpFile = assertArray(latest.files)[0];
    assert.deepEqual([file.name, file.size, file.sha256, file.sha1], [exportName, exported.length, sum("sha256", exported), null]);
    assert.deepEqual((await latestDump("w", CONTACT, "multistream"))?.files.map((it) => it.sha1), [sum("sha1", stream), sum("sha1", index)]);

    const heard: DumpProgress[] = [];
    const options: FetchDumpOptions = {
      contact: CONTACT,
      set: "current",
      date: "2026-11-01",
      mirror: "https://mirror.example.org",
      connections: 1,
      cache,
      onProgress: (progress) => heard.push(progress),
    };
    const dump: CachedDump = await fetchDump("w", options);
    assert.ok(dump instanceof CachedDump);
    assert.ok(asked.includes(`https://mirror.example.org${release}${exportName}`));
    const last = heard[heard.length - 1];
    assert.ok(last instanceof DumpProgress);
    assert.deepEqual([last.file, last.bytes, last.totalBytes, last.filesDone, last.files], [exportName, exported.length, exported.length, 1, 1]);
    assert.deepEqual([dump.wiki, dump.set, dump.date, dump.isComplete, dump.isReadOnly, dump.size, dump.index], ["w", "current", "2026-11-01", true, false, exported.length, null]);
    assert.ok(dump.directory.startsWith(cache));
    assert.ok(assertArray(dump.files)[0].endsWith(exportName));
    assert.deepEqual(assertArray(dump.missing), []);
    assert.deepEqual((await collect(dump.pages())).map((page) => page.title), ["Volcano", "Talk:Volcano", "Lava"]);
    assert.deepEqual((await collect(dump.pages([0], 1, "latest"))).map((page) => page.title), ["Volcano", "Lava"]);
    assert.equal(dump.siteInfo()?.siteName, "Test");
    assert.throws(() => dump.pagesByTitle(["Lava"]));

    const multistream = await fetchDump("w", { contact: CONTACT, set: "multistream", cache });
    assert.ok(multistream.index?.endsWith(indexName));
    assert.deepEqual((await collect(multistream.pagesByTitle(["zed", "talk:a_b"]))).map((page) => page.title), ["Talk:A b", "Zed"]);
    assert.deepEqual((await collect(multistream.pagesById([4, 1]))).map((page) => page.pageId), [1, 4]);

    assert.deepEqual(assertArray(cachedDumps(cache)).map((it) => it.set).sort(), ["current", "multistream"]);
    assert.equal(findDump("w", "multistream", "20261101", cache)?.directory, multistream.directory);
    assert.equal(findDump("w", "articles", null, cache), null);
    asked.length = 0;
    assert.equal((await fetchDump("w", { contact: CONTACT, cache })).directory, dump.directory);
    assert.ok(!asked.some((url) => url.endsWith(exportName)));

    assert.deepEqual(await dump.verify(), []);
    writeFileSync(dump.files[0], Buffer.alloc(exported.length));
    const checked: DumpProgress[] = [];
    assert.deepEqual(await dump.verify((progress) => checked.push(progress)), [exportName]);
    assert.ok(checked.length > 0);
    assert.equal(findDump("w", null, null, cache), null);

    const pruning: PruneDumpsOptions = { keep: 0, maxBytes: null, dryRun: true, cache };
    assert.deepEqual((await pruneDumps(pruning)).map((it) => it.set).sort(), ["current", "multistream"]);
    await multistream.remove();
    assert.deepEqual(cachedDumps(cache).map((it) => it.set), ["current"]);
    assert.equal((await pruneDumps({ keep: 0, cache })).length, 1);
    assert.deepEqual(cachedDumps(cache), []);
    await assert.rejects(fetchDump("w", { contact: CONTACT, cache, connections: 4 }));
  } finally {
    globalThis.fetch = original;
  }
}

function rejectedDumpShapes(): void {
  // @ts-expect-error a compression nobody has heard of
  void dumpPagesOf(bytes, "zip");
  // @ts-expect-error namespaces are numbers
  void dumpPages("dump.xml", ["0"]);
  // @ts-expect-error revisions are first, latest or all
  void dumpPagesOf(bytes, "none", null, "newest");
  // @ts-expect-error a set is current, history, articles or multistream
  void findDump("w", "stubs");
  // @ts-expect-error a fetch needs a contact
  void fetchDump("w", {});
}
void rejectedDumpShapes;

console.log("dumps: read plain, gzip and bzip2 dumps in memory and from files, on worker threads, and cached releases");
