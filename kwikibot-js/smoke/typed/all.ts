const PROGRAMS = [
  "pages_edits",
  "listings",
  "revisions_logs",
  "users",
  "files",
  "meta_render",
  "extensions",
  "wikibase",
  "lexemes",
  "constraints",
  "wikitext",
  "tables",
  "titles_model",
  "bot_runs",
  "resume",
  "reports",
  "fixes_messages",
  "fleet",
  "dumps",
  "connection_login",
  "streams",
  "pageviews",
  "lift_wing",
  "metrics",
  "testing",
  "cassettes",
  "literals",
  "entry_points",
] as const;

for (const name of PROGRAMS) {
  await import(`./${name}.js`);
}

console.log(`typed: ${PROGRAMS.length} programs ran`);
