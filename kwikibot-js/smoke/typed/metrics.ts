import assert from "node:assert/strict";
import { BotPassword, connectWith } from "kwikibot";
import { type BotReport, pageSourceOfTitles, stopPolicyOf } from "kwikibot/bot";
import { type ListenerOptions } from "kwikibot/client";
import {
  createFleet,
  createMetrics,
  type Fleet,
  HistogramBucket,
  joinListeners,
  type MetricKind,
  Metrics,
  MetricSample,
  MetricsSnapshot,
} from "kwikibot/fleet";
import { FakeSite, QUICK, assertArray, assertRecord } from "./support.js";

const LOGIN = new BotPassword("TestBot", "task", "secret");

function volcano(): FakeSite {
  return new FakeSite({
    "info|revisions": {
      query: {
        pages: [
          {
            pageid: 1,
            ns: 0,
            title: "Volcano",
            revisions: [{ revid: 9001, timestamp: "2026-08-31T21:43:26Z", slots: { main: { content: "ash\n" } } }],
          },
        ],
      },
    },
  });
}

async function aClientsRequestsAreCounted(): Promise<void> {
  const metrics: Metrics = createMetrics();
  assert.ok(metrics instanceof Metrics);
  const site = volcano();
  const restore = site.install();
  let heard = 0;
  const own: ListenerOptions = {
    onResponse: () => {
      heard += 1;
    },
  };
  try {
    const wiki = await connectWith("test.example.org", "https://example.org/typed", {
      ...QUICK,
      listener: joinListeners([metrics.listener, own]),
    });
    try {
      await wiki.page("Volcano");
    } finally {
      wiki.close();
    }
  } finally {
    restore();
  }

  const snapshot: MetricsSnapshot = metrics.snapshot();
  assert.ok(snapshot instanceof MetricsSnapshot);
  const sent = site.requests.length;
  assert.equal(heard, sent);
  assert.equal(snapshot.total("kwikibot_requests_total"), sent);
  assert.ok(snapshot.value("kwikibot_requests_total", { action: "query", kind: "read" }) > 0);
  assert.equal(snapshot.value("kwikibot_requests_total"), 0);

  const samples: MetricSample[] = assertArray(snapshot.samples);
  const counter = samples.find((sample) => sample.name === "kwikibot_requests_total");
  assert.ok(counter instanceof MetricSample);
  const counterKind: MetricKind = counter.kind;
  assert.equal(counterKind, "counter");
  assert.deepEqual(assertRecord(counter.labels), { action: "query", kind: "read" });
  assert.ok(counter.value > 0);
  assert.equal(counter.count, null);
  assert.equal(counter.buckets, null);

  const took = samples.find((sample) => sample.name === "kwikibot_request_seconds");
  assert.ok(took instanceof MetricSample);
  assert.equal(took.kind, "histogram");
  assert.equal(took.count, sent);
  const buckets: HistogramBucket[] = assertArray(took.buckets ?? []);
  const last = buckets[buckets.length - 1];
  assert.ok(last instanceof HistogramBucket);
  assert.equal(last.upperBound, Infinity);
  assert.equal(last.count, sent);

  const text: string = metrics.prometheusText();
  assert.match(text, /^# TYPE kwikibot_requests_total counter$/m);
}

async function aRunsPagesAndStopAreCounted(): Promise<void> {
  const metrics = createMetrics();
  const site = volcano();
  const restore = site.install();
  const reports: BotReport[] = [];
  try {
    const wiki = await connectWith("test.example.org", "https://example.org/typed", { ...QUICK, login: LOGIN });
    try {
      await wiki.botRun({
        source: pageSourceOfTitles(["Volcano"]),
        transform: (page) => ({ text: page.text + "!", summary: "louder" }),
        onOutcome: metrics.outcomes(),
        onFinished: metrics.finished(),
      });
      const counted = metrics.finished();
      await wiki.botRun({
        source: pageSourceOfTitles(["Volcano"]),
        dryRun: false,
        transform: (page) => ({ text: page.text + "!", summary: "louder" }),
        stopPolicy: stopPolicyOf(() => false),
        onFinished: (report) => {
          reports.push(report);
          counted(report);
        },
      });
    } finally {
      wiki.close();
    }
  } finally {
    restore();
  }

  const snapshot = metrics.snapshot();
  assert.equal(snapshot.value("kwikibot_pages_total", { outcome: "pending" }), 1);
  assert.equal(snapshot.value("kwikibot_run_stops_total", { reason: "policy" }), 1);
  assert.equal(reports[0]?.stopReason, "policy");
}

async function aFleetsRunsAreCounted(): Promise<void> {
  const metrics = createMetrics();
  const site = volcano();
  const restore = site.install();
  try {
    const fleet: Fleet = await createFleet(
      { server: "test.example.org", contact: "https://example.org/typed", login: LOGIN, stopPage: null },
      [{ id: "quick", run: () => null }],
    );
    try {
      metrics.observe(fleet);
      fleet.start("quick");
      await fleet.idle();
      for (let tries = 0; tries < 200 && metrics.snapshot().total("kwikibot_runs_total") < 1; tries += 1) {
        await new Promise((resolve) => setTimeout(resolve, 1));
      }
    } finally {
      fleet.close();
    }
  } finally {
    restore();
  }

  const snapshot = metrics.snapshot();
  assert.equal(snapshot.value("kwikibot_runs_total", { bot: "quick", status: "done" }), 1);
  const running = snapshot.samples.find((sample) => sample.name === "kwikibot_runs_running");
  assert.equal(running?.kind, "gauge");
  assert.equal(running?.value, 0);
}

await aClientsRequestsAreCounted();
await aRunsPagesAndStopAreCounted();
await aFleetsRunsAreCounted();

console.log("metrics: requests, pages, stops and fleet runs are counted as typed");
