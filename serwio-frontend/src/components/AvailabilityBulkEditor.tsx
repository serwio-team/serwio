import { useEffect, useRef, useState } from 'react';
import { validateAvailability, WEEKDAYS } from '../availability';
import type { AvailabilityDay, AvailabilityInterval } from '../types';
import { AvailabilityIntervals } from './AvailabilityIntervals';

const ALL_DAYS = WEEKDAYS.map((_, index) => index + 1);
const WORKDAYS = ALL_DAYS.slice(0, 5);
const SHORT_DAYS = ['Pn', 'Wt', 'Śr', 'Cz', 'Pt', 'So', 'Nd'];

export function AvailabilityBulkEditor({ id, days, initialIntervals, onApply, onCancel }: {
  id: string;
  days: AvailabilityDay[];
  initialIntervals: AvailabilityInterval[];
  onApply: (selectedDays: number[], intervals: AvailabilityInterval[]) => void;
  onCancel: () => void;
}) {
  const [selectedDays, setSelectedDays] = useState(WORKDAYS);
  const [intervals, setIntervals] = useState(initialIntervals);
  const [errors, setErrors] = useState<Record<string, string[]>>({});
  const panel = useRef<HTMLElement>(null);
  const selectedWorkdays = selectedDays.length === WORKDAYS.length && WORKDAYS.every((day) => selectedDays.includes(day));
  const replacementCount = days.filter((day) => selectedDays.includes(day.dayOfWeek) && day.intervals.length > 0).length;

  useEffect(() => { panel.current?.focus(); }, []);

  function apply() {
    const validation = validateAvailability([{ dayOfWeek: 1, intervals }]);
    if (Object.keys(validation).length > 0) {
      setErrors(Object.fromEntries(Object.entries(validation).map(([path, messages]) =>
        [path.replace(/^days\[0\]/, 'bulk'), messages])));
      requestAnimationFrame(() => panel.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus());
      return;
    }
    onApply(selectedDays, intervals);
  }

  return (
    <section id={id} ref={panel} tabIndex={-1} className="availability-bulk" aria-labelledby={`${id}-heading`}>
      <h3 id={`${id}-heading`}>Te same godziny w wielu dniach</h3>
      <div className="availability-bulk-presets">
        <button type="button" className="btn btn-secondary btn-sm" aria-pressed={selectedWorkdays}
          onClick={() => setSelectedDays(WORKDAYS)}>Pon.–pt.</button>
        <button type="button" className="btn btn-secondary btn-sm" aria-pressed={selectedDays.length === ALL_DAYS.length}
          onClick={() => setSelectedDays(ALL_DAYS)}>Cały tydzień</button>
      </div>
      <fieldset className="availability-bulk-days">
        <legend className="sr-only">Dni do ustawienia</legend>
        {ALL_DAYS.map((day, index) => (
          <label className="availability-bulk-day" key={day}>
            <input type="checkbox" aria-label={WEEKDAYS[index]} checked={selectedDays.includes(day)}
              onChange={(event) => {
                const checked = event.currentTarget.checked;
                setSelectedDays((current) => checked ? [...current, day] : current.filter((item) => item !== day));
              }} />
            {SHORT_DAYS[index]}
          </label>
        ))}
      </fieldset>
      {Object.keys(errors).length > 0 && <p className="field-error" role="alert">Popraw zaznaczone przedziały.</p>}
      <AvailabilityIntervals intervals={intervals} label="Wiele dni" path="bulk" errors={errors}
        onChange={(updated) => { setIntervals(updated); setErrors({}); }} />
      {replacementCount > 0 && <p className="field-hint">Zastąpisz godziny w {replacementCount} z wybranych dni.</p>}
      <div className="availability-bulk-actions">
        <button type="button" className="btn btn-secondary btn-sm" onClick={onCancel}>Anuluj ustawianie</button>
        <button type="button" className="btn btn-primary btn-sm" disabled={selectedDays.length === 0 || intervals.length === 0}
          onClick={apply}>Zastosuj ({selectedDays.length} {selectedDays.length === 1 ? 'dzień' : 'dni'})</button>
      </div>
    </section>
  );
}
