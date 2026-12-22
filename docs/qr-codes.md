# Kody QR obiektów serwisowych

## Generowanie

`POST /api/service-orders` generuje kod, gdy obiekt nie ma aktywnego kodu. Kod, obiekt i zlecenie są zapisywane w jednej transakcji. Kolejne zlecenia korzystają z tego samego kodu. Jeśli starszy obiekt ma już identyfikator i datę wygenerowania bez rekordu historii, backend dopisuje brakujący wpis i zachowuje identyfikator. Gdy wskaźnik prowadzi do unieważnionego kodu, backend przywraca powiązanie z istniejącym aktywnym kodem tego urządzenia albo generuje nowy identyfikator, jeśli aktywny kod nie istnieje. Historia unieważnienia pozostaje zapisana.

## Pierwsze zlecenie serwisowe (SCRUM-65)

`POST /api/service-orders` wymaga pola `orderType`. Dla urządzenia bez żadnego zlecenia dopuszczalny jest typ `FIRST_SERVICE` („Pierwsze zlecenie serwisowe”). Po utworzeniu pierwszego zlecenia dostępne są `REPAIR` („Naprawa”) i `INSPECTION` („Przegląd”), także gdy pierwsze zlecenie zostało anulowane. Typ jest zapisywany i zwracany w odpowiedzi `201`, na listach, w szczegółach zlecenia i w panelu urządzenia. Historyczne zlecenia zachowują zapisane typy.

Przykład żądania:

```json
{"serviceObjectId":"<uuid>","orderType":"FIRST_SERVICE","description":"Pierwsza obsługa urządzenia."}
```

Przy nieodpowiednim typie dla aktualnej historii urządzenia odpowiedź to `409` z kodem `ORDER_TYPE_NOT_AVAILABLE`. Po konflikcie klient odświeża szczegóły urządzenia. Przykładowo, z dwóch równoczesnych żądań `FIRST_SERVICE` tylko jedno utworzy zlecenie. Nieznany lub brakujący typ daje `400`.

## Stan kodu w odpowiedziach API

- `ServiceObjectResponse`, zwracane przy odczycie szczegółów, tworzeniu i edycji obiektu, zawiera `firstOrderRequired`, `qrWillBeGenerated` i `qrCode`. `firstOrderRequired` ma wartość `true` wyłącznie wtedy, gdy urządzenie nie ma żadnego zlecenia, również jeśli posiada aktywny QR. Gdy `qrWillBeGenerated` to `true`, przy następnym poprawnie utworzonym zleceniu backend zapewni aktywny kod. Dotychczasowe pola `publicId` i `qrGeneratedAt` są nadal dostępne.
- `ServiceOrderResponse` i `TechnicianServiceOrderResponse` zawierają `firstOrder` i `qrCode`. `firstOrder` wskazuje najstarsze zlecenie dla obiektu, także gdy jest zamknięte lub anulowane. Przy tej samej dacie utworzenia kolejność ustala identyfikator zlecenia. `qrCode` opisuje bieżący kod obiektu.

Przykładowy stan wygenerowanego kodu przed naklejeniem

```json
{
  "generated": true,
  "generatedAt": "2026-12-09T10:00:00Z",
  "confirmed": false,
  "confirmedAt": null,
  "confirmedByUserId": null,
  "confirmedByName": null
}
```

Przed wygenerowaniem kodu `generated` ma wartość `false`, a `generatedAt` przyjmuje `null`. Po potwierdzeniu `confirmed` ma wartość `true`, a odpowiedź zawiera czas oraz identyfikator i nazwę osoby potwierdzającej, jeśli są dostępne. Dostęp do odpowiedzi wynika z uprawnień do obiektu lub zlecenia.

## Panel urządzenia

Wspólna ścieżka w aplikacji dla firmy serwisowej i serwisanta to `/service-objects/{serviceObjectId}/panel`. `GET /api/service-objects/{id}/panel` przyjmuje identyfikator urządzenia `serviceObjectId` i stosuje zasady widoczności szczegółów zleceń. Firma serwisowa i serwisant mają dostęp do panelu aktywnego urządzenia, gdy widzą przynajmniej jedno jego zlecenie. Właściciel korzysta ze swojego widoku `/service-objects/{serviceObjectId}`.

Odpowiedź zawiera identyfikator, nazwę, typ, producenta, model i numer seryjny urządzenia, obiekt `location` z adresem i strefą czasową oraz `qrCode` ze stanem aktywnego kodu. `currentOrder` opisuje najnowsze widoczne zlecenie bez daty zamknięcia. Zawiera `id`, `orderType`, `currentStatus`, `createdAt` i `closedAt`. Jeśli użytkownik widzi wyłącznie zamknięte lub anulowane zlecenia, `currentOrder` ma wartość `null`.

