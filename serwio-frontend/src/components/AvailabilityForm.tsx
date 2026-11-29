import { ChevronDown, Loader2, Plus, Trash2 } from 'lucide-react';
import { useEffect, useId, useRef, useState, type FormEvent } from 'react';
import { ApiError, errorMessage } from '../api';
import { availabilityRequest, editableWeek, hasAvailability, validateAvailability, WEEKDAYS } from '../availability';
import { useAvailability, useSaveAvailability } from '../queries';
import type { AvailabilityDay, AvailabilityResponse, LocationListItemResponse } from '../types';
import { ErrorState } from './DataState';
import { Field } from './Field';
import { Modal } from './Modal';

function availabilityError(error: unknown) {
  return error instanceof ApiError && error.status === 404
    ? 'Ta lokalizacja jest niedostępna. Nie można odczytać ani zapisać jej dostępności.'
    : errorMessage(error);
}

export function AvailabilityModal({ location, onClose, onReady }: {
  location: Pick<LocationListItemResponse, 'id' | 'name'>;
  onClose: () => void;
  onReady?: () => void;
}) {
  const schedule = useAvailability(location.id);
  const save = useSaveAvailability(location.id);
  return (
    <Modal title={`Dostępność: ${location.name}`} description="Godziny wizyt serwisowych w lokalnej strefie czasowej."
      onClose={() => !save.isPending && onClose()} trapFocus>
      {schedule.isPending ? (
        <div className="modal-loading"><Loader2 className="spin" size={18} aria-label="Ładowanie dostępności" /></div>
      ) : schedule.isError && !schedule.data ? (
        <div className="modal-body">
          <ErrorState message={availabilityError(schedule.error)} onRetry={() => void schedule.refetch()} />
        </div>
      ) : (
        <>
          {schedule.isError && <div className="modal-body"><div className="inline-alert inline-alert-error" role="alert">
            {availabilityError(schedule.error)}
          </div></div>}
          <AvailabilityForm initial={schedule.data!} save={save} onClose={onClose} onReady={onReady} />
        </>
      )}
    </Modal>
  );
}

