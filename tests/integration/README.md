# Integration Test Suite

- [Service order scenarios](./backend/ServiceOrderFlowTest.java) start the backend on a local port and use independent HTTP sessions.
- [QR lifecycle scenario](./backend/QrLifecycleFlowTest.java) covers creation, scanning, application confirmation, device history and replacement.
- [HTTP fixture](./backend/HttpFlowFixture.java) configures the test database and provides the session client with CSRF support.
- [QR repository coverage](./backend/ServiceObjectQrCodeRepositoryTest.java) exercises persistence and uniqueness on H2.

See [Testy Serwio](../../docs/testing.md) for running the HTTP scenarios on PostgreSQL 17.
