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
