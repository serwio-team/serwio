# Kody QR obiektów serwisowych

## Generowanie

`POST /api/service-orders` generuje kod, gdy obiekt nie ma aktywnego kodu. Kod, obiekt i zlecenie są zapisywane w jednej transakcji. Kolejne zlecenia korzystają z tego samego kodu. Jeśli starszy obiekt ma już identyfikator i datę wygenerowania, backend dopisuje brakujący wpis historii przy tworzeniu kolejnego zlecenia i zachowuje identyfikator.

## Stan kodu w odpowiedziach API

- `ServiceObjectResponse`, zwracane przy odczycie szczegółów, tworzeniu i edycji obiektu, zawiera `qrWillBeGenerated` i `qrCode`. Gdy `qrWillBeGenerated` to `true`, kod powstanie przy następnym poprawnie utworzonym zleceniu. Dotychczasowe pola `publicId` i `qrGeneratedAt` są nadal dostępne.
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

Do kodu QR zakoduj adres aplikacji uzupełniony o `path`. Nazwę obiektu i lokalizację umieść jako tekst na etykiecie. Trasa aplikacji `/o/{publicId}` służy do obsługi skanu w kolejnym zadaniu.
