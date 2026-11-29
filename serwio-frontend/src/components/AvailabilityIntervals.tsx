import { ChevronDown, Plus, Trash2 } from 'lucide-react';
import { useRef } from 'react';
import { nextAvailabilityInterval } from '../availability';
import type { AvailabilityInterval } from '../types';

const HOURS = Array.from({ length: 24 }, (_, hour) => String(hour).padStart(2, '0'));
const MINUTES = Array.from({ length: 60 }, (_, minute) => String(minute).padStart(2, '0'));

function TimeSelect({ label, accessibleLabel, name, value, allowEndOfDay, errors, onChange }: {
  label: string;
  accessibleLabel: string;
  name: string;
  value: string;
  allowEndOfDay: boolean;
  errors?: string[];
  onChange: (value: string) => void;
}) {
  const [hour, minute] = value.split(':');
  const errorId = errors?.length ? `${name}-error` : undefined;
  return (
    <div className={`field${errorId ? ' field-invalid' : ''}`}>
      <span className="field-label">{label}</span>
      <div className="availability-time">
        <span className="availability-time-part">
          <select name={`${name}.hour`} value={hour} aria-label={`${accessibleLabel}, godzina`}
            aria-invalid={errorId ? true : undefined} aria-describedby={errorId}
            onChange={(event) => {
              const nextHour = event.currentTarget.value;
              onChange(`${nextHour}:${nextHour === '24' ? '00' : minute}`);
            }}>
            {HOURS.map((option) => <option key={option}>{option}</option>)}
            {allowEndOfDay && <option>24</option>}
          </select>
          <ChevronDown size={10} aria-hidden />
        </span>
        <span aria-hidden>:</span>
        <span className="availability-time-part">
          <select name={`${name}.minute`} value={minute} disabled={hour === '24'}
            aria-label={`${accessibleLabel}, minuty`} aria-invalid={errorId ? true : undefined} aria-describedby={errorId}
            onChange={(event) => onChange(`${hour}:${event.currentTarget.value}`)}>
            {MINUTES.map((option) => <option key={option}>{option}</option>)}
          </select>
          <ChevronDown size={10} aria-hidden />
        </span>
      </div>
      {errorId && <span id={errorId} className="field-error">{errors?.join(' ')}</span>}
    </div>
  );
}

export function AvailabilityIntervals({ intervals, label, path, errors, onChange, onCopy }: {
  intervals: AvailabilityInterval[];
  label: string;
  path: string;
  errors: Record<string, string[]>;
  onChange: (intervals: AvailabilityInterval[]) => void;
  onCopy?: () => void;
}) {
  const fields = useRef<HTMLDivElement>(null);

  function addInterval() {
    const fieldName = `${path}.intervals[${intervals.length}].from.hour`;
    onChange([...intervals, nextAvailabilityInterval(intervals)]);
    requestAnimationFrame(() => fields.current?.querySelector<HTMLSelectElement>(`[name="${fieldName}"]`)?.focus());
  }

  return (
    <div ref={fields}>
      {intervals.map((interval, index) => (
        <div className="availability-interval" key={index}>
          {(['from', 'to'] as const).map((endpoint) => {
            const fieldName = `${path}.intervals[${index}].${endpoint}`;
            const endpointLabel = endpoint === 'from' ? 'Od' : 'Do';
            return (
              <TimeSelect key={endpoint} label={endpointLabel}
                accessibleLabel={`${label}, przedział ${index + 1}, ${endpointLabel.toLowerCase()}`}
                name={fieldName} value={interval[endpoint]} allowEndOfDay={endpoint === 'to'} errors={errors[fieldName]}
                onChange={(value) => onChange(intervals.map((item, i) => i === index ? { ...item, [endpoint]: value } : item))} />
            );
          })}
          <button type="button" className="btn-icon btn-icon-danger" aria-label={`Usuń przedział ${index + 1}: ${label}`}
            onClick={() => onChange(intervals.filter((_, i) => i !== index))}>
            <Trash2 size={16} aria-hidden />
          </button>
        </div>
      ))}
      <div className="availability-interval-actions">
        <button type="button" className="btn btn-secondary btn-sm" disabled={intervals.length >= 100}
          aria-label={`Dodaj przedział: ${label}`} onClick={addInterval}>
          <Plus size={14} aria-hidden /> Dodaj przedział
        </button>
        {onCopy && <button type="button" className="btn btn-secondary btn-sm" onClick={onCopy}>Powiel godziny</button>}
      </div>
      {intervals.length >= 100 && <p className="field-hint">Osiągnięto limit 100 przedziałów.</p>}
    </div>
  );
}
