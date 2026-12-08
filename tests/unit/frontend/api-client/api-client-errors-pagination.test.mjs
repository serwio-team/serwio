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

test('ApiError helpers distinguish field, network, and unknown errors', async () => {
  const { ApiError, errorMessage, hasFieldErrors } = await vite.ssrLoadModule('/src/api.ts');
  const fieldError = new ApiError(400, 'Niepoprawne dane.', { name: ['Pole jest wymagane.'] });
  assert.equal(hasFieldErrors(fieldError), true);
  assert.equal(hasFieldErrors(new ApiError(400, 'Błąd')), false);
  assert.equal(hasFieldErrors(new Error('Błąd')), false);
  assert.equal(errorMessage(fieldError), 'Niepoprawne dane.');
  assert.equal(errorMessage(new TypeError('offline')), 'Brak połączenia z serwerem. Czy backend działa?');
  assert.equal(errorMessage(new Error('unknown')), 'Wystąpił nieoczekiwany błąd.');
});

test('allLocations follows pagination and returns every item', async (t) => {
  const { api } = await vite.ssrLoadModule('/src/api.ts?pagination');
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url) => {
    calls.push(url);
    const page = new URL(url, 'http://serwio.test').searchParams.get('page');
    const items = page === '0'
        ? Array.from({ length: 100 }, (_, index) => ({ id: String(index) }))
        : [{ id: '100' }];
    return Response.json(items);
  });

  const locations = await api.allLocations();
  assert.equal(locations.length, 101);
  assert.equal(locations[100].id, '100');
  assert.deepEqual(calls, [
    '/api/locations?page=0&size=100',
    '/api/locations?page=1&size=100',
  ]);
});