function AvailabilityForm({ initial, save, onClose, onReady }: {
  initial: AvailabilityResponse;
  save: ReturnType<typeof useSaveAvailability>;
  onClose: () => void;
  onReady?: () => void;
}) {
  const [days, setDays] = useState(() => editableWeek(initial.days));
  const [timezone, setTimezone] = useState(initial.timezone);
  const [errors, setErrors] = useState<Record<string, string[]>>({});
  const [saved, setSaved] = useState(false);
  const [expandedDays, setExpandedDays] = useState(new Set<number>());
  const form = useRef<HTMLFormElement>(null);
  const dayPanelId = useId();
  const hasHours = hasAvailability(days);
  const saveLabel = onReady && hasHours ? 'Zapisz i wróć do zlecenia' : 'Zapisz dostępność';

  useEffect(() => {
    if (Object.keys(errors).length > 0) {
      form.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus();
    }
  }, [errors]);

  function showErrors(validation: Record<string, string[]>) {
    setErrors(validation);
    const dayIndexes = Object.keys(validation).flatMap((path) => {
      const match = /^days\[(\d+)\]/.exec(path);
      return match ? [Number(match[1])] : [];
    });
    if (dayIndexes.length > 0) setExpandedDays((open) => new Set([...open, ...dayIndexes]));
  }

  function toggleDay(dayIndex: number) {
    setExpandedDays((open) => {
      const next = new Set(open);
      if (next.has(dayIndex)) next.delete(dayIndex);
      else next.add(dayIndex);
      return next;
    });
  }

  function change(index: number, update: (day: AvailabilityDay) => AvailabilityDay) {
    setDays((current) => current.map((day, i) => i === index ? update(day) : day));
    setErrors({});
    setSaved(false);
    save.reset();
  }

  function addInterval(dayIndex: number, intervalIndex: number) {
    change(dayIndex, (day) => ({ ...day, intervals: [...day.intervals, { from: '', to: '' }] }));
    const fieldName = `days[${dayIndex}].intervals[${intervalIndex}].from`;
    requestAnimationFrame(() => form.current?.querySelector<HTMLInputElement>(`[name="${fieldName}"]`)?.focus());
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    if (save.isPending) return;
    setSaved(false);
    const validation = validateAvailability(days);
    if (Object.keys(validation).length) {
      showErrors(validation);
      return;
    }
    setErrors({});
    const request = availabilityRequest(days);
    save.mutate(request, {
      onSuccess: (response) => {
        if (onReady && hasAvailability(response.days)) {
          onReady();
          return;
        }
        setDays(editableWeek(response.days));
        setTimezone(response.timezone);
        setErrors({});
        setSaved(true);
      },
      onError: (error) => {
        if (!(error instanceof ApiError)) return;
        const mapped: Record<string, string[]> = {};
        for (const [path, messages] of Object.entries(error.fieldErrors)) {
          const match = /^days\[(\d+)\]/.exec(path);
          const day = match ? request.days[Number(match[1])] : undefined;
          mapped[day ? path.replace(/^days\[\d+\]/, `days[${day.dayOfWeek - 1}]`) : path] = messages;
        }
        showErrors(mapped);
      },
    });
  }

  return (
    <form ref={form} onSubmit={submit} noValidate>
      <div className="modal-body availability-body" aria-busy={save.isPending}>
        <p className="field-hint">Strefa czasowa: <strong>{timezone}</strong>. Pełna doba to 00:00–24:00. Wcześniejsza godzina końca oznacza następny dzień.</p>
        {!hasHours && <p className="muted">Brak dostępności w całym tygodniu.</p>}
        {saved && <div className="inline-alert inline-alert-info" role="status">Zapisano dostępność lokalizacji.</div>}
        {save.isError && Object.keys(errors).length === 0 && (
          <div className="inline-alert inline-alert-error" role="alert">{availabilityError(save.error)}</div>
        )}
        {Object.keys(errors).length > 0 && (
          <div className="inline-alert inline-alert-error" role="alert">
            <div>Popraw harmonogram przed zapisem.
              {Object.entries(errors).filter(([path]) => !/^days\[\d+\]/.test(path))
                .map(([path, messages]) => <p key={path}>{messages.join(' ')}</p>)}
            </div>
          </div>
        )}
        <fieldset className="availability-fields" disabled={save.isPending}>
          <legend className="sr-only">Tygodniowy harmonogram</legend>
          {days.map((day, dayIndex) => {
            const dayName = WEEKDAYS[dayIndex];
            const expanded = expandedDays.has(dayIndex);
            const panelId = `${dayPanelId}-${dayIndex}`;
            const path = `days[${dayIndex}]`;
            const dayErrors = Object.entries(errors).filter(([field]) =>
              field.startsWith(path) && !/\.intervals\[\d+\]\.(from|to)$/.test(field));
            const hours = day.intervals.slice(0, 2).map(({ from, to }) =>
              `${from || '…'}–${to || '…'}${from && to && to < from ? ' (+1 dzień)' : ''}`).join(', ');
            const remaining = day.intervals.length - 2;
            return (
              <section className="availability-day" key={day.dayOfWeek}>
                <h3>
                  <button type="button" className="availability-day-toggle" aria-labelledby={`${panelId}-name`}
                    aria-describedby={`${panelId}-hours`} aria-expanded={expanded} aria-controls={panelId}
                    onClick={() => toggleDay(dayIndex)}>
                    <span id={`${panelId}-name`}>{dayName}</span>
                    <span id={`${panelId}-hours`} className="availability-day-hours muted">
                      {hours || 'Brak godzin'}{remaining > 0 && ` i ${remaining} więcej`}
                    </span>
                    <ChevronDown size={16} aria-hidden />
                  </button>
                </h3>
                <div id={panelId} className="availability-day-panel" hidden={!expanded}>
                  {dayErrors.map(([field, messages]) => <p className="field-error" key={field}>{messages.join(' ')}</p>)}
                  {day.intervals.map((interval, index) => (
                    <div className="availability-interval" key={index}>
                      {(['from', 'to'] as const).map((endpoint) => (
                        <Field key={endpoint} label={endpoint === 'from' ? 'Od' : 'Do'}
                          aria-label={`${dayName}, przedział ${index + 1}, ${endpoint === 'from' ? 'od' : 'do'}`}
                          name={`${path}.intervals[${index}].${endpoint}`} value={interval[endpoint]}
                          onChange={(value) => change(dayIndex, (current) => ({ ...current,
                            intervals: current.intervals.map((item, i) => i === index ? { ...item, [endpoint]: value } : item),
                          }))} errors={errors[`${path}.intervals[${index}].${endpoint}`]}
                          required placeholder={endpoint === 'from' ? '08:00' : '16:00'} />
                      ))}
                      <button type="button" className="btn-icon btn-icon-danger" aria-label={`Usuń przedział ${index + 1}: ${dayName}`}
                        onClick={() => change(dayIndex, (current) => ({ ...current,
                          intervals: current.intervals.filter((_, i) => i !== index),
                        }))}>
                        <Trash2 size={16} aria-hidden />
                      </button>
                    </div>
                  ))}
                  <button type="button" className="btn btn-secondary btn-sm" disabled={day.intervals.length >= 100}
                    aria-label={`Dodaj przedział: ${dayName}`} onClick={() => addInterval(dayIndex, day.intervals.length)}>
                    <Plus size={14} aria-hidden /> Dodaj przedział
                  </button>
                  {day.intervals.length >= 100 && <p className="field-hint">Osiągnięto limit 100 przedziałów.</p>}
                </div>
              </section>
            );
          })}
          <button type="button" className="btn btn-secondary btn-sm availability-clear" disabled={!hasHours}
            onClick={() => {
              setDays(editableWeek([]));
              setExpandedDays(new Set());
              setErrors({});
              setSaved(false);
              save.reset();
            }}>
            Wyczyść godziny tygodnia
          </button>
        </fieldset>
      </div>
      <footer className="modal-footer availability-footer">
        <button type="button" className="btn btn-secondary" onClick={onClose} disabled={save.isPending}>Zamknij</button>
        <button type="submit" className="btn btn-primary" disabled={save.isPending}>
          {save.isPending && <Loader2 size={14} className="spin" aria-hidden />}
          {save.isPending ? 'Zapisywanie…' : saveLabel}
        </button>
      </footer>
    </form>
  );
}
