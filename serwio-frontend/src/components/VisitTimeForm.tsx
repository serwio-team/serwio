import { useState, type FormEvent } from 'react';
import type { AvailabilityDay, VisitTimeRange } from '../types';
import { fitsAvailability, visitTimeOptions } from '../visitTime';
import { Field, SelectField } from './Field';

interface VisitTimeFormProps {
  timezone: string;
  availability: AvailabilityDay[];
  counter: boolean;
  pending: boolean;
  fieldErrors: Record<string, string[]>;
  onChange: () => void;
  onSubmit: (time: VisitTimeRange) => void;
}

export function VisitTimeForm({ timezone, availability, counter, pending, fieldErrors, onChange, onSubmit }: VisitTimeFormProps) {
  const [date, setDate] = useState('');
  const [start, setStart] = useState('');
  const [end, setEnd] = useState('');
  const [startOffset, setStartOffset] = useState('');
  const [endOffset, setEndOffset] = useState('');
  const [localErrors, setLocalErrors] = useState<Record<string, string[]>>({});
  const starts = visitTimeOptions(date, start, timezone);
  const ends = visitTimeOptions(date, end === '00:00' ? '24:00' : end, timezone);
  const hasAvailability = availability.some((day) => day.intervals.length > 0);

  function change(setter: (value: string) => void, value: string) {
    setter(value);
    setLocalErrors({});
    onChange();
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending || !hasAvailability) return;

    const startsAt = starts.length === 1 ? starts[0] : starts.find(({ offset }) => offset === startOffset);
    const endsAt = ends.length === 1 ? ends[0] : ends.find(({ offset }) => offset === endOffset);
    const errors: Record<string, string[]> = {};
    if (!startsAt) errors.startsAt = ['Wybierz godzinę, która występuje w tym dniu w strefie lokalizacji.'];
    else if (startsAt.instant <= Date.now()) errors.startsAt = ['Wybierz termin w przyszłości.'];
    if (!endsAt) errors.endsAt = ['Wybierz godzinę, która występuje w tym dniu w strefie lokalizacji.'];
    if (startsAt && endsAt && endsAt.instant <= startsAt.instant) {
      errors.endsAt = ['Koniec wizyty musi być późniejszy niż początek.'];
    }
    setLocalErrors(errors);
    if (startsAt && endsAt && !errors.startsAt && !errors.endsAt) {
      onSubmit({ startsAt: startsAt.iso, endsAt: endsAt.iso });
    }
  }

  return (
    <form className="visit-form" onSubmit={submit}>
      <div className="field-row">
        <Field label="Data wizyty" name="visitDate" type="date" required disabled={pending} value={date}
          onChange={(value) => {
            change(setDate, value);
            setStartOffset('');
            setEndOffset('');
          }} />
        <Field label="Godzina rozpoczęcia" name="visitStart" type="time" required disabled={pending} value={start}
          errors={localErrors.startsAt ?? fieldErrors.startsAt}
          onChange={(value) => {
            change(setStart, value);
            setStartOffset('');
          }} />
        <Field label="Godzina zakończenia" name="visitEnd" type="time" required disabled={pending} value={end}
          errors={localErrors.endsAt ?? fieldErrors.endsAt}
          hint="00:00 oznacza północ po dniu wizyty."
          onChange={(value) => {
            change(setEnd, value);
            setEndOffset('');
          }} />
      </div>
      {starts.length > 1 && (
        <SelectField label="Przesunięcie UTC rozpoczęcia" name="visitStartOffset" required disabled={pending}
          value={startOffset} onChange={(value) => change(setStartOffset, value)}>
          <option value="">Wybierz wystąpienie godziny</option>
          {starts.map(({ offset }) => <option key={offset} value={offset}>UTC{offset}</option>)}
        </SelectField>
      )}
      {ends.length > 1 && (
        <SelectField label="Przesunięcie UTC zakończenia" name="visitEndOffset" required disabled={pending}
          value={endOffset} onChange={(value) => change(setEndOffset, value)}>
          <option value="">Wybierz wystąpienie godziny</option>
          {ends.map(({ offset }) => <option key={offset} value={offset}>UTC{offset}</option>)}
        </SelectField>
      )}
      {!hasAvailability ? (
        <p className="field-hint">Lokalizacja nie ma ustalonych godzin dostępności. Właściciel musi je uzupełnić.</p>
      ) : starts.length === 1 && ends.length === 1 && starts[0].instant < ends[0].instant &&
        !fitsAvailability(availability, date, start, end) && (
          <p className="field-hint">Wybrany termin wykracza poza podane godziny dostępności lokalizacji.</p>
        )}
      <button type="submit" className="btn btn-primary" disabled={pending || !hasAvailability}>
        {counter ? 'Wyślij kontrpropozycję' : 'Zaproponuj termin'}
      </button>
    </form>
  );
}
