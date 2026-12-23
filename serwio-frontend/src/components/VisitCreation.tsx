import { Loader2 } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { ApiError, errorMessage } from '../api';
import { useTechnicianVisitCandidates } from '../queries';
import type { TechnicianProfileResponse, VisitStaffingRequest } from '../types';
import { ErrorState } from './DataState';
import { Modal } from './Modal';

interface VisitCreationProps {
  orderId: string;
  profile: TechnicianProfileResponse;
  pending: boolean;
  error: Error | null;
  onSubmit: (data: VisitStaffingRequest) => void;
  onClose: () => void;
}

export function VisitCreation({ orderId, profile, pending, error, onSubmit, onClose }: VisitCreationProps) {
  const candidates = useTechnicianVisitCandidates(profile.userId, orderId);
  const [selected, setSelected] = useState<string[]>([]);
  const eligible = candidates.isSuccess && candidates.data.some((person) => person.id === profile.id);
  const others = candidates.data?.filter((person) => person.id !== profile.id) ?? [];
  const unavailable = selected.some((id) => !others.some((person) => person.id === id));
  const disabled = pending || !eligible || unavailable || candidates.isFetching;
  const errors = error instanceof ApiError ? Object.values(error.fieldErrors).flat() : [];

  function submit(event: FormEvent) {
    event.preventDefault();
    if (disabled) return;
    onSubmit({ technicianIds: [profile.id, ...selected], coordinatorTechnicianId: profile.id });
  }

  return (
    <Modal title="Utwórz wizytę" onClose={() => !pending && onClose()} trapFocus
      description="Po utworzeniu wizyty zaproponujesz właścicielowi termin.">
      <form onSubmit={submit}>
        <div className="modal-body">
          {candidates.isPending ? (
            <p role="status">Sprawdzanie przydziału i dostępnych wykonawców…</p>
          ) : candidates.error instanceof ApiError && [403, 404].includes(candidates.error.status) ? (
            <p role="alert" className="inline-alert inline-alert-warning">Nie masz dostępu do obsady tego zlecenia. Sprawdź swój przydział.</p>
          ) : candidates.isError ? (
            <ErrorState message={errorMessage(candidates.error)} onRetry={() => void candidates.refetch()} />
          ) : !eligible ? (
            <p role="alert" className="inline-alert inline-alert-warning">Nie masz aktualnego przydziału do tego zlecenia.</p>
          ) : (
            <>
              <p>Koordynator i wykonawca wizyty: <strong>{profile.displayName} (Ty)</strong></p>
              {others.length > 0 && (
                <div className="assign-field">
                  <span className="field-label" id="additional-staff">Dodatkowi wykonawcy (opcjonalnie)</span>
                  <ul className="assign-tree assign-flat" aria-labelledby="additional-staff">
                    {others.map(({ id, displayName }) => (
                      <li key={id} className={selected.includes(id) ? 'assign-selected' : undefined}>
                        <label className="assign-check">
                          <input type="checkbox" checked={selected.includes(id)} disabled={pending}
                            onChange={(e) => setSelected(e.target.checked ? [...selected, id] : selected.filter((v) => v !== id))} />
                          <span className="assign-name">{displayName}</span>
                        </label>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
              {unavailable && <ErrorState message="Lista wykonawców się zmieniła. Wybierz obsadę ponownie."
                onRetry={() => setSelected([])} />}
              {error && <p role="alert" className="inline-alert inline-alert-error">{errors.join(' ') || errorMessage(error)}</p>}
            </>
          )}
        </div>
        <footer className="modal-footer">
          <button type="button" className="btn btn-secondary" disabled={pending} onClick={onClose}>Anuluj</button>
          <button type="submit" className="btn btn-primary" disabled={disabled}>
            {pending && <Loader2 className="spin" size={14} aria-hidden />}
            {pending ? 'Tworzenie…' : 'Utwórz wizytę'}
          </button>
        </footer>
      </form>
    </Modal>
  );
}
