#!/usr/bin/env node

// Deterministically generates docs/reference/lexicons.md from the intentional `description` fields
// in lexicons/app/logdate/**/*.json, lexicons/community/**/*.json, lexicons/activity-streams.json,
// and lexicons/published.json.
//
//   node tools/lexicon-check/generate-docs.mjs          checks docs/reference/lexicons.md for drift
//   node tools/lexicon-check/generate-docs.mjs --write  writes docs/reference/lexicons.md
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { jsonFiles, readJson } from './conformance/load.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const defaultRoot = resolve(here, '../..');

const PUBLIC_RECORDS = new Set(['app.logdate.actor.profile', 'app.logdate.crypto.keyDeclaration']);

const SHAREABLE_PREFIXES = [
  'app.logdate.share.',
  'app.logdate.space.groupProfile',
  'app.logdate.space.member',
];

function splitTableRow(line) {
  const cells = [];
  let current = '';
  for (let i = 0; i < line.length; i++) {
    if (line[i] === '\\' && line[i + 1] === '|') {
      current += '\\|';
      i++;
    } else if (line[i] === '|') {
      cells.push(current.trim());
      current = '';
    } else {
      current += line[i];
    }
  }
  cells.push(current.trim());
  // Drop empty sentinels from the leading and trailing pipe characters.
  return cells.slice(1, -1);
}

function alignMarkdownTables(lines) {
  const result = [];
  for (let i = 0; i < lines.length;) {
    if (!lines[i].startsWith('|')) {
      result.push(lines[i++]);
      continue;
    }
    const block = [];
    while (i < lines.length && lines[i].startsWith('|')) block.push(lines[i++]);
    const rows = block.map(splitTableRow);
    const colCount = rows[0].length;
    const widths = Array.from({ length: colCount }, (_, col) =>
      Math.max(3, ...rows.map((row, r) => (r === 1 ? 3 : (row[col] ?? '').length))),
    );
    rows.forEach((row, r) => {
      const padded = widths.map((w, col) => (r === 1 ? '-'.repeat(w) : (row[col] ?? '').padEnd(w)));
      result.push(`| ${padded.join(' | ')} |`);
    });
  }
  return result;
}

function cleanText(value) {
  return String(value ?? '')
    .replace(/\s+/g, ' ')
    .replace(/\|/g, '\\|')
    .trim();
}

function classifyRecord(nsid) {
  if (PUBLIC_RECORDS.has(nsid)) return 'Publishable (public repository)';
  if (SHAREABLE_PREFIXES.some((prefix) => nsid === prefix || nsid.startsWith(prefix))) {
    return 'Shareable (shared space)';
  }
  return 'Private only (personal space, sealed)';
}

function describeType(prop) {
  if (!prop || typeof prop !== 'object') return 'unknown';
  if (prop.type === 'ref') return `\`${prop.ref}\``;
  if (prop.type === 'union')
    return `union (${(prop.refs ?? []).map((r) => `\`${r}\``).join(', ')})`;
  if (prop.type === 'array') return `array of ${describeType(prop.items)}`;
  if (prop.format) return `${prop.type} (\`${prop.format}\`)`;
  return prop.type;
}

function renderPropertyTable(objectDef) {
  const props = objectDef?.properties;
  if (!props || Object.keys(props).length === 0) return '';
  const required = new Set(objectDef.required ?? []);
  const lines = ['| Field | Type | Required | Description |', '| --- | --- | --- | --- |'];
  for (const [name, prop] of Object.entries(props)) {
    const desc =
      cleanText(prop.description) ||
      (prop.knownValues
        ? `Known values: ${prop.knownValues.map((v) => `\`${v}\``).join(', ')}.`
        : '—');
    lines.push(
      `| \`${name}\` | ${describeType(prop)} | ${required.has(name) ? 'Yes' : 'No'} | ${desc} |`,
    );
  }
  return lines.join('\n');
}

