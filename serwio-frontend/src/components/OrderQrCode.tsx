import { AlertTriangle, Loader2, Printer, QrCode } from 'lucide-react';
import QRCode from 'qrcode';
import { useEffect, useState, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { errorMessage } from '../api';
import { useQrHistory } from '../queries';
import type { OrderQrLabelResponse, OrderQrState, QrCodeStatusResponse } from '../types';
import { formatMoment } from '../visitTime';
import { ErrorState } from './DataState';
import { Modal } from './Modal';

const formatDay = (value: string, timeZone: string) =>
  new Date(value).toLocaleDateString('pl-PL', { day: '2-digit', month: '2-digit', year: 'numeric', timeZone });

interface OrderQrCardProps {
  order: OrderQrState & { serviceObjectId: string; timezone: string };
  role: string;
  notice?: ReactNode;
  printLabel?: string;
  actions?: ReactNode;
}

export function OrderQrCard({ order, role, notice, printLabel = 'Drukuj kod QR', actions }: OrderQrCardProps) {
  const [printing, setPrinting] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);
  const company = role === 'SERVICE_COMPANY';
  const request = order.qrReplacementRequest;
  const label = order.qrLabel;

  return (
    <section className="card details-card assignment-card">
      <header className="assignment-header">
        <h2 className="details-heading">Kod QR</h2>
        {order.firstOrder && <span className="badge badge-info">Pierwsze zlecenie</span>}
      </header>

      <QrState code={order.qrCode} replacement={order.replacementQrUnconfirmed} timeZone={order.timezone} />

      {notice}
      {company && (request || order.qrReplacementRequested) && (
        <div className="inline-alert inline-alert-warning qr-request" role="status">
          <AlertTriangle size={14} aria-hidden />
          <div>
            <strong>
              Właściciel prosi o wymianę kodu{request ? ` (zgłoszono ${formatMoment(request.requestedAt, order.timezone)})` : ''}.
            </strong>
            {request?.description && <p className="qr-request-text">{request.description}</p>}
          </div>
        </div>
      )}

      {(label || actions) && (
        <div className="visit-actions">
          {label && (
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => setPrinting(true)}>
              <Printer size={14} aria-hidden /> {printLabel}
            </button>
          )}
          {actions}
        </div>
      )}

      {company && (
        <details className="visit-history" onToggle={(e) => setHistoryOpen(e.currentTarget.open)}>
          <summary>Historia kodów i próśb urządzenia</summary>
          {historyOpen && <QrHistory serviceObjectId={order.serviceObjectId} timeZone={order.timezone} />}
        </details>
      )}

      {printing && label && <QrPrintDialog key={label.path} label={label} onClose={() => setPrinting(false)} />}
    </section>
  );
}

function QrState({ code, replacement, timeZone }: { code: QrCodeStatusResponse | null; replacement: boolean; timeZone: string }) {
  if (!code?.generated) {
    return (
      <dl className="details-list">
        <div>
          <dt>Stan kodu</dt>
          <dd><span className="badge badge-neutral">Nie wygenerowano</span></dd>
        </div>
      </dl>
    );
  }
  const confirmedBy = [code.confirmedAt && formatDay(code.confirmedAt, timeZone), code.confirmedByName?.trim()]
    .filter(Boolean).join(', ');
  return (
    <dl className="details-list assignment-list">
      <div>
        <dt>Stan kodu</dt>
        <dd>
          {code.confirmed ? (
            <>
              <span className="badge badge-success">Naklejony</span>
              {confirmedBy && <span className="details-sub">{confirmedBy}</span>}
            </>
          ) : (
            <span className="badge badge-warning">{replacement ? 'Nowy kod nie potwierdzony' : 'Nie potwierdzony'}</span>
          )}
        </dd>
      </div>
      {code.generatedAt && (
        <div>
          <dt>Wygenerowano</dt>
          <dd>{formatMoment(code.generatedAt, timeZone)}</dd>
        </div>
      )}
    </dl>
  );
}

function useQrImage(path: string) {
  const [image, setImage] = useState<{ src?: string; failed?: boolean }>({});
  useEffect(() => {
    let active = true;
    QRCode.toDataURL(new URL(path, window.location.origin).href, { errorCorrectionLevel: 'M', margin: 1, width: 480 })
      .then((src) => active && setImage({ src }))
      .catch(() => active && setImage({ failed: true }));
    return () => {
      active = false;
    };
  }, [path]);
  return image;
}

