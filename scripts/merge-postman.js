// Combines the collection generated from the OpenAPI spec with the hand-written auth, tests and buy flow.
// Usage: node scripts/merge-postman.js generated.json overlay.json > collection.json
const { readFileSync } = require('node:fs');
const [generated, overlay] = process.argv.slice(2).map(f => JSON.parse(readFileSync(f, 'utf8')));

const address = JSON.stringify({ shippingAddress: {
  fullName: 'Asha Rao', phone: '9876543210', line1: '14 Residency Road', line2: '',
  city: 'Bengaluru', state: 'Karnataka', pincode: '560025' } }, null, 2);

const flow = overlay.flow.map(step => ({
  name: step.name,
  event: [{ listen: 'test', script: { type: 'text/javascript', exec: step.test } }],
  request: {
    method: step.method,
    header: [
      ...(step.body ? [{ key: 'Content-Type', value: 'application/json' }] : []),
      ...(step.idempotent ? [{ key: 'Idempotency-Key', value: '{{idempotencyKey}}' }] : []),
    ],
    url: '{{baseUrl}}' + step.path,
    ...(step.body ? { body: { mode: 'raw', raw: step.body === 'ADDRESS' ? address : step.body } } : {}),
  },
}));

// Requests inherit the collection's login instead of carrying their own.
const strip = items => items.forEach(i => { if (i.request) delete i.request.auth; if (i.item) strip(i.item); });
strip(generated.item);

process.stdout.write(JSON.stringify({
  info: overlay.info,
  auth: overlay.auth,
  event: overlay.event,
  variable: ['productSlug', 'variantId', 'orderId', 'idempotencyKey'].map(key => ({ key, value: '' })),
  item: [...generated.item, { name: 'Flows', item: [{ name: 'Buy a product', item: flow }] }],
}, null, 2) + '\n');
