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

const csrf = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'test-token' };

test('location create, update and delete use encoded IDs and CSRF', async (t) => {
  const { api } = await vite.ssrLoadModule('/src/api.ts?locations');
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    calls.push({ url, options });
    if (url === '/api/csrf') return Response.json(csrf);
    return options.method === 'DELETE'
      ? new Response(null, { status: 204 })
      : Response.json({ id: 'loc-1', name: 'Biuro' });
  });

  await api.createLocation({
    name: 'Biuro',
    addressLine: 'Testowa 1',
    city: 'Warszawa',
    postalCode: '00-001',
    country: 'PL',
    timezone: 'Europe/Warsaw',
  });
  await api.updateLocation('a/b', {
    name: 'Biuro',
    addressLine: 'Testowa 2',
    city: 'Warszawa',
    postalCode: '00-001',
    country: 'PL',
    timezone: 'Europe/Warsaw',
  });
  await api.deleteLocation('a/b');

  assert.equal(calls.find((call) => call.url === '/api/locations')?.options.method, 'POST');
  assert.equal(calls.find((call) => call.url === '/api/locations/a%2Fb')?.options.method, 'PUT');
  assert.equal(calls.filter((call) => call.url === '/api/locations/a%2Fb').at(-1).options.method, 'DELETE');
});

test('object, order and branch endpoints preserve filters and payloads', async (t) => {
  const { api } = await vite.ssrLoadModule('/src/api.ts?crud');
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, options = {}) => {
    calls.push({ url, options });
    if (url === '/api/csrf') return Response.json(csrf);
    if (url.startsWith('/api/service-orders?')) return Response.json([]);
    if (url.startsWith('/api/service-objects?')) return Response.json([]);
    if (url.startsWith('/api/branches?')) return Response.json([]);
    if (url.startsWith('/api/technicians?')) return Response.json([]);
    return Response.json({ id: '1' });
  });

  await api.listServiceObjects(0, 'loc/a');
  await api.listTechnicians(0, 'branch/a');
  await api.listServiceOrders(['ASSIGNED'], 0);
  await api.createServiceObject({
    locationId: 'loc-1',
    name: 'Klimatyzator',
    type: 'AC',
    description: null,
    manufacturer: null,
    model: null,
    serialNumber: null,
    attributes: null,
  });
  await api.createServiceOrder({
    serviceObjectId: 'object-1',
    orderType: 'REPAIR',
    description: 'Nie działa chłodzenie.',
  });
  await api.createBranch({ name: 'Kraków' });
  await api.createTechnician({
    email: 'jan@example.com',
    displayName: 'Jan Kowalski',
    branchId: 'branch-1',
    password: 'secret-123',
  });

  assert.equal(calls.some((call) => call.url === '/api/service-objects?page=0&size=20&locationId=loc%2Fa'), true);
  assert.equal(calls.some((call) => call.url === '/api/technicians?page=0&size=20&branchId=branch%2Fa'), true);
  assert.equal(calls.some((call) => call.url === '/api/service-orders?page=0&size=20&status=ASSIGNED'), true);
  assert.deepEqual(JSON.parse(calls.find((call) => call.url === '/api/branches')?.options.body), { name: 'Kraków' });
  assert.deepEqual(JSON.parse(calls.find((call) => call.url === '/api/technicians')?.options.body), {
    email: 'jan@example.com',
    displayName: 'Jan Kowalski',
    branchId: 'branch-1',
    password: 'secret-123',
  });
});

test('company summary and list pagination return real API data', async (t) => {
  const { api } = await vite.ssrLoadModule('/src/api.ts?summary');
  const summary = {
    activeBranchCount: 2,
    inactiveBranchCount: 1,
    activeTechnicianCount: 4,
    pendingTechnicianCount: 2,
    inactiveTechnicianCount: 1,
  };
  t.mock.method(globalThis, 'fetch', async (url) => {
    if (url === '/api/companies/me/summary') return Response.json(summary);
    if (url === '/api/branches?page=0&size=20') return Response.json([{ id: 'b1' }]);
    return Response.json([], { status: 404 });
  });

  assert.deepEqual(await api.companySummary(), summary);
  assert.deepEqual(await api.listBranches(0), [{ id: 'b1' }]);
});
