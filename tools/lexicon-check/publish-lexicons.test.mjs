import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  authorityForNsid,
  buildPublicationPlan,
  lexiconDnsName,
  loadAppLogdateSchemas,
  renderBindZoneSnippet,
} from './publish-lexicons.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');

test('authorityForNsid and lexiconDnsName reverse the NSID authority segments', () => {
  assert.equal(authorityForNsid('app.logdate.authFull'), 'logdate.app');
  assert.equal(lexiconDnsName('app.logdate.authFull'), '_lexicon.logdate.app');
  assert.equal(lexiconDnsName('app.logdate.actor.profile'), '_lexicon.actor.logdate.app');
  assert.equal(lexiconDnsName('app.logdate.crypto.keyDeclaration'), '_lexicon.crypto.logdate.app');
});

test('buildPublicationPlan emits records and DNS TXT entries for app.logdate schemas including permission sets', async () => {
  const { docs } = await loadAppLogdateSchemas(root, { includeDrafts: true });
  const plan = buildPublicationPlan(docs, { did: 'did:plc:example0000000000000000' });

  assert.ok(plan.schemaCount > 0);
  assert.ok(plan.permissionSets.includes('app.logdate.authFull'));
  assert.ok(plan.permissionSets.includes('app.logdate.authShare'));

  const dnsNames = new Set(plan.dnsRecords.map((entry) => entry.name));
  assert.ok(dnsNames.has('_lexicon.logdate.app'));
  assert.ok(dnsNames.has('_lexicon.actor.logdate.app'));
  assert.ok(dnsNames.has('_lexicon.crypto.logdate.app'));

  const authFull = plan.records.find((entry) => entry.rkey === 'app.logdate.authFull');
  assert.equal(authFull?.collection, 'com.atproto.lexicon.schema');
  assert.equal(authFull?.record?.$type, 'com.atproto.lexicon.schema');

  const bind = renderBindZoneSnippet(plan);
  assert.ok(
    bind.includes('_lexicon.logdate.app. 300 IN TXT "did=did:plc:example0000000000000000"'),
  );
  assert.ok(bind.includes('app.logdate.authFull'));
  assert.ok(bind.includes('app.logdate.authShare'));
});
