# Unit Test Suite

This area contains backend domain and service unit tests and frontend unit tests.

## Categories

- [Backend domain](./backend/domain/README.md): model invariants and state rules.
- [Backend validation](./backend/validation/README.md): custom and annotation-based validation.
- [Backend services](./backend/services/README.md): isolated service and timezone logic.
- Backend security: Spring Security context and account identity unit behavior.
- [Frontend utilities](./frontend/utilities/README.md): pure TypeScript functions.
- [Frontend fixtures](./frontend/fixtures/README.md): fixture validity and contract round trips.
- Frontend API client: mocked fetch, CSRF, and session-error behavior.

## Run the tests

- Backend tests live under `tests/unit/backend/`. From `serwio-backend` run `./mvnw -Dtest=NameOfTest test` to select a class or `./mvnw verify` to run the full backend suite.
- Frontend tests live under `tests/unit/frontend/`. From `serwio-frontend` run `npm test`.
