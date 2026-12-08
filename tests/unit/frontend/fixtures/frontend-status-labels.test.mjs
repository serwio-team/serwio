import assert from 'node:assert/strict';
import test, { after } from 'node:test';
import { fileURLToPath } from 'node:url';
import { createServer } from '../../../../serwio-frontend/node_modules/vite/dist/node/index.js';

const vite = await createServer({
  root: fileURLToPath(new URL('../../../../serwio-frontend', import.meta.url)),
  configFile: false,
  envFile: false,
  server: { middlewareMode: true, watch: null, ws: false },
});
after(() => vite.close());

test('all account statuses have labels and tones', async () => {
  await vite.ssrLoadModule('/src/components/StatusBadge.tsx');
  const { ACTIVE_ORDER_STATUSES, FINISHED_ORDER_STATUSES, serviceOrderStatusLabel } =
    await vite.ssrLoadModule('/src/components/StatusBadge.tsx');

  const labels = [
    ['NEW', 'Nowe'],
    ['ASSIGNED', 'Przypisane'],
    ['AWAITING_SCHEDULING', 'Uzgadnianie terminu'],
    ['VISIT_CONFIRMED', 'Wizyta potwierdzona'],
    ['IN_PROGRESS', 'W trakcie realizacji'],
    ['REVISIT_REQUIRED', 'Wymaga ponownej wizyty'],
    ['COMPLETED', 'Wykonane'],
    ['AWAITING_TECHNICIAN_REVIEW', 'Oczekuje na serwisanta'],
    ['AWAITING_OWNER_CONFIRMATION', 'Oczekuje na potwierdzenie właściciela'],
    ['CLOSED', 'Zamknięte'],
    ['CANCELLED', 'Anulowane'],
  ];

  for (const [status, label] of labels) assert.equal(serviceOrderStatusLabel(status), label);
  assert.equal(ACTIVE_ORDER_STATUSES.length, 9);
  assert.deepEqual(FINISHED_ORDER_STATUSES, ['CLOSED', 'CANCELLED']);
  assert.equal(serviceOrderStatusLabel('UNKNOWN'), 'UNKNOWN');
});

test('order and asset type helpers return labels and descriptions', async () => {
  const { serviceOrderTypeLabel, serviceOrderDescriptionLabel } =
    await vite.ssrLoadModule('/src/components/ServiceOrderForm.tsx');
  const { serviceObjectTypeLabel } =
    await vite.ssrLoadModule('/src/components/ServiceObjectForm.tsx');

  assert.equal(serviceOrderTypeLabel('REPAIR'), 'Naprawa');
  assert.equal(serviceOrderTypeLabel('INSPECTION'), 'Przegląd');
  assert.equal(serviceOrderTypeLabel('UNKNOWN'), 'UNKNOWN');
  assert.equal(serviceOrderDescriptionLabel('REPAIR'), 'Opis problemu');
  assert.equal(serviceOrderDescriptionLabel('INSPECTION'), 'Zakres przeglądu');
  assert.equal(serviceObjectTypeLabel('AC'), 'Klimatyzacja');
  assert.equal(serviceObjectTypeLabel('HEAT_PUMP'), 'Pompa ciepła');
  assert.equal(serviceObjectTypeLabel('VENTILATION'), 'Wentylacja');
  assert.equal(serviceObjectTypeLabel('UNKNOWN'), 'UNKNOWN');
});