export function QrLabel({ label, src }: { label: OrderQrLabelResponse; src: string }) {
  return (
    <div className="qr-label">
      <img src={src} alt="Kod QR urządzenia" className="qr-label-code" />
      <div className="qr-label-text">
        <strong>{label.serviceObjectName}</strong>
        <span>{label.locationName}</span>
        <span>{label.addressLine}, {label.city}</span>
      </div>
    </div>
  );
}

function QrPrintDialog({ label, onClose }: { label: OrderQrLabelResponse; onClose: () => void }) {
  const image = useQrImage(label.path);

  useEffect(() => {
    document.body.classList.add('qr-printing');
    return () => document.body.classList.remove('qr-printing');
  }, []);

  return (
    <Modal title="Etykieta kodu QR" description="Wydrukuj etykietę i naklej ją na urządzenie." onClose={onClose} trapFocus>
      <div className="modal-body qr-preview">
        {image.src ? (
          <QrLabel label={label} src={image.src} />
        ) : image.failed ? (
          <p className="inline-alert inline-alert-error">Nie udało się wygenerować kodu QR.</p>
        ) : (
          <span className="muted"><Loader2 size={16} className="spin" aria-hidden /> Generowanie kodu…</span>
        )}
      </div>
      <footer className="modal-footer">
        <button type="button" className="btn btn-secondary" onClick={onClose}>Zamknij</button>
        <button type="button" className="btn btn-primary" onClick={() => window.print()} disabled={!image.src}>
          <Printer size={14} aria-hidden /> Drukuj
        </button>
      </footer>
      {image.src && createPortal(<div className="qr-print"><QrLabel label={label} src={image.src} /></div>, document.body)}
    </Modal>
  );
}

function QrHistory({ serviceObjectId, timeZone }: { serviceObjectId: string; timeZone: string }) {
  const history = useQrHistory(serviceObjectId, true);
  if (history.isPending) {
    return <p className="muted qr-history-note"><Loader2 size={14} className="spin" aria-hidden /> Ładowanie historii…</p>;
  }
  if (history.isError) {
    return <ErrorState message={errorMessage(history.error)} onRetry={() => void history.refetch()} />;
  }
  const { codes, requests } = history.data;
  const moment = (value: string) => formatMoment(value, timeZone);

  return (
    <div className="qr-history">
      <h3 className="report-heading"><QrCode size={14} aria-hidden /> Kody</h3>
      {codes.length === 0 ? (
        <p className="muted qr-history-note">Urządzenie nie ma jeszcze kodu.</p>
      ) : (
        <ul className="qr-history-list">
          {codes.map((code) => (
            <li key={code.publicId}>
              <div className="visit-head">
                <span className="visit-title">Kod {code.publicId.slice(0, 8)}</span>
                {code.status === 'ACTIVE'
                  ? <span className="badge badge-success">Aktywny</span>
                  : <span className="badge badge-neutral">Unieważniony</span>}
              </div>
              <span className="qr-history-meta">
                {[
                  code.generatedAt && `Wygenerowano ${moment(code.generatedAt)}`,
                  code.confirmedAt ? `naklejono ${moment(code.confirmedAt)}` : 'nie potwierdzono naklejenia',
                  code.revokedAt && `unieważniono ${moment(code.revokedAt)}`,
                  code.previousPublicId && `zastąpił kod ${code.previousPublicId.slice(0, 8)}`,
                ].filter(Boolean).join(' · ')}
              </span>
            </li>
          ))}
        </ul>
      )}

      <h3 className="report-heading">Prośby o wymianę</h3>
      {requests.length === 0 ? (
        <p className="muted qr-history-note">Właściciel nie zgłaszał próśb o wymianę kodu.</p>
      ) : (
        <ul className="qr-history-list">
          {requests.map((r) => (
            <li key={r.id}>
              <div className="visit-head">
                <span className="visit-title">Zgłoszono {moment(r.requestedAt)}</span>
                {r.closedAt
                  ? <span className="badge badge-neutral">Zamknięta</span>
                  : <span className="badge badge-warning">Otwarta</span>}
              </div>
              {r.description && <p className="qr-request-text">{r.description}</p>}
              {r.closedAt && (
                <span className="qr-history-meta">
                  Zamknięto {moment(r.closedAt)}{r.replacementPublicId ? ` · nowy kod ${r.replacementPublicId.slice(0, 8)}` : ''}
                </span>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
