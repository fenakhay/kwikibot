# Testing a bot

A bot's own tests run against a fake wiki held in memory, so they take milliseconds and need no network.
When a test has to see what a real wiki answers, a cassette records the exchange once and replays it offline
after that.

## A test on a fake wiki

This test gives a run one page, saves an edit, and reads back what was saved:

=== "Kotlin"

    ```kotlin
    class VolcanoBotTest {
        @Test
        fun savesTheNewText() = runTest {
            val pages = FakePageService("volcano" to "old")
            val wiki = FakeWiki(pages)

            val report = wiki.botRun(StopPolicy.NONE) {
                source(flowOf(wiki.ref("volcano")))
                transform { page -> Edit(page.text + " more", "adding") }
                dryRun = false
            }

            assertEquals(1, report.saved)
            assertEquals("old more", pages.text("volcano"))
        }
    }
    ```

=== "TypeScript"

    ```typescript
    import assert from "node:assert/strict";
    import { test } from "node:test";
    import { pageSourceOfTitles, STOP_POLICY_NONE } from "kwikibot/bot";
    import { createFakeWiki, FakePageService } from "kwikibot/testing";

    test("saves the new text", async () => {
      const pages = new FakePageService({ pages: { Volcano: "old" } });
      const wiki = createFakeWiki({ pages });

      const report = await wiki.botRun({
        source: pageSourceOfTitles(["Volcano"]),
        transform: (page) => ({ text: page.text + " more", summary: "adding" }),
        dryRun: false,
        stopPolicy: STOP_POLICY_NONE,
      });

      assert.equal(report.saved, 1);
      assert.equal(pages.text("Volcano"), "old more");
    });
    ```

`FakeWiki` (`createFakeWiki` in TypeScript) is a `Wiki` over the pages a `FakePageService` holds, so
`botRun` and the rest work on it unchanged. `FakePageService` records every edit, which `text` reads back,
and can be told to refuse some.

## What the fake does not do

Only the pages are faked: any other service throws unless the test passes one in, so a test gives the run a
fixed source, as above, or a `lists` of its own. That is deliberate: a fake that answered every listing with
nothing would let a bot that does nothing pass. In TypeScript the fake rejects saying what it does not
implement, such as `lists`, and its `services` option takes them from another wiki, such as one opened with
`globalThis.fetch` stubbed.

`FakeListService` is a listing service seeded from maps, for a test whose bot reads a category, a
template's transclusions, a page's backlinks or links, or a special page: `FakeWiki(pages, lists =
FakeListService(categoryMembers = mapOf("Category:English nouns" to listOf("cat"))))`. A listing it was not
seeded with refuses, as the fake wiki does. `FakePageService.purges` lists the purges a bot asked for.

Two more tools work below the level of pages:

- `MockTransport` answers raw API requests from JSON, for testing at the level of the protocol, and
  `transport.wiki()` is a wiki whose real services answer through it, for one the fakes do not model:
  `FakeWiki(pages, logs = transport.wiki().logs)`. In TypeScript it answers what `wiki.call` sends, given to
  `createFakeWiki` as `transport`.
- `FailOnDeprecation` turns any deprecation warning a wiki sends into a test failure. In TypeScript it is
  `onWarning: failOnDeprecation()` among the options of `connectWith`.

A bot written for a [fleet](many-bots.md) is tested the same way, with a `RecordingContext` over a fake wiki
standing in for the fleet.

## Recording a real wiki with a cassette

A test can also run against a real wiki once and offline after that. A `Cassette` records what the client
sends and what comes back, logging in and uploads included, then answers the same requests from its file:

=== "Kotlin"

    ```kotlin
    @Test
    fun savesOnTheTestWiki() = runTest {
        val cassette = Cassette.auto(Path("src/jvmTest/resources/cassettes/save.json"))
        WikiClient(config, credentials, engine = cassette.engine()).use { client ->
            val wiki = client.wiki(ApiEndpoint("test.wikipedia.org"))
            val saved = wiki.pages.edit(wiki.ref("Sandbox")) { text = "Hello."; summary = "test" }
            assertIs<EditOutcome.Saved>(saved)
        }
        cassette.save()
        cassette.close()
    }
    ```

=== "TypeScript"

    ```typescript
    import assert from "node:assert/strict";
    import { test } from "node:test";
    import { connectWith } from "kwikibot";
    import { Cassette } from "kwikibot/testing";

    test("saves on the test wiki", async () => {
      const cassette = Cassette.auto("test/cassettes/save.json");
      const wiki = await connectWith("test.wikipedia.org", contact, { login, cassette });
      try {
        const saved = await wiki.edit("Sandbox", "Hello.", "test");
        assert.equal(saved.status, "saved");
      } finally {
        wiki.close();
      }
      await cassette.save();
      cassette.close();
    });
    ```

In Kotlin a cassette is an HTTP engine, given to `WikiClient` as `engine`. In TypeScript it is the
`cassette` option of `connectWith`, and works in Node.

`Cassette.auto` records when the file does not exist and replays when it does; `record` and `replay` choose
one. Run the test once with the network to write the file; later runs replay it.

### How requests are matched

A request is matched on its method, URL and parameters, in any order, leaving out the ones that change from
run to run: `maxlag`, `origin`, `curtimestamp`, passwords and every `*token`. The same request asked twice
gets its recorded answers in turn, and one with no answer fails with an `AssertionError` naming the recorded
request nearest to it.

### What the file holds

The file is JSON that diffs well and holds no secret: no passwords, no request headers, so no
`Authorization` or cookies, no `Set-Cookie`, a token in an answer written as `[redacted]+\`, and an uploaded
file kept as its size and SHA-256. An anonymous session is named by the address it came from; the file, and
the client while recording, have `192.0.2.1` in its place. A cassette closed without `save` writes nothing, so a failed recording
leaves no file behind. Event streams cannot be recorded.
