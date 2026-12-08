# Dostępność lokalizacji

Właściciel otwiera tygodniowy edytor z listy lokalizacji lub przez „Ustaw godziny” w formularzu zlecenia. Podgląd pokazuje godziny każdego dnia, a po rozwinięciu dnia można edytować jego przedziały. „Ustaw godziny dla wielu dni” pozwala podać przedziały raz i zastosować je od poniedziałku do piątku, w całym tygodniu lub tylko w zaznaczonych dniach. „Powiel godziny” otwiera tę samą akcję z przedziałami wybranego dnia. Zapis zastępuje cały tydzień, a formularz i cache otrzymują odpowiedź serwera. Wyczyszczenie tygodnia wysyła `days: []`. Błędy pól z API są mapowane z indeksów wysłanych dni na dni formularza. Edytor otwiera dni zawierające błędy i wskazuje wymagające poprawy pola.

Utworzenie zlecenia wymaga przynajmniej jednego zapisanego przedziału w lokalizacji urządzenia. Przy pustym tygodniu `POST /api/service-orders` zwraca `409` z kodem `LOCATION_AVAILABILITY_REQUIRED`. Zapis godzin z formularza zlecenia przywraca jego szkic.

Godziny i minuty wybiera się z list. Koniec może mieć wartość `24:00`. Walidacja obejmuje format i zakres godzin, różne końce, limit 100 przedziałów, unikalne dni, nakładanie w jednym dniu, między dniami i na granicy tygodnia. Godziny zapisują się w strefie lokalizacji.

Fixture'y `serwio-frontend/src/fixtures/availability.ts` obejmują pusty tydzień, wiele okien, noc, pełną dobę, granicę tygodnia i normalizację. Nie są importowane przez kod aplikacji ani używane zamiast API.

## Testy automatyczne

W `serwio-frontend`:

```powershell
npm.cmd test
npm.cmd run build
```

Testy Node obejmują reguły harmonogramu, proponowane godziny, fixture'y, round trip, serializację bez `endsAtMidnight`, GET/PUT, CSRF oraz błędy 400/401/403/404 i sieci. Testy klienta API używają podmienionego `fetch`.

## Test przeglądarkowy z backendem

`serwio-frontend/tests/browser/availability.mjs` wymaga osobno dostępnego `playwright-core` i Chrome. Skrypt uruchamia się osobno od `npm test` na izolowanym backendzie z tymczasową H2. Tworzy testowe zlecenie i na końcu czyści harmonogram lokalizacji testowej. Uruchom backend z `TEMP_DB=true`, `SEED_DATA=true`, ustalonym `SEED_PASSWORD`, a frontend przez `npm.cmd run dev -- --host 127.0.0.1`.

Przykład w katalogu frontendu, gdy Playwright jest zainstalowany poza projektem:

```powershell
$env:PLAYWRIGHT_MODULE_URL = 'file:///C:/sciezka/node_modules/playwright-core/index.mjs'
$env:SEED_PASSWORD = 'haslo-izolowanego-backendu'
node tests/browser/availability.mjs
```

Opcjonalne zmienne: `CHROME_PATH`, `SERWIO_TEST_URL` (domyślnie `http://127.0.0.1:5173`), `SCREENSHOT_PATH`, `BULK_SCREENSHOT_PATH`.

Wykonano i uzyskano wynik pozytywny:

- Rzeczywisty backend: logowanie właściciela, GET, PUT, ponowny odczyt, kilka okien, noc niedziela–poniedziałek, pełna doba, normalizacja długiego okna na granicy tygodnia i ponowny zapis odpowiedzi, usunięcie tygodnia. Formularz zlecenia blokuje zapis przy pustym tygodniu, prowadzi do godzin właściwej lokalizacji i zachowuje szkic. Test sprawdza także `409` po zmianie godzin w trakcie oraz poprawny zapis po ich przywróceniu.
- Rzeczywisty backend: 400 dla równych godzin, 404 dla niedostępnego ID przy GET i PUT, 401 bez sesji, 403 przy braku CSRF i odczycie przez firmę; przekierowanie firmy z `/locations`.
- Podmienione odpowiedzi w przeglądarce: ładowanie i 404 przy GET, 400 z `detail` i błędem pola dla wtorku wysłanego jako pierwszy dzień, błąd sieci, 404 przy PUT, zachowanie edycji, blokada podczas zapisu, podstawienie odmiennego harmonogramu i strefy z odpowiedzi.
- UI: brak poziomego przepełnienia przy 320 px, pętla fokusu Tab/Shift+Tab, Escape, powrót fokusu do akcji oraz strefa API przy innej strefie przeglądarki. Brak błędów wykonania JavaScript.

Nie wykonano testu z dwiema rzeczywistymi sesjami różnych właścicieli: seeder bazy udostępnia jednego właściciela. Kontrola kodu backendu potwierdza filtrowanie lokalizacji według ID zalogowanego właściciela przy GET i PUT. Nie jest to równoważne testowi end-to-end dwóch właścicieli. Nie stwierdzono rozbieżności kontraktu z backendem uzgodnionej bazy.
