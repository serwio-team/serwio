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

test('owner registration validates required fields, email, password and confirmation', async () => {
  const { validateOwnerRegistration } =
    await vite.ssrLoadModule('/src/pages/SignUpPage.tsx');

  assert.deepEqual(validateOwnerRegistration({
    firstName: '',
    lastName: '',
    email: '',
    password: '',
    confirmPassword: '',
  }), {
    firstName: ['Podaj imię.'],
    lastName: ['Podaj nazwisko.'],
    email: ['Podaj adres e-mail.'],
    password: ['Podaj hasło.'],
    confirmPassword: ['Potwierdź hasło.'],
  });

  assert.deepEqual(validateOwnerRegistration({
    firstName: 'Jan',
    lastName: 'Kowalski',
    email: 'invalid',
    password: '123',
    confirmPassword: '456',
  }), {
    email: ['Podaj poprawny adres e-mail (do 254 znaków).'],
    password: ['Hasło musi mieć od 8 do 72 znaków.'],
    confirmPassword: ['Hasła muszą być identyczne.'],
  });

  assert.deepEqual(validateOwnerRegistration({
    firstName: 'Jan',
    lastName: 'Kowalski',
    email: 'jan@example.com',
    password: 'abcdefgh',
    confirmPassword: 'abcdefgh',
  }), {});
});

test('password change validates every field and matching passwords', async () => {
  const { validatePasswordChange } =
    await vite.ssrLoadModule('/src/components/PasswordChangeForm.tsx');

  assert.deepEqual(validatePasswordChange({
    currentPassword: '',
    newPassword: '123',
    confirmPassword: '456',
  }), {
    currentPassword: ['Podaj aktualne hasło.'],
    newPassword: ['Nowe hasło musi mieć od 8 do 72 znaków.'],
    confirmPassword: ['Hasła muszą być takie same.'],
  });
  assert.deepEqual(validatePasswordChange({
    currentPassword: 'old-password',
    newPassword: 'new-password',
    confirmPassword: 'new-password',
  }), {});
});

test('company and order error helpers cover Polish UI states', async () => {
  const { pendingMessage } =
    await vite.ssrLoadModule('/src/pages/CompanyDashboardPage.tsx');
  const { submitErrorMessage } =
    await vite.ssrLoadModule('/src/components/ServiceOrderForm.tsx');
  const { ApiError } = await vite.ssrLoadModule('/src/api.ts');

  assert.equal(pendingMessage(1), '1 serwisant nie zmienił jeszcze hasła startowego.');
  assert.equal(pendingMessage(2), '2 serwisanci nie zmienili jeszcze hasła startowego.');
  assert.equal(pendingMessage(5), '5 serwisantów nie zmieniło jeszcze hasła startowego.');
  assert.equal(
    submitErrorMessage(new ApiError(403, 'Forbidden')),
    'Nie masz uprawnień do tworzenia zleceń dla tego urządzenia.',
  );
  assert.equal(
    submitErrorMessage(new ApiError(503, 'Unavailable')),
    'Nie można teraz utworzyć zlecenia, bo firma serwisowa jest niedostępna. Spróbuj później.',
  );
});