`orderHistory` zawiera pozostałe widoczne zlecenia urządzenia od najnowszego, w tym wcześniejsze otwarte zlecenia. Każdy wpis ma te same pola co `currentOrder`. `finalReports` zawiera wyłącznie sfinalizowane raporty z widocznych zleceń tego urządzenia, od najnowszej daty finalizacji. Raport ma ten sam format co w `GET /api/service-orders/{orderId}/report`. Gdy nie ma wyników, odpowiedź zawiera puste tablice.

## Dane etykiety do druku

`GET /api/service-orders/{id}` zwraca `qrLabel` firmie serwisowej obsługującej zlecenie i serwisantowi z aktualnym dostępem przez przydział osobisty lub oddział. Jeśli kod jeszcze nie powstał, `qrLabel` ma wartość `null`. Właściciel obiektu i serwisant z dostępem wyłącznie do zamkniętego zlecenia otrzymują `qrLabel: null`.

```json
{
  "path": "/o/550e8400-e29b-41d4-a716-446655440000",
  "serviceObjectName": "Klimatyzator",
  "locationName": "Recepcja",
  "addressLine": "Testowa 1",
  "city": "Warszawa"
}
```

Do kodu QR zakoduj adres aplikacji uzupełniony o `path`. Nazwę obiektu i lokalizację umieść jako tekst na etykiecie.

## Rozpoznawanie zeskanowanego kodu

`GET /api/qr-codes/{publicId}` wymaga zalogowania. Obsługa trasy aplikacji `/o/{publicId}` wywołuje ten endpoint i używa `target` do wyboru widoku.

| Odpowiedź | Zachowanie aplikacji |
|---|---|
| `200` z `status: ACTIVE` i `target: OWNER_DEVICE` | Właściciel otwiera swój widok urządzenia według `serviceObjectId`. |
| `200` z `status: ACTIVE` i `target: DEVICE_PANEL` | Firma serwisowa powiązana ze zleceniem obiektu lub serwisant z dostępem przez zlecenie otwiera panel urządzenia według `serviceObjectId`. |
| `200` z `status: REVOKED` | Użytkownik uprawniony do obiektu widzi informację, że kod jest nieaktualny. `target` i `serviceObjectId` mają wartość `null`. |
| `404` | Aplikacja wyświetla wspólny komunikat dla kodu nieznanego, obiektu nieaktywnego i użytkownika bez dostępu. Odpowiedź nie zawiera danych obiektu. |
| `401` | Aplikacja prosi o zalogowanie i po nim otwiera ponownie ścieżkę z kodu. |


## Potwierdzanie naklejenia

Dla aktywnego kodu odpowiedź skanu zawiera `serviceObjectName`. Pokaż komunikat z nazwą i przyciskiem „Potwierdzam” tylko wtedy, gdy `canConfirmApplication` ma wartość `true`. Po zapisaniu potwierdzenia flaga ma wartość `false`. Dla nieaktualnego kodu nazwa ma wartość `null`, a flaga `false`.

`POST /api/qr-codes/{publicId}/confirm` wymaga sesji serwisanta i tokenu CSRF. Potwierdzenie może zapisać wykonawca wizyty w stanie `CONFIRMED` lub `IN_PROGRESS`, który ma aktualny dostęp do aktywnego zlecenia tego obiektu. Uprawnienie dotyczy wszystkich wykonawców danej wizyty.

`200` zwraca bieżący `QrCodeStatusResponse` z `confirmed: true` oraz czasem i autorem potwierdzenia. Jeżeli uprawniony serwisant ponowi żądanie, odpowiedź zawiera pierwotny zapis. `404` oznacza, że kod jest niedostępny do potwierdzenia. Dotyczy to również nieaktualnych kodów i braku odpowiedniej wizyty. `403` obejmuje niedozwoloną rolę lub brak tokenu CSRF.


## Ostrzeżenie na liście zleceń

W odpowiedzi `GET /api/service-orders` dla firmy serwisowej `qrUnconfirmed` ma wartość `true`, gdy aktywny kod wymaga potwierdzenia naklejenia. Po potwierdzeniu albo przy braku aktywnego kodu ma wartość `false`. Flaga jest przeznaczona dla listy firmy serwisowej i można na jej podstawie pokazać ostrzeżenie „Kod niepotwierdzony”. Serwisant może zakończyć wizytę, gdy ostrzeżenie jest nadal aktywne.

## Prośba właściciela o wymianę

`POST /api/service-objects/{id}/qr-replacement-requests` pozwala właścicielowi zgłosić prośbę dla jego urządzenia z wygenerowanym kodem, także bez aktywnego zlecenia. Żądanie wymaga tokenu CSRF. Ciało jest opcjonalne i może zawierać pole `description`.

`201` zawiera identyfikatory prośby, urządzenia i autora, opis oraz datę zgłoszenia. `closedAt` ma wartość `null` dla otwartej prośby. `409` z kodem `QR_REPLACEMENT_ALREADY_REQUESTED` wskazuje, że prośba jest już otwarta. `QR_CODE_NOT_GENERATED` oznacza, że urządzenie nie ma kodu do wymiany. Obce lub nieaktywne urządzenie daje `404`.

