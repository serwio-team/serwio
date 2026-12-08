# Unit Test Plan

This area separates unit-test categories from existing backend and frontend test suites.

## Categories

- [Backend domain](./backend/domain/README.md): model invariants and state rules.
- [Backend validation](./backend/validation/README.md): custom and annotation-based validation.
- [Backend services](./backend/services/README.md): isolated service and timezone logic.
- Backend security: Spring Security context and account identity unit behavior.
- [Frontend utilities](./frontend/utilities/README.md): pure TypeScript functions.
- [Frontend fixtures](./frontend/fixtures/README.md): fixture validity and contract round trips.
- Frontend API client: mocked fetch, CSRF, and session-error behavior.

## Proposed execution

- Backend: add JUnit 5 tests under `serwio-backend/src/test/java/serwio/unit/` and run `./mvnw test`.
- Frontend: add `*.test.mjs` files under `tests/unit/frontend/` or configure Node test discovery; existing scripts should remain unchanged unless the test location is added to the runner.

## Initial implementation phases

1. Complete backend domain and validation tests, reusing existing JUnit/AssertJ conventions.
2. Add backend pure-service tests for visit scheduling and other dependency-light services.
3. Move or mirror the existing frontend availability unit coverage into the category structure.
4. Add fixture and transformation coverage.
5. Run the smallest applicable test suites after each category.