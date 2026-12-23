import { CalendarClock, Loader2, RefreshCw } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { ApiError, errorMessage } from '../api';
import { editableWeek, WEEKDAYS } from '../availability';
import { isTemporaryReadError, useCreateServiceVisit, useCurrentTechnician, useServiceVisits, useUpdateServiceVisit } from '../queries';
import type { ServiceVisitResponse, ServiceVisitsResponse, VisitAction, VisitOutcome, VisitStaffingRequest } from '../types';
import { EmptyState, ErrorState } from './DataState';
import { SelectField } from './Field';
import { useToast } from './Toast';
import { VisitCreation } from './VisitCreation';
import { VisitTimeForm } from './VisitTimeForm';

const STATUS_LABELS: Record<ServiceVisitResponse['status'], string> = {
  DRAFT: 'W uzgodnieniu',
  CONFIRMED: 'Potwierdzona',
  IN_PROGRESS: 'W realizacji',
  COMPLETED: 'Zakończona',
  CANCELLED: 'Anulowana',
};

const OUTCOME_LABELS: Record<VisitOutcome, string> = {
  COMPLETED: 'Wykonane',
  REVISIT_REQUIRED: 'Wymaga ponownej wizyty',
};

export function VisitScheduling({ orderId, userId, orderStatus, onRefreshOrder }: {
  orderId: string;
  userId: string;
  orderStatus: string;
  onRefreshOrder: () => void;
}) {
  const profile = useCurrentTechnician();
  const query = useServiceVisits(userId, orderId);
  const update = useUpdateServiceVisit(userId, orderId);
  const create = useCreateServiceVisit(userId, orderId);
  const [creating, setCreating] = useState(false);
  const toast = useToast();
  const apiError = update.error instanceof ApiError ? update.error : undefined;
  const { data } = query;
  const plannable = orderStatus === 'ASSIGNED' || orderStatus === 'REVISIT_REQUIRED';
  const active = data?.visits.some(({ status }) => status !== 'COMPLETED' && status !== 'CANCELLED');
  const canCreate = plannable && query.isSuccess && !active && profile.isSuccess;
  const pending = update.isPending || create.isPending;

  function createVisit(staff: VisitStaffingRequest) {
    if (pending) return;
    create.mutate(staff, {
      onSuccess: () => {
        setCreating(false);
        toast.success('Utworzono wizytę. Zaproponuj właścicielowi termin.');
      },
      onError: (error) => {
        if (error instanceof ApiError && error.status === 400) return;
        setCreating(false);
        if (error instanceof ApiError && error.status === 401) return;
        if (error instanceof ApiError && error.code === 'INVALID_VISIT_STATE') {
          toast.error('Nie można utworzyć wizyty. Sprawdź aktualny status zlecenia i listę wizyt.');
          return;
        }
        toast.error(error instanceof ApiError && error.status < 500 ? errorMessage(error)
          : 'Nie udało się potwierdzić utworzenia wizyty. Sprawdź listę wizyt przed ponowną próbą.');
      },
    });
  }

  function changeVisit(action: VisitAction) {
    if (pending) return;
    update.mutate(action, {
      onSuccess: () => {
        if (action.action === 'propose' || action.action === 'counter') {
          toast.success('Wysłano propozycję terminu do właściciela.');
        }
      },
    });
  }

  return (
    <section className="visit-scheduling" aria-labelledby="visit-scheduling-title">
      <header className="visit-heading">
        <h2 id="visit-scheduling-title">Wizyty serwisowe</h2>
        {data && (
          <button type="button" className="btn btn-secondary btn-sm"
            disabled={query.isFetching || pending}
            onClick={() => {
              update.reset();
              onRefreshOrder();
              void query.refetch();
            }}>
            <RefreshCw size={14} aria-hidden /> Odśwież
          </button>
        )}
      </header>
      {update.isPending && <p role="status" className="inline-alert inline-alert-info">Zapisywanie zmian…</p>}
      {update.error && (
        <p role="alert" className="inline-alert inline-alert-error">
          {errorMessage(update.error)}
          {apiError?.code === 'STALE_PROPOSAL' && ' Sprawdź bieżącą propozycję.'}
        </p>
      )}
      {query.isRefetchError && isTemporaryReadError(query.error) && (
        <ErrorState message="Nie udało się odświeżyć wizyt. Wyświetlamy ostatnie dostępne dane." onRetry={() => void query.refetch()} />
      )}
      {query.isError && (!data || !isTemporaryReadError(query.error)) ? (
        <div className="card">
          <ErrorState message={errorMessage(query.error)} onRetry={() => void query.refetch()} />
        </div>
      ) : !data ? (
        <div className="card details-card visit-loading" role="status">
          <Loader2 size={16} className="spin" aria-hidden /> Ładowanie wizyt i dostępności…
        </div>
      ) : (
        <div className="details-layout visit-layout">
          <WeeklyAvailability availability={data.availability} timezone={data.timezone} />
          <div className="visit-list">
            {profile.isPending && (plannable || active) && <p role="status">Sprawdzanie uprawnień…</p>}
            {profile.isError && (plannable || active) && (
              <div className="card">
                <ErrorState message="Nie udało się sprawdzić uprawnień serwisanta."
                  onRetry={() => void profile.refetch()} />
              </div>
            )}
            {canCreate && (
              <div className="card">
                <EmptyState icon={CalendarClock} title={data.visits.length ? 'Kolejna wizyta' : 'Brak wizyt'}
                  description="Utwórz wizytę, aby zaproponować właścicielowi termin."
                  action={<button type="button" className="btn btn-primary" disabled={pending || query.isFetching}
                    onClick={() => { create.reset(); update.reset(); setCreating(true); }}>
                    {data.visits.length ? 'Utwórz kolejną wizytę' : 'Utwórz wizytę'}
                  </button>} />
              </div>
            )}
            {creating && canCreate && (
              <VisitCreation orderId={orderId} profile={profile.data} pending={create.isPending} error={create.error}
                onClose={() => setCreating(false)}
                onSubmit={createVisit} />
            )}
            {!plannable && !active && (
              <p className="muted">
                {orderStatus === 'NEW' ? 'Najpierw firma serwisowa musi przydzielić zlecenie.'
                  : ['CLOSED', 'COMPLETED', 'CANCELLED'].includes(orderStatus)
                    ? 'Zlecenie jest zakończone lub anulowane. Nie można utworzyć kolejnej wizyty.'
                    : 'Nie można utworzyć wizyty na tym etapie zlecenia.'}
              </p>
            )}
            {data.visits.map((visit) => (
              <VisitCard key={visit.id} visit={visit} timezone={data.timezone} orderStatus={orderStatus}
                isCoordinator={profile.isSuccess ? profile.data.id === visit.coordinatorTechnicianId : undefined}
                availability={data.availability}
                pending={pending}
                fieldErrors={update.variables?.visitId === visit.id ? apiError?.fieldErrors ?? {} : {}}
                onChange={update.reset} onAction={changeVisit} />
            ))}
          </div>
        </div>
      )}
    </section>
  );
}