## Wymiana kodu przez serwisanta

`POST /api/qr-codes/{publicId}/replace` przyjmuje aktualny identyfikator kodu aktywnego urządzenia i wymaga tokenu CSRF. Może go wywołać serwisant z aktualnym przydziałem osobistym lub oddziałowym do otwartego zlecenia tego urządzenia, także przed utworzeniem wizyty. Otwarta prośba właściciela jest opcjonalna. Po utracie przydziału, wykonaniu zlecenia (`COMPLETED`) lub jego zamknięciu serwisant traci uprawnienie do wymiany wynikające z tego zlecenia. Wymiana i potwierdzanie blokują zlecenia i rekord serwisanta przed ponownym sprawdzeniem uprawnień, również przy równoczesnej zmianie oddziału lub dezaktywacji serwisanta.

`200` zwraca nowy `publicId` i `qrCode`. Backend w jednej transakcji zapisuje nowy kod, unieważnia stary i zamyka otwartą prośbę. W zamkniętej prośbie `replacementPublicId` wskazuje nowy kod. Nowy kod wymaga odrębnego potwierdzenia naklejenia przez `POST /api/qr-codes/{publicId}/confirm`. Powtórne żądanie z identyfikatorem wymienionego kodu zwraca `404`.

Pole `closedRequest` w odpowiedzi na wymianę zawiera prośbę zamkniętą w tej transakcji albo `null`, jeśli wymiana odbyła się bez prośby. Klient może od razu pokazać wynik, nawet gdy ponowny odczyt zlecenia się nie powiedzie.

## Historia i stan wymiany

W szczegółach urządzenia właściciela i otwartego zlecenia serwisanta pole `latestQrReplacementRequest` zawiera otwartą prośbę lub, gdy takiej nie ma, ostatnią zamkniętą prośbę. Bez próśb oraz dla zamkniętego zlecenia serwisanta pole ma wartość `null`. Pole `qrReplacementRequest` nadal zawiera wyłącznie otwartą prośbę.

Właściciel widzi informację o rozpatrzeniu prośby podczas najbliższej naprawy lub przeglądu technicznego. Zamknięcie prośby przy wymianie i potwierdzenie naklejenia to osobne zdarzenia. Aby powiązać realizację prośby z konkretną wymianą, porównaj `replacementPublicId` z identyfikatorem nowego kodu. Serwisant może wymienić kod również bez prośby.

`GET /api/service-objects/{id}/qr-history` udostępnia tę samą historię firmie serwisowej powiązanej ze zleceniem urządzenia oraz serwisantowi, który ma aktualny lub historyczny dostęp do co najmniej jednego zlecenia urządzenia. Reguła widoczności zleceń serwisanta jest taka sama jak w odczycie skanu QR. Historia pozostaje dostępna również po dezaktywacji urządzenia dla użytkowników z odpowiednim dostępem do zlecenia. Brak uprawnień do urządzenia lub nieznane ID daje `404`, a niedozwolona rola `403`.

`codes` zawiera kody od najnowszego wraz z ich stanem, powiązaniem z poprzednim kodem oraz datami i identyfikatorami osób, które wygenerowały, potwierdziły i unieważniły kod. Wymianę rozpoznaje się po `previousPublicId`, a potwierdzenie naklejenia po `confirmedAt`. `requests` zawiera prośby od najnowszej wraz z opisem, autorem, datą otwarcia, datą zamknięcia i identyfikatorem kodu użytego przy wymianie. Autorem zamknięcia jest osoba, która wygenerowała wskazany przez `replacementPublicId` kod. Nieznany autor ma wartość `null`. Starszy aktywny kod bez osobnego wpisu historii jest widoczny z zachowanym identyfikatorem i datą wygenerowania. Odczyt historii nie tworzy ani nie zmienia wpisów.

Szczegóły urządzenia, szczegóły zlecenia oraz lista zleceń zwracają obie flagi.

- `qrReplacementRequested` ma wartość `true`, gdy istnieje otwarta prośba.
- `replacementQrUnconfirmed` ma wartość `true`, gdy aktualny kod powstał w wyniku wymiany i nadal wymaga potwierdzenia naklejenia.

W szczegółach właściwość `qrReplacementRequest` zawiera bieżącą prośbę, jeśli jest otwarta. Serwisant widzi stan i opis prośby przy aktualnie dostępnym zleceniu. `canReplaceQr` w szczegółach dla serwisanta wskazuje, czy może użyć akcji wymiany w ramach bieżącego przydziału. Flaga może mieć wartość `true` już przed utworzeniem wizyty. Potwierdzenie naklejenia nadal wymaga uprawnienia wynikającego z wizyty. Po wymianie i potwierdzeniu klient odświeża historię, stan kodu, etykietę i flagi zlecenia. Na liście firmy serwisowej pozostaje dostępna flaga `qrUnconfirmed` dla każdego aktywnego kodu oczekującego na naklejenie.
