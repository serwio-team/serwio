# Testy Serwio

## Backend

Z katalogu `serwio-backend` uruchom `./mvnw clean verify` na JDK 21. Raport JaCoCo
w formatach HTML i XML jest w `target/site/jacoco`. Testy jednostkowe obejmują
reguły domenowe i walidatory (`tests/unit/backend`). Testy API z MockMvc
sprawdzają uprawnienia, zapis, filtry i współbieżność (`tests/rest/backend`).
Scenariusze HTTP i testy zapisu danych są w `tests/integration/backend`.
`ServiceOrderFlowTest` uruchamia backend na losowym porcie lokalnym i używa
niezależnych sesji HTTP z tokenem CSRF.

Oba scenariusze A–Z zaczynają się od rejestracji nowego właściciela. Obejmują
utworzenie obiektu, przydział przez firmę serwisową, utworzenie wizyty i propozycję
terminu przez serwisanta, potwierdzenie przez właściciela, odczyt planu przez firmę,
wykonanie wizyty, finalizację raportu oraz zamknięcie z odczytem historii.
Przypadek przeglądu wymaga drugiej wizyty. Scenariusz równoczesnej akceptacji
sprawdza rezerwację tego samego serwisanta w dwóch różnych lokalizacjach.
`VisitSchedulingTest` sprawdza również obsługę szkiców i potwierdzonych wizyt
utworzonych przez firmę serwisową przed zmianą uprawnień SCRUM-67.
Testy API sprawdzają współbieżny odczyt kandydatów i zmianę przydziału oraz
utratę dostępu koordynatora i pozostałych wykonawców podczas zapisu obsady.

`QrLifecycleFlowTest` sprawdza typ pierwszego i kolejnego zlecenia, równoczesne
tworzenie pierwszego zlecenia, generowanie i ponowne użycie kodu, dostęp po
skanie, potwierdzenie naklejenia, panel z finalnym raportem, zgłoszenie
wymiany, wymianę przez przydzielonego serwisanta przed utworzeniem wizyty,
zgodność historii QR dla firmy i serwisanta (również podczas wymiany),
unieważnienie starego kodu, potwierdzenie nowego po uzgodnieniu wizyty i brak
uprawnienia do wymiany po wykonaniu zlecenia. Testy API sprawdzają także
równoczesną wymianę i utratę uprawnień podczas aktualizacji serwisanta.

Domyślnie testy korzystają z H2. Żeby uruchomić scenariusze A–Z na PostgreSQL 17,
wskaż pustą, odseparowaną bazę testową i uruchom polecenie poniżej. Aplikacja
tworzy schemat i dane startowe w tej bazie.

```sh
SERWIO_E2E_H2=false \
SERWIO_E2E_DB_URL=jdbc:postgresql://127.0.0.1:5432/serwio_e2e \
SERWIO_E2E_DB_USER=serwio_e2e \
SERWIO_E2E_DB_PASSWORD=serwio_e2e \
./mvnw -Dtest=ServiceOrderFlowTest,QrLifecycleFlowTest test
```

## Frontend i CI

Z katalogu `serwio-frontend` uruchom `npm ci`, `npm test` i `npm run build` na
Node.js 24. Ten sam zestaw uruchamia GitHub Actions przy zmianach w PR-ach,
po wypchnięciu zmian na `main` i na żądanie. CI uruchamia także pełną regresję
backendu i zapisuje raport `backend-coverage`. Osobne zadanie uruchamia scenariusze HTTP
na izolowanym PostgreSQL 17.
