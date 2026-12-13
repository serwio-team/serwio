import { AlertTriangle, RefreshCw } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { ApiError } from '../api';
import { useReplaceOrderQr } from '../queries';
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

  function replaceCode() {
    if (!confirmingId || replacement.isPending) return;
    if (!order.canReplaceQr || confirmingId !== publicId) {
      setConfirmingId(undefined);
      toast.error('Kod QR lub uprawnienia do jego wymiany uległy zmianie.');
      return;
    }
    replacement.mutate(confirmingId, {
      onSuccess: () => toast.success('Wygenerowano nowy kod QR. Możesz go teraz wydrukować.'),
      onError: (error) => {
        if (error instanceof ApiError && error.status === 401) return;
        toast.error('Nie udało się wymienić kodu QR. Sprawdź aktualny kod i dostępność wymiany.');
      },
      onSettled: () => setConfirmingId(undefined),
    });
  }

  return (
    <>
      {(request || order.qrReplacementRequested) && (
        <div className="inline-alert inline-alert-warning qr-request" role="status">
          <AlertTriangle size={14} aria-hidden />
          <div>
            <strong>Właściciel prosi o wymianę kodu QR.</strong>
            {request && <span className="details-sub">Zgłoszono {formatMoment(request.requestedAt, order.timezone)}</span>}
            {request?.description && <p className="qr-request-text">{request.description}</p>}
          </div>
        </div>
      )}
      <OrderQrCard
        order={{ ...order, qrReplacementRequest: null, qrReplacementRequested: false }}
        role="TECHNICIAN"
        actions={
          <>
            {actions}
            {order.canReplaceQr && publicId && (
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setConfirmingId(publicId)}>
                <RefreshCw size={14} aria-hidden /> Wygeneruj nowy kod
              </button>
            )}
          </>
        }
      />
      {confirmingId && (
        <ConfirmDialog
          title="Wygenerować nowy kod QR?"
          message="Po wygenerowaniu nowego kodu stary kod przestanie działać. Wydrukuj nową etykietę i zastąp nią dotychczasową."
          confirmLabel="Wygeneruj nowy kod"
          pendingLabel="Generowanie…"
          pending={replacement.isPending}
          onConfirm={replaceCode}
          onCancel={() => setConfirmingId(undefined)}
        />
      )}
    </>
  );
}