function WeeklyAvailability({ availability, timezone }: Pick<ServiceVisitsResponse, 'availability' | 'timezone'>) {
  return (
    <section className="card details-card availability-summary">
      <h3 className="details-heading">Dostępność tygodniowa</h3>
      <p>Strefa czasowa: <strong>{timezone}</strong></p>
      <dl>
        {editableWeek(availability).map(({ dayOfWeek, intervals }) => (
          <div key={dayOfWeek}>
            <dt>{WEEKDAYS[dayOfWeek - 1]}</dt>
            <dd>{intervals.map(({ from, to }) => `${from}–${to}`).join(', ') || 'Niedostępne'}</dd>
          </div>
        ))}
      </dl>
    </section>
  );
}

interface VisitCardProps {
  visit: ServiceVisitResponse;
  timezone: string;
  orderStatus: string;
  isCoordinator: boolean | undefined;
  availability: ServiceVisitsResponse['availability'];
  pending: boolean;
  fieldErrors: Record<string, string[]>;
  onChange: () => void;
  onAction: (action: VisitAction) => void;
}

function VisitCard({ visit, timezone, orderStatus, isCoordinator, availability, pending, fieldErrors, onChange, onAction }: VisitCardProps) {
  const proposal = visit.currentProposal;
  const isDraft = visit.status === 'DRAFT';
  const negotiating = isDraft && orderStatus === 'AWAITING_SCHEDULING';
  const canReply = isCoordinator && negotiating && proposal?.proposedBy === 'OWNER';
  const canPropose = isCoordinator && negotiating && !proposal;
  const canStart = isCoordinator && visit.status === 'CONFIRMED' && orderStatus === 'VISIT_CONFIRMED';
  const canComplete = isCoordinator && visit.status === 'IN_PROGRESS' && orderStatus === 'IN_PROGRESS';

  return (
    <section className="card details-card visit-card">
      <div className="visit-heading">
        <h3>Wizyta</h3>
        <span className={`badge ${isDraft ? 'badge-warning' : visit.status === 'CONFIRMED' ? 'badge-success' : 'badge-neutral'}`}>
          {STATUS_LABELS[visit.status]}
        </span>
      </div>
      {proposal && (
        <div>
          <h4>Bieżąca {proposal.proposedBy === 'OWNER' ? 'propozycja właściciela' : 'propozycja koordynatora'}</h4>
          <VisitRange startsAt={proposal.startsAt} endsAt={proposal.endsAt} timezone={timezone} />
          {isDraft && proposal.proposedBy === 'COORDINATOR' && (
            <p className="muted" role="status">Oczekiwanie na odpowiedź właściciela.</p>
          )}
        </div>
      )}
      {visit.startsAt && visit.endsAt && (
        <div>
          <h4>{visit.status === 'CANCELLED' ? 'Termin anulowanej wizyty' : 'Potwierdzony termin'}</h4>
          <VisitRange startsAt={visit.startsAt} endsAt={visit.endsAt} timezone={timezone} />
        </div>
      )}
      {visit.outcome && (
        <div>
          <h4>Wynik wizyty</h4>
          <p>{OUTCOME_LABELS[visit.outcome]}</p>
        </div>
      )}
      {visit.status === 'CONFIRMED' && orderStatus !== 'VISIT_CONFIRMED' && !pending && (
        <p className="muted">Odśwież zlecenie, aby sprawdzić, czy można rozpocząć wizytę.</p>
      )}
      {canStart && (
        <div className="visit-actions">
          <button type="button" className="btn btn-primary" disabled={pending}
            onClick={() => onAction({ action: 'start', visitId: visit.id })}>
            Rozpocznij wizytę
          </button>
        </div>
      )}
      {canComplete && (
        <VisitCompletionForm pending={pending} errors={fieldErrors.outcome} onChange={onChange}
          onSubmit={(outcome) => onAction({ action: 'complete', visitId: visit.id, outcome })} />
      )}
      {isDraft && !negotiating && !pending && <p className="muted">Odśwież zlecenie, aby sprawdzić możliwość uzgodnienia terminu.</p>}
      {negotiating && isCoordinator === false && <p className="muted">Termin może uzgodnić tylko koordynator wizyty.</p>}
      {visit.status === 'CONFIRMED' && isCoordinator === false && <p className="muted">Wizytę może rozpocząć tylko jej koordynator.</p>}
      {canReply && (
        <div className="visit-actions">
          <button type="button" className="btn btn-primary" disabled={pending}
            onClick={() => onAction({ action: 'accept', visitId: visit.id, proposalId: proposal.id })}>
            Zaakceptuj termin
          </button>
          <button type="button" className="btn btn-secondary" disabled={pending}
            onClick={() => onAction({ action: 'reject', visitId: visit.id, proposalId: proposal.id })}>
            Odrzuć termin
          </button>
        </div>
      )}
      {(canPropose || canReply) && (
        <VisitTimeForm key={proposal?.id ?? 'new'} timezone={timezone} counter={Boolean(canReply)} availability={availability}
          pending={pending} fieldErrors={fieldErrors} onChange={onChange}
          onSubmit={(time) => onAction(proposal
            ? { action: 'counter', visitId: visit.id, proposalId: proposal.id, time }
            : { action: 'propose', visitId: visit.id, time })} />
      )}
    </section>
  );
}

