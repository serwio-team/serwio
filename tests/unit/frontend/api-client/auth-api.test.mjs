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

test('owner registration trims and sends data with CSRF', async (t) => {
  const { api } = await vite.ssrLoadModule('/src/api.ts?register');
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    calls.push({ url, options });
    if (url === '/api/csrf') return Response.json(csrf);
    return Response.json({ id: 'owner-1', role: 'ASSET_OWNER', email: 'jan@example.com' });
  });

  await api.registerOwner({
    firstName: 'Jan',
    lastName: 'Kowalski',
    email: 'jan@example.com',
    password: 'secret-123',
    confirmPassword: 'secret-123',
  });

  assert.equal(calls[0].url, '/api/csrf');
  assert.equal(calls[1].url, '/api/auth/register/owner');
  assert.equal(calls[1].options.method, 'POST');
  assert.equal(calls[1].options.headers['X-CSRF-TOKEN'], csrf.token);
  assert.deepEqual(JSON.parse(calls[1].options.body), {
    firstName: 'Jan',
    lastName: 'Kowalski',
    email: 'jan@example.com',
    password: 'secret-123',
    confirmPassword: 'secret-123',
  });
});

test('login posts form credentials and password change posts JSON', async (t) => {
  const { api } = await vite.ssrLoadModule('/src/api.ts?auth');
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    calls.push({ url, options });
    if (url === '/api/csrf') return Response.json(csrf);
    if (url === '/api/users/me/password') return new Response(null, { status: 204 });
    return Response.json({});
  });

  await api.login(' jan@example.com ', 'secret');
  await api.changeOwnPassword({ currentPassword: 'old', newPassword: 'new-password' });

  const login = calls.find((call) => call.url === '/login');
  assert.equal(login.options.method, 'POST');
  assert.equal(login.options.body instanceof URLSearchParams, true);
  assert.equal(login.options.body.get('username'), ' jan@example.com ');
  assert.equal(login.options.body.get('password'), 'secret');
  assert.equal(login.options.body.get('_csrf'), csrf.token);

  const change = calls.find((call) => call.url === '/api/users/me/password');
  assert.equal(change.options.method, 'PUT');
  assert.equal(change.options.headers['X-CSRF-TOKEN'], csrf.token);
  assert.deepEqual(JSON.parse(change.options.body), {
    currentPassword: 'old',
    newPassword: 'new-password',
  });
});

test('login failures and logout use existing API behavior', async (t) => {
  const { api, ApiError } = await vite.ssrLoadModule('/src/api.ts?logout');
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    calls.push({ url, options });
    if (url === '/api/csrf') return Response.json(csrf);
    if (url === '/login') return Response.json({ detail: 'Niepoprawne dane.' }, { status: 401 });
    return new Response(null, { status: 204 });
  });

  await assert.rejects(api.login('bad@example.com', 'bad'), (error) =>
    error instanceof ApiError &&
    error.status === 401 &&
    error.message === 'Niepoprawne dane.');

  await api.logout();
  const logout = calls.find((call) => call.url === '/logout');
  assert.equal(logout.options.method, 'POST');
  assert.equal(logout.options.headers['X-CSRF-TOKEN'], csrf.token);
});
