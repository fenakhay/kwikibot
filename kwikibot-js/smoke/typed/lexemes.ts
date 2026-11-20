import assert from "node:assert/strict";
import { BotPassword, describeError, type JsonValue } from "kwikibot";
import {
  type AddFormOptions,
  type AddSenseOptions,
  claim,
  type EditFormOptions,
  type EditSenseOptions,
  type EntityEditOptions,
  type EntityService,
  LexemeForm,
  LexemeSense,
  noValueSnak,
  SavedForm,
  SavedSense,
} from "kwikibot/wikibase";
import { FakeSite, assertArray, assertRecord, withWiki } from "./support.js";

async function aLexemeBot(entities: EntityService, site: FakeSite): Promise<void> {
  const last = (action: string): Record<string, string> => {
    const found = site.requests.filter((request) => request.action === action).at(-1);
    assert.ok(found != null, `nobody asked for ${action}`);
    return found;
  };
  const dataOf = (action: string): JsonValue => JSON.parse(last(action).data ?? "");

  const word: EntityEditOptions = {
    lemmas: { "en-gb": "colour", "en-us": "color" },
    lexemeLanguage: "Q1860",
    lexicalCategory: "Q1084",
  };
  const created = await entities.create("lexeme", word);
  assert.equal(created.id, "L7");
  assert.equal(last("wbeditentity").new, "lexeme");
  assert.deepEqual(dataOf("wbeditentity"), {
    lemmas: { "en-gb": { language: "en-gb", value: "colour" }, "en-us": { language: "en-us", value: "color" } },
    language: "Q1860",
    lexicalCategory: "Q1084",
  });
  const unset = await entities.edit("L7", { lemmas: null, lexemeLanguage: null, lexicalCategory: null, labels: { en: "x" } });
  assert.equal(unset.id, "L7");
  const writes = site.requests.length;
  await assert.rejects(entities.create("lexeme", { lemmas: { en: "colour" } }), /needs a language/);
  await assert.rejects(entities.edit("Q7", { lexicalCategory: "Q1084" }), /only a lexeme/);
  assert.equal(site.requests.length, writes);

  const formOptions: AddFormOptions = {
    grammaticalFeatures: ["Q146786"],
    statements: { P18: [claim(noValueSnak("P18"))] },
    baseRevision: 11,
  };
  const added: SavedForm = await entities.addForm("L7", { "en-gb": "colours" }, formOptions);
  assert.ok(added instanceof SavedForm);
  assert.equal(added.revision, 12);
  assert.ok(added.form instanceof LexemeForm);
  assert.equal(added.form.id, "L7-F2");
  assert.equal(assertRecord(added.form.representations)["en-gb"]?.value, "colours");
  assert.deepEqual(assertArray(added.form.grammaticalFeatures), ["Q146786"]);
  assert.deepEqual(Object.keys(assertRecord(added.form.statements)), []);
  const sent = last("wbladdform");
  assert.equal(sent.lexemeId, "L7");
  assert.equal(sent.baserevid, "11");
  assert.equal(sent.bot, "1");
  assert.equal(sent.summary, undefined);
  assert.deepEqual(dataOf("wbladdform"), {
    representations: { "en-gb": { language: "en-gb", value: "colours" } },
    grammaticalFeatures: ["Q146786"],
    claims: { P18: [{ mainsnak: { snaktype: "novalue", property: "P18" }, type: "statement", rank: "normal" }] },
  });
  await entities.addForm("L7", { en: "colors" });
  await entities.addForm("L7", { en: "colors" }, { grammaticalFeatures: null, statements: null, baseRevision: null });
  assert.deepEqual(dataOf("wbladdform"), { representations: { en: { language: "en", value: "colors" } } });

  const formEdit: EditFormOptions = {
    representations: { "en-gb": "colours" },
    grammaticalFeatures: [],
    removeRepresentations: ["en-us"],
    baseRevision: 12,
  };
  const edited = await entities.editForm("L7-F2", formEdit);
  assert.equal(edited.form.id, "L7-F2");
  assert.equal(last("wbleditformelements").formId, "L7-F2");
  assert.equal(last("wbleditformelements").baserevid, "12");
  assert.deepEqual(dataOf("wbleditformelements"), {
    representations: { "en-gb": { language: "en-gb", value: "colours" }, "en-us": { language: "en-us", remove: "" } },
    grammaticalFeatures: [],
  });
  await assert.rejects(entities.editForm("L7-F2", {}), /has to change something/);
  await assert.rejects(entities.editForm("L7-S1", { removeRepresentations: ["en"] }), /is not a form/);

  assert.equal(await entities.removeForm("L7-F2", 13), 14);
  assert.equal(last("wblremoveform").id, "L7-F2");
  assert.equal(last("wblremoveform").baserevid, "13");
  assert.equal(await entities.removeForm("L7-F3"), 14);

  const senseOptions: AddSenseOptions = { statements: { P18: [claim(noValueSnak("P18"))] }, baseRevision: 14 };
  const sense: SavedSense = await entities.addSense("L7", { en: "a hue" }, senseOptions);
  assert.ok(sense instanceof SavedSense);
  assert.equal(sense.revision, 15);
  assert.ok(sense.sense instanceof LexemeSense);
  assert.equal(sense.sense.id, "L7-S1");
  assert.equal(assertRecord(sense.sense.glosses).en?.value, "a hue");
  assert.equal(last("wbladdsense").lexemeId, "L7");
  assert.equal(last("wbladdsense").baserevid, "14");
  await entities.addSense("L7", { en: "a hue" });
  assert.deepEqual(dataOf("wbladdsense"), { glosses: { en: { language: "en", value: "a hue" } } });
  await assert.rejects(entities.addSense("L7", { en: " " }), /cannot be blank/);

  const senseEdit: EditSenseOptions = { glosses: { en: "a hue" }, removeGlosses: ["de"], baseRevision: 15 };
  const glossed = await entities.editSense("L7-S1", senseEdit);
  assert.equal(glossed.sense.id, "L7-S1");
  assert.equal(last("wbleditsenseelements").senseId, "L7-S1");
  assert.deepEqual(dataOf("wbleditsenseelements"), {
    glosses: { en: { language: "en", value: "a hue" }, de: { language: "de", remove: "" } },
  });

  assert.equal(await entities.removeSense("L7-S1", 16), 16);
  assert.equal(last("wblremovesense").id, "L7-S1");
  assert.equal(await entities.removeSense("L7-S2"), 16);

  const onForm = await entities.setStatement("L7-F2", claim(noValueSnak("P18")));
  assert.equal(onForm.property, "P18");
  const guid: string = JSON.parse(last("wbsetclaim").claim ?? "").id;
  assert.match(guid, /^L7-F2\$[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/);
}

const lexeme: JsonValue = { entity: { type: "lexeme", id: "L7", lastrevid: 11 }, success: 1 };
const form: JsonValue = {
  lastrevid: 12,
  success: 1,
  form: {
    id: "L7-F2",
    representations: { "en-gb": { language: "en-gb", value: "colours" } },
    grammaticalFeatures: ["Q146786"],
    claims: [],
  },
};
const sense: JsonValue = {
  lastrevid: 15,
  success: 1,
  sense: { id: "L7-S1", glosses: { en: { language: "en", value: "a hue" } }, claims: [] },
};
const site = new FakeSite({
  wbeditentity: lexeme,
  wbladdform: form,
  wbleditformelements: form,
  wblremoveform: { lastrevid: 14, success: 1 },
  wbladdsense: sense,
  wbleditsenseelements: sense,
  wblremovesense: { lastrevid: 16, success: 1 },
  wbsetclaim: { claim: { mainsnak: { snaktype: "novalue", property: "P18" }, type: "statement", rank: "normal" }, success: 1 },
});
await withWiki(site, (wiki) => aLexemeBot(wiki.entities, site), new BotPassword("Bot", "task", "secret"));

const bare = new FakeSite({
  wbladdform: { errors: [{ code: "badvalue", module: "main", text: "Unrecognized value for parameter \"action\": wbladdform." }] },
});
await withWiki(
  bare,
  async (wiki) => {
    const failure = await wiki.entities.addForm("L7", { en: "colour" }).then(
      () => assert.fail("a wiki without WikibaseLexeme added a form"),
      (error: unknown) => error,
    );
    assert.equal(describeError(failure)?.kind, "missing-extension");
    assert.equal(describeError(failure)?.extension, "WikibaseLexeme");
  },
  new BotPassword("Bot", "task", "secret"),
);

console.log("lexemes: lemmas, forms and senses are written as WikibaseLexeme takes them and read back");