function VisitCompletionForm({ pending, errors, onChange, onSubmit }: {
  pending: boolean;
  errors?: string[];
  onChange: () => void;
  onSubmit: (outcome: VisitOutcome) => void;
}) {
  const [outcome, setOutcome] = useState('');

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!pending && (outcome === 'COMPLETED' || outcome === 'REVISIT_REQUIRED')) onSubmit(outcome);
  }

  return (
    <form className="visit-form" onSubmit={submit}>
      <SelectField name="visitOutcome" label="Wynik wizyty" required disabled={pending} value={outcome} errors={errors}
        onChange={(value) => {
          setOutcome(value);
          onChange();
        }}>
        <option value="">Wybierz wynik</option>
        {Object.entries(OUTCOME_LABELS).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </SelectField>
      <button type="submit" className="btn btn-primary" disabled={pending || !outcome}>Zakończ wizytę</button>
    </form>
  );
}

function VisitRange({ startsAt, endsAt, timezone }: { startsAt: string; endsAt: string; timezone: string }) {
  const formatter = new Intl.DateTimeFormat('pl-PL', {
    timeZone: timezone, year: 'numeric', month: 'short', day: 'numeric',
    hour: '2-digit', minute: '2-digit', timeZoneName: 'shortOffset',
  });
  return (
    <dl className="visit-range">
      <div><dt>Od</dt><dd><time dateTime={startsAt}>{formatter.format(new Date(startsAt))}</time></dd></div>
      <div><dt>Do</dt><dd><time dateTime={endsAt}>{formatter.format(new Date(endsAt))}</time></dd></div>
    </dl>
  );
}