function renderPermission(permission) {
  const parts = [`resource: \`${permission.resource}\``];
  if (permission.spaceType) parts.push(`spaceType: \`${permission.spaceType}\``);
  if (permission.authority) parts.push(`authority: \`${permission.authority}\``);
  if (permission.collection)
    parts.push(`collection: ${permission.collection.map((c) => `\`${c}\``).join(', ')}`);
  if (permission.lxm) parts.push(`lxm: ${permission.lxm.map((m) => `\`${m}\``).join(', ')}`);
  if (permission.action)
    parts.push(`action: ${permission.action.map((a) => `\`${a}\``).join(', ')}`);
  if (permission.manage)
    parts.push(`manage: ${permission.manage.map((m) => `\`${m}\``).join(', ')}`);
  if (permission.inheritAud) parts.push('`inheritAud: true`');
  return `- ${parts.join('; ')}`;
}

export async function generateLexiconDocs(root = defaultRoot) {
  const lexiconRoot = join(root, 'lexicons');
  const mapping = await readJson(join(lexiconRoot, 'activity-streams.json'));
  const { published = [] } = await readJson(join(lexiconRoot, 'published.json'));
  const publishedSet = new Set(published);

  const ownPaths = await jsonFiles(join(lexiconRoot, 'app/logdate'));
  const communityPaths = await jsonFiles(join(lexiconRoot, 'community'));

  const ownDocs = [];
  for (const path of ownPaths) {
    ownDocs.push({ path: relative(root, path), doc: await readJson(path) });
  }
  ownDocs.sort((a, b) => a.doc.id.localeCompare(b.doc.id));

  const communityDocs = [];
  for (const path of communityPaths) {
    communityDocs.push({ path: relative(root, path), doc: await readJson(path) });
  }
  communityDocs.sort((a, b) => a.doc.id.localeCompare(b.doc.id));

  const records = ownDocs.filter(({ doc }) => doc.defs?.main?.type === 'record');
  const spaces = ownDocs.filter(({ doc }) => doc.defs?.main?.type === 'space');
  const permissionSets = ownDocs.filter(({ doc }) => doc.defs?.main?.type === 'permission-set');
  const proceduresAndQueries = ownDocs.filter(({ doc }) =>
    ['query', 'procedure', 'subscription'].includes(doc.defs?.main?.type),
  );
  const sharedDefs = ownDocs.filter(
    ({ doc }) =>
      !['record', 'space', 'permission-set', 'query', 'procedure', 'subscription'].includes(
        doc.defs?.main?.type,
      ),
  );

  const out = [];
  out.push('# LogDate lexicons');
  out.push('');
  out.push(
    '<!-- Generated by tools/lexicon-check/generate-docs.mjs. Do not edit by hand; run `./run lexicons:docs`. -->',
  );
  out.push('');
  out.push(
    'This reference documents every [Lexicon](https://atproto.com/specs/lexicon) schema in `lexicons/`. ' +
      'Every description comes from the schema files under `lexicons/app/logdate/`, `lexicons/community/`, ' +
      'and the Activity Streams 2.0 mapping in `lexicons/activity-streams.json`. ' +
      `Currently ${publishedSet.size} schema(s) are listed in \`lexicons/published.json\`; unlisted \`app.logdate.*\` schemas are drafts.`,
  );
  out.push('');
  out.push('## How to read the classification');
  out.push('');
  out.push('Each LogDate record type belongs to one visibility class:');
  out.push('');
  out.push(
    "- **Private only (personal space, sealed):** Stored as an `app.logdate.crypto.sealed` envelope in the owner's personal space. Only the owner's devices decrypt it.",
  );
  out.push(
    '- **Shareable (shared space):** Written to a circle or group shared space only when the person shares it. Never written to the public repository.',
  );
  out.push(
    '- **Publishable (public repository):** Allowed in the signed public repository when the account has a public identity and meets `PublicRepoPolicy` requirements.',
  );
  out.push('');
  out.push('## Record types');
  out.push('');
  out.push('| NSID | Key | Status | Classification | Description |');
  out.push('| --- | --- | --- | --- | --- |');
  for (const { doc } of records) {
    const status = publishedSet.has(doc.id) ? 'Published' : 'Draft';
    out.push(
      `| \`${doc.id}\` | \`${doc.defs.main.key}\` | ${status} | ${classifyRecord(doc.id)} | ${cleanText(doc.description)} |`,
    );
  }
  out.push('');
  out.push('### Record details');
  out.push('');
  for (const { doc, path } of records) {
    out.push(`#### \`${doc.id}\``);
    out.push('');
    out.push(cleanText(doc.defs.main.description ?? doc.description));
    out.push('');
    out.push(`- **Source:** \`${path}\``);
    out.push(`- **Key:** \`${doc.defs.main.key}\``);
    out.push(`- **Classification:** ${classifyRecord(doc.id)}`);
    out.push(
      `- **Activity Streams 2.0:** ${mapping[doc.id] ? `\`${mapping[doc.id]}\`` : 'None (`null`)'}`,
    );
    const table = renderPropertyTable(doc.defs.main.record);
    if (table) {
      out.push('');
      out.push(table);
    }
    out.push('');
  }

  out.push('## Space declarations');
  out.push('');
  out.push(
    'Space declarations define where sealed records live and what access labels people see when approving apps.',
  );
  out.push('');
  for (const { doc, path } of spaces) {
    const main = doc.defs.main;
    out.push(`### \`${doc.id}\``);
    out.push('');
    out.push(cleanText(main.description ?? doc.description));
    out.push('');
    out.push(`- **Source:** \`${path}\``);
    out.push(`- **Name:** ${cleanText(main.name)}`);
    out.push(`- **Key:** \`${main.key}\``);
    out.push(
      `- **Collections:** ${(main.collections ?? []).map((c) => `\`${c}\``).join(', ') || 'None'}`,
    );
    out.push('');
  }

  out.push('## Permission sets');
  out.push('');
  out.push(
    'Permission sets bundle AT Protocol OAuth scopes (`include:<nsid>`) into named consent prompts.',
  );
  out.push('');
  for (const { doc, path } of permissionSets) {
    const main = doc.defs.main;
    out.push(`### \`${doc.id}\``);
    out.push('');
    out.push(cleanText(doc.description));
    out.push('');
    out.push(`- **Source:** \`${path}\``);
    out.push(`- **Title:** ${cleanText(main.title)}`);
    out.push(`- **Detail:** ${cleanText(main.detail)}`);
    out.push('- **Permissions:**');
    for (const permission of main.permissions ?? []) {
      out.push(`  ${renderPermission(permission)}`);
    }
    out.push('');
  }

  out.push('## Personal space methods');
  out.push('');
  out.push(
    "These XRPC queries and procedures operate on the owner's encrypted personal space under `/xrpc/`.",
  );
  out.push('');
  out.push('| NSID | Kind | Source | Description |');
  out.push('| --- | --- | --- | --- |');
  for (const { doc, path } of proceduresAndQueries) {
    out.push(
      `| \`${doc.id}\` | \`${doc.defs.main.type}\` | \`${path}\` | ${cleanText(doc.defs.main.description ?? doc.description)} |`,
    );
  }
  out.push('');

  if (sharedDefs.length > 0) {
    out.push('## Shared definitions');
    out.push('');
    for (const { doc, path } of sharedDefs) {
      out.push(`### \`${doc.id}\``);
      out.push('');
      out.push(cleanText(doc.description));
      out.push('');
      out.push(`- **Source:** \`${path}\``);
      out.push('');
      out.push('| Definition | Type | Description |');
      out.push('| --- | --- | --- |');
      for (const [defName, def] of Object.entries(doc.defs ?? {})) {
        out.push(`| \`#${defName}\` | \`${def.type}\` | ${cleanText(def.description)} |`);
      }
      out.push('');
    }
  }

  out.push('## Community schemas');
  out.push('');
  out.push(
    'LogDate reuses these community schemas from `lexicons/community/` without modifying their definitions.',
  );
  out.push('');
  out.push('| NSID | Type | Source | Description |');
  out.push('| --- | --- | --- | --- |');
  for (const { doc, path } of communityDocs) {
    const desc = cleanText(doc.description ?? doc.defs?.main?.description);
    out.push(`| \`${doc.id}\` | \`${doc.defs?.main?.type ?? 'defs'}\` | \`${path}\` | ${desc} |`);
  }
  out.push('');

  out.push('## Activity Streams mapping');
  out.push('');
  out.push(
    'Every LogDate record type maps to an Activity Streams 2.0 type (or `null` when it has no Activity Streams form) ' +
      'in `lexicons/activity-streams.json`. Defining a mapping describes export shape only and never delivers data to another server.',
  );
  out.push('');
  out.push('| NSID | Activity Streams 2.0 type |');
  out.push('| --- | --- |');
  for (const nsid of Object.keys(mapping).sort()) {
    out.push(`| \`${nsid}\` | ${mapping[nsid] ? `\`${mapping[nsid]}\`` : 'None (`null`)'} |`);
  }
  out.push('');

  out.push("## How today's synced data becomes records");
  out.push('');
  out.push(
    'Legacy `/api/v1/*` sync stores entries, journals, associations, drafts, moments, and location history separately. ' +
      'When an account uses a personal space (`app.logdate.space.personal`), each item is encoded as its `app.logdate.*` record, ' +
      'sealed inside an `app.logdate.crypto.sealed` envelope, and uploaded via the personal space methods listed above. ' +
      'The `/api/v1/*` REST API remains supported alongside personal spaces.',
  );
  out.push('');

  out.push('## Decisions');
  out.push('');
  out.push(
    '- Use `app.logdate.*` for all new schemas and reuse `community.lexicon.*` schemas unchanged where they exist.',
  );
  out.push(
    '- Keep every private journal record sealed inside `app.logdate.crypto.sealed`; never write journal data to a public repository.',
  );
  out.push(
    '- Keep `app.logdate.authShare` free of personal-space, profile, and key-declaration permissions.',
  );
  out.push(
    '- Keep `keyDeclaration` signatures domain-separated and length-prefixed over the account DID, algorithm, public key, creation time, and optional expiry.',
  );
  out.push('');

  return `${alignMarkdownTables(out.flatMap((line) => line.split('\n'))).join('\n')}`;
}

async function main() {
  const write = process.argv.includes('--write');
  const targetPath = join(defaultRoot, 'docs/reference/lexicons.md');
  const expected = await generateLexiconDocs(defaultRoot);

  if (write) {
    await mkdir(dirname(targetPath), { recursive: true });
    await writeFile(targetPath, expected, 'utf8');
    console.log(
      `Generated ${relative(defaultRoot, targetPath)} (${Buffer.byteLength(expected, 'utf8')} bytes).`,
    );
    return;
  }

  let actual = '';
  try {
    actual = await readFile(targetPath, 'utf8');
  } catch {
    console.error(
      `Lexicon docs check failed: ${relative(defaultRoot, targetPath)} does not exist. Run \`./run lexicons:docs\`.`,
    );
    process.exit(1);
  }

  if (actual !== expected) {
    console.error(
      `Lexicon docs check failed: ${relative(defaultRoot, targetPath)} is out of sync with lexicons/. Run \`./run lexicons:docs\`.`,
    );
    process.exit(1);
  }

  console.log(`Lexicon docs check passed: ${relative(defaultRoot, targetPath)} matches lexicons/.`);
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await main();
}
