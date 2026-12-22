import { AlertTriangle, RefreshCw } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { ApiError } from '../api';
import { isTemporaryApiError, useReplaceOrderQr } from '../queries';
import type { TechnicianServiceOrderResponse } from '../types';
import { formatMoment } from '../visitTime';
import { ConfirmDialog } from './Modal';
import { OrderQrCard } from './OrderQrCode';
import { useToast } from './Toast';

export function TechnicianOrderQrCard({ order, userId, actions }: {
  order: TechnicianServiceOrderResponse;
  userId: string;
  actions: ReactNode;
}) {
  const [confirmingId, setConfirmingId] = useState<string>();
  const replacement = useReplaceOrderQr(userId, order.id);
  const toast = useToast();
  const publicId = /^\/o\/([^/]+)$/.exec(order.qrLabel?.path ?? '')?.[1];
  const request = order.qrReplacementRequest;
  const open = Boolean(request) || order.qrReplacementRequested;
  const latest = order.latestQrReplacementRequest;
  const fulfilledAt = latest?.replacementPublicId === publicId ? latest?.closedAt : null;
  const replaced = !open && publicId && (order.replacementQrUnconfirmed || fulfilledAt || replacement.data?.publicId === publicId);

  function replaceCode() {
    if (!confirmingId || replacement.isPending) return;
    if (!order.canReplaceQr || confirmingId !== publicId) {
      setConfirmingId(undefined);
      toast.error('Kod QR lub uprawnienia do jego wymiany uległy zmianie.');
      return;
    }
    replacement.mutate(confirmingId, {
      onSuccess: () => toast.success('Wymieniono kod QR.'),
      onError: (error) => {
        if (error instanceof ApiError && error.status === 401) return;
        if (isTemporaryApiError(error)) {
          toast.error('Nie udało się potwierdzić wyniku wymiany. Sprawdź stan kodu przed ponowną próbą.');
          return;
        }
        toast.error('Nie udało się wymienić kodu QR. Sprawdź aktualny kod i dostępność wymiany.');
      },
      onSettled: () => setConfirmingId(undefined),
    });
  }

  const notice = (
    <>
      {open && (
        <div className="inline-alert inline-alert-warning qr-request" role="status">
          <AlertTriangle size={14} aria-hidden />
          <div>
            <strong>Prośba właściciela o wymianę kodu QR <span className="badge badge-warning">Otwarta</span></strong>
            {request && <span className="details-sub">Zgłoszono {formatMoment(request.requestedAt, order.timezone)}</span>}
            {request && <p className="qr-request-text">{request.description
              ? <><strong>Opis zgłoszenia</strong><br />{request.description}</>
              : 'Właściciel nie podał opisu.'}</p>}
          </div>
        </div>
      )}
      {replaced && (
        <div className="proposal-box qr-request" role="status">
          <strong>Kod QR został wymieniony. Poprzednia etykieta jest już nieważna.</strong>
          {fulfilledAt ? (
            <span>Prośba właściciela <span className="badge badge-success">Zrealizowana</span> {formatMoment(fulfilledAt, order.timezone)}</span>
          ) : !replacement.isPending && <span>Brak otwartej prośby o wymianę.</span>}
          <span>Możesz teraz wydrukować nową etykietę{order.replacementQrUnconfirmed && ' i nakleić ją na urządzenie'}.</span>
        </div>
      )}
    </>
  );

  return (
    <>
      <OrderQrCard
        order={order}
        notice={notice}
        printLabel={replaced ? 'Drukuj nową etykietę' : undefined}
        role="TECHNICIAN"
        actions={
          <>
            {actions}
            {order.canReplaceQr && publicId && (
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setConfirmingId(publicId)}>
                <RefreshCw size={14} aria-hidden /> Wymień kod QR
              </button>
            )}
          </>
        }
      />
      {confirmingId && (
        <ConfirmDialog
          title="Wymienić kod QR?"
          message={<>
            <strong>Po potwierdzeniu wymiany poprzednia etykieta z kodem QR przestanie działać.</strong>
            {' '}Wydrukuj nową etykietę i zastąp nią dotychczasową.
            {open && ' Prośba właściciela zostanie oznaczona jako zrealizowana.'}
          </>}
          confirmLabel="Wymień kod QR"
          pendingLabel="Wymiana…"
          pending={replacement.isPending}
          onConfirm={replaceCode}
          onCancel={() => setConfirmingId(undefined)}
        />
      )}
    </>
  );
}
