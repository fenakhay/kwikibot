import assert from "node:assert/strict";
import { describeError, type JsonValue } from "kwikibot";
import {
  type CheckConstraintsOptions,
  Constraint,
  type ConstraintPlace,
  ConstraintResult,
  type ConstraintStatus,
  type EntityService,
} from "kwikibot/wikibase";
import { FakeSite, assertArray, assertRecord, withWiki } from "./support.js";

const GENRE = "Q42$0ff4aeeb-4fdb-56cf-5fe9-916e1bbbbc73";
const IMAGE = "Q42$F7E900F6-37B8-433C-A236-32E5CF8A5E20";

function result(property: string, status: string, message?: string): JsonValue {
  const found: { [key: string]: JsonValue } = {
    status,
    property,
    constraint: {
      id: `${property}$C1`,
      type: "Q21510865",
      typeLabel: "value-type constraint",
      link: `//www.wikidata.org/wiki/Property:${property}#${property}$C1`,
      discussLink: `//www.wikidata.org/wiki/Property_talk:${property}`,
    },
  };
  if (message !== undefined) found["message-html"] = message;
  return found;
}

const statements: JsonValue = {
  P136: [
    {
      id: GENRE,
      mainsnak: { hash: "m1", results: [result("P136", "bad-parameters", "The parameter &quot;<a href=\"/wiki/Property:P2309\">relation</a>&quot; must only have a single value.")] },
      qualifiers: { P2315: [{ hash: "q1", results: [result("P2315", "warning", "Not on <ul><li>items</li><li>lexemes</li></ul>")] }] },
      references: [{ hash: "r1", snaks: { P887: [{ hash: "s1", results: [result("P887", "compliance")] }] } }],
    },
  ],
  P18: [{ id: IMAGE, mainsnak: { hash: "m2", results: [] } }],
};

function resultsOf(found: Record<string, ConstraintResult[]>, key: string): ConstraintResult[] {
  return assertArray(found[key] ?? assert.fail(`nothing for ${key}`));
}

async function aConstraintBot(entities: EntityService, site: FakeSite): Promise<void> {
  const last = (): Record<string, string> => {
    const found = site.requests.filter((request) => request.action === "wbcheckconstraints").at(-1);
    assert.ok(found != null, "nobody checked constraints");
    return found;
  };

  const byEntity = assertRecord(await entities.checkConstraints(["Q42", "Q999999999"]));
  assert.equal(last().id, "Q42|Q999999999");
  assert.equal(last().status, "violation|warning|suggestion|bad-parameters");
  assert.deepEqual(Object.keys(byEntity).sort(), ["Q42", "Q999999999"]);
  assert.deepEqual(resultsOf(byEntity, "Q999999999"), []);

  const found = resultsOf(byEntity, "Q42");
  assert.equal(found.length, 3);
  const [main, qualifier, reference] = found;
  assert.ok(main instanceof ConstraintResult && qualifier instanceof ConstraintResult && reference instanceof ConstraintResult);
  const places: ConstraintPlace[] = found.map((it) => it.place);
  assert.deepEqual(places, ["main", "qualifier", "reference"]);
  const statuses: ConstraintStatus[] = found.map((it) => it.status);
  assert.deepEqual(statuses, ["bad-parameters", "warning", "compliance"]);
  assert.equal(main.statementId, GENRE);
  assert.equal(main.property, "P136");
  assert.equal(main.snakProperty, "P136");
  assert.equal(main.message, "The parameter \"relation\" must only have a single value.");
  assert.equal(qualifier.property, "P136");
  assert.equal(qualifier.snakProperty, "P2315");
  assert.equal(qualifier.message, "Not on items, lexemes");
  assert.equal(reference.snakProperty, "P887");
  assert.equal(reference.message, null);

  const constraint: Constraint = main.constraint;
  assert.ok(constraint instanceof Constraint);
  assert.equal(constraint.id, "P136$C1");
  assert.equal(constraint.type, "Q21510865");
  assert.equal(constraint.typeLabel, "value-type constraint");
  assert.equal(constraint.link, "//www.wikidata.org/wiki/Property:P136#P136$C1");

  const everything: CheckConstraintsOptions = { statuses: ["todo", "compliance", "not-in-scope"] };
  const byStatement = assertRecord(await entities.checkStatementConstraints([GENRE, IMAGE], everything));
  assert.equal(last().claimid, `${GENRE}|${IMAGE}`);
  assert.equal(last().status, "compliance|not-in-scope|todo");
  assert.equal(resultsOf(byStatement, GENRE).length, 3);
  assert.deepEqual(resultsOf(byStatement, IMAGE), []);
  await entities.checkStatementConstraints([GENRE], { statuses: null });
  assert.equal(last().status, "violation|warning|suggestion|bad-parameters");

  const asked = site.requests.length;
  await assert.rejects(entities.checkConstraints(["Q42"], { statuses: [] }), /at least one status/);
  await assert.rejects(entities.checkConstraints(["Q42"], { statuses: ["unknown"] }), /cannot be asked for/);
  assert.equal(site.requests.length, asked);
}

const byEntityAnswer: JsonValue = { wbcheckconstraints: { Q42: { claims: statements }, Q999999999: { claims: [] } }, success: 1 };
const byStatementAnswer: JsonValue = { wbcheckconstraints: { Q42: { claims: statements } }, success: 1 };
const site = new FakeSite({
  wbcheckconstraints: (params) => (params.id !== undefined ? byEntityAnswer : byStatementAnswer),
});
await withWiki(site, (wiki) => aConstraintBot(wiki.entities, site));

const bare = new FakeSite({
  wbcheckconstraints: { errors: [{ code: "badvalue", module: "main", text: "Unrecognized value for parameter \"action\": wbcheckconstraints." }] },
});
await withWiki(bare, async (wiki) => {
  const failure = await wiki.entities.checkConstraints(["Q42"]).then(
    () => assert.fail("a wiki without WikibaseQualityConstraints checked constraints"),
    (error: unknown) => error,
  );
  assert.equal(describeError(failure)?.kind, "missing-extension");
  assert.equal(describeError(failure)?.extension, "WikibaseQualityConstraints");
});

console.log("constraints: checks are read by entity and by statement, on main snaks, qualifiers and references");
