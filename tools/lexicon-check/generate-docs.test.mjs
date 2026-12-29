import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { generateLexiconDocs } from './generate-docs.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');

test('generateLexiconDocs is deterministic and includes required anchors and namespaces', async () => {
  const first = await generateLexiconDocs(root);
  const second = await generateLexiconDocs(root);
  assert.equal(first, second);

  for (const heading of [
    '## How to read the classification',
    '## Permission sets',
    '## Personal space methods',
    '## Community schemas',
    '## Activity Streams mapping',
    "## How today's synced data becomes records",
    '## Decisions',
  ]) {
    assert.ok(first.includes(heading), `missing heading: ${heading}`);
  }

  for (const nsid of [
    'app.logdate.actor.profile',
    'app.logdate.crypto.keyDeclaration',
    'app.logdate.authFull',
    'app.logdate.authShare',
    'app.logdate.space.personal',
    'community.lexicon.location.geo',
    'community.lexicon.calendar.event',
  ]) {
    assert.ok(first.includes(nsid), `missing schema: ${nsid}`);
  }
});
