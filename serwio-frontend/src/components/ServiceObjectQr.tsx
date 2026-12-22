import { Loader2, RefreshCw } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { ApiError, errorMessage } from '../api';
import { useRequestQrReplacement } from '../queries';
import type { ServiceObjectResponse } from '../types';
import { TextareaField } from './Field';
import { Modal } from './Modal';
import { useToast } from './Toast';

const MAX_DESCRIPTION_LENGTH = 100000;
const REQUEST_TIMING = 'Prośba zostanie rozpatrzona podczas najbliższej naprawy lub przeglądu technicznego urządzenia.';

const formatMoment = (value: string) =>
  new Date(value).toLocaleString('pl-PL', { dateStyle: 'medium', timeStyle: 'short' });

const formatDay = (value: string) =>
  new Date(value).toLocaleDateString('pl-PL', { day: '2-digit', month: '2-digit', year: 'numeric' });

function replacementError(error: unknown): string {
  if (error instanceof ApiError && error.code === 'QR_REPLACEMENT_ALREADY_REQUESTED') {
    return 'Prośba o wymianę kodu jest już otwarta.';
  }
  if (error instanceof ApiError && error.code === 'QR_CODE_NOT_GENERATED') {
    return 'To urządzenie nie ma jeszcze kodu QR do wymiany.';
  }
  if (error instanceof ApiError && error.status === 404) {
    return 'To urządzenie nie istnieje albo jest nieaktywne.';
  }
  return errorMessage(error);
}

export function ServiceObjectQrCard({ object }: { object: ServiceObjectResponse }) {
  const [requesting, setRequesting] = useState(false);
  const code = object.qrCode;
  const generated = Boolean(code?.generated);
  const request = object.qrReplacementRequest;
  const openRequest = Boolean(request) || object.qrReplacementRequested;
  const latest = object.latestQrReplacementRequest;
  const confirmedBy = [code?.confirmedAt && formatDay(code.confirmedAt), code?.confirmedByName?.trim()].filter(Boolean).join(', ');

  return (
    <section className="card details-card assignment-card">
      <header className="assignment-header">
        <h2 className="details-heading">Kod QR</h2>
        {!generated ? (
          <span className="badge badge-neutral">Brak kodu</span>
        ) : code?.confirmed ? (
          <span className="badge badge-success">Naklejony</span>
        ) : (
          <span className="badge badge-info">Aktywny</span>
        )}
      </header>

      {!generated ? (
        <p className="outcome-summary">
          {object.qrWillBeGenerated
            ? 'Urządzenie nie ma jeszcze kodu. Wygenerujemy go przy pierwszym zleceniu, a serwisant naklei go podczas wizyty.'
            : 'Urządzenie nie ma kodu QR.'}
        </p>
      ) : (
        <dl className="details-list assignment-list">
          <div>
            <dt>Stan kodu</dt>
            <dd>
              {code?.confirmed
                ? <>Naklejony{confirmedBy && <span className="details-sub">{confirmedBy}</span>}</>
                : object.replacementQrUnconfirmed
                  ? 'Nowy kod czeka na naklejenie'
                  : 'Aktywny, czeka na naklejenie'}
            </dd>
          </div>
          {code?.generatedAt && (
            <div>
              <dt>Wygenerowano</dt>
              <dd>{formatMoment(code.generatedAt)}</dd>
            </div>
          )}
        </dl>
      )}

      {openRequest && (
        <div className="proposal-box qr-request" role="status">
          <strong>Prośba o wymianę kodu QR <span className="badge badge-warning">Otwarta</span></strong>
          {request && <span className="details-sub">Zgłoszono {formatMoment(request.requestedAt)}</span>}
          <span className="muted">{REQUEST_TIMING}</span>
          {request?.description && <p className="qr-request-text">{request.description}</p>}
        </div>
      )}

      {!openRequest && latest?.closedAt && (
        <div className="proposal-box qr-request" role="status">
          <strong>Ostatnia prośba o wymianę kodu QR <span className="badge badge-success">Zrealizowana</span></strong>
          <span className="details-sub">
            Zgłoszono {formatMoment(latest.requestedAt)} · Zrealizowano {formatMoment(latest.closedAt)}
          </span>
          {latest.replacementPublicId === object.publicId && object.publicId && (
            <span>Wygenerowano nowy kod QR. Poprzednia etykieta jest już nieważna.</span>
          )}
        </div>
      )}

      {generated && object.active && !openRequest && (
        <div className="visit-actions">
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => setRequesting(true)}>
            <RefreshCw size={14} aria-hidden /> Poproś o wymianę kodu QR
          </button>
        </div>
      )}

      {requesting && <QrReplacementModal object={object} onClose={() => setRequesting(false)} />}
    </section>
  );
}

function QrReplacementModal({ object, onClose }: { object: ServiceObjectResponse; onClose: () => void }) {
  const [description, setDescription] = useState('');
  const [fieldErrors, setFieldErrors] = useState<Record<string, string[]>>({});
  const request = useRequestQrReplacement(object.id);
  const toast = useToast();
  const formError = request.isError && !fieldErrors.description?.length ? replacementError(request.error) : null;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (request.isPending) return;
    setFieldErrors({});
    const text = description.trim();
    request.mutate(text === '' ? null : text, {
      onSuccess: () => {
        toast.success(`Wysłano prośbę o wymianę kodu QR. ${REQUEST_TIMING}`);
        onClose();
      },
      onError: (e) => {
        if (e instanceof ApiError && e.status === 409) {
          toast.error(replacementError(e));
          onClose();
        } else if (e instanceof ApiError) {
          setFieldErrors(e.fieldErrors);
        }
      },
    });
  }

  return (
    <Modal title="Poproś o wymianę kodu QR" description={object.name} onClose={() => !request.isPending && onClose()}>
      <form onSubmit={submit} noValidate>
        <div className="modal-body">
          {formError && <div className="inline-alert inline-alert-error" role="alert">{formError}</div>}
          <p className="muted qr-request-intro">
            Użyj tej opcji, jeśli etykieta jest uszkodzona, nieczytelna lub zaginęła.
          </p>
          <p className="qr-request-intro">{REQUEST_TIMING} Wysłanie prośby nie tworzy osobnego zlecenia serwisowego.</p>
          <TextareaField
            label="Opis"
            name="description"
            rows={4}
            value={description}
            onChange={(v) => {
              setDescription(v);
              setFieldErrors((f) => ({ ...f, description: [] }));
            }}
            errors={fieldErrors.description}
            maxLength={MAX_DESCRIPTION_LENGTH}
            placeholder="Co się stało z etykietą?"
            autoFocus
          />
        </div>
        <footer className="modal-footer">
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={request.isPending}>Anuluj</button>
          <button type="submit" className="btn btn-primary" disabled={request.isPending}>
            {request.isPending && <Loader2 size={14} className="spin" aria-hidden />}
            {request.isPending ? 'Wysyłanie…' : 'Wyślij prośbę'}
          </button>
        </footer>
      </form>
    </Modal>
  );
}
