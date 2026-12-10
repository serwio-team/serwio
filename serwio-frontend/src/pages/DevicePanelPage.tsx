import { ArrowLeft, Loader2, ShieldAlert } from 'lucide-react';
import { Link, useOutletContext, useParams } from 'react-router-dom';
import { ApiError } from '../api';
import { EmptyState, ErrorState } from '../components/DataState';
import { serviceObjectTypeLabel } from '../components/ServiceObjectForm';
import { serviceOrderTypeLabel } from '../components/ServiceOrderForm';
import { FinalReportDetails } from '../components/ServiceWorkReport';
import { ServiceOrderStatusBadge } from '../components/StatusBadge';
import { useDevicePanel } from '../queries';
import type { DevicePanelOrder, DevicePanelResponse, UserAccountResponse } from '../types';
import { formatMoment } from '../visitTime';

export function DevicePanelPage() {
  const { id = '' } = useParams<'id'>();
  const user = useOutletContext<UserAccountResponse>();
  const company = user.role === 'SERVICE_COMPANY';
  const ordersPath = company ? '/company/orders' : '/technician/orders';
  const panel = useDevicePanel(id, user.id);

  if (panel.error instanceof ApiError && panel.error.status === 401) return null;

  return (
    <>
      <Link to={ordersPath} className="back-link">
        <ArrowLeft size={14} aria-hidden /> {company ? 'Zlecenia' : 'Moje zlecenia'}
      </Link>
      <header className="page-header device-panel-header">
        <div>
          <h1>{panel.isSuccess ? panel.data.name : 'Panel urządzenia'}</h1>
          {panel.isSuccess && <p>Panel urządzenia</p>}
        </div>
      </header>
      {panel.isPending ? (
        <div className="card details-card visit-loading" role="status">
          <Loader2 className="spin" size={16} aria-hidden /> Ładowanie panelu urządzenia…
        </div>
      ) : panel.isError ? (
        <section className="card">
          {panel.error instanceof ApiError && (panel.error.status === 403 || panel.error.status === 404) ? (
            <EmptyState icon={ShieldAlert} title="Brak dostępu do urządzenia"
              description="Urządzenie jest niedostępne lub nie masz do niego dostępu." />
          ) : (
            <ErrorState message="Nie udało się wczytać panelu urządzenia." onRetry={() => void panel.refetch()} />
          )}
        </section>
      ) : (
        <DevicePanel panel={panel.data} ordersPath={ordersPath} />
      )}
    </>
  );
}

function DevicePanel({ panel, ordersPath }: { panel: DevicePanelResponse; ordersPath: string }) {
  const { location, currentOrder, orderHistory, finalReports } = panel;
  const orderUrl = (id: string) => `${ordersPath}/${encodeURIComponent(id)}`;
  const orderTypes = new Map(orderHistory.map((order) => [order.id, order.orderType]));
  if (currentOrder) orderTypes.set(currentOrder.id, currentOrder.orderType);
  const fields = [
    ['Typ', serviceObjectTypeLabel(panel.type)],
    ['Producent', panel.manufacturer],
    ['Model', panel.model],
    ['Numer seryjny', panel.serialNumber],
  ];

  return (
    <div className="details-layout device-panel-layout">
      <section className="card details-card">
        <h2 className="details-heading">Dane urządzenia</h2>
        <dl className="details-list">
          {fields.map(([label, value]) => (
            <div key={label}>
              <dt>{label}</dt>
              <dd>{value || '—'}</dd>
            </div>
          ))}
        </dl>
      </section>
      <section className="card details-card">
        <h2 className="details-heading">Lokalizacja</h2>
        <dl className="details-list">
          <div>
            <dt>Nazwa</dt>
            <dd>{location.name}</dd>
          </div>
          <div>
            <dt>Adres</dt>
            <dd>
              {location.addressLine}
              <span className="details-sub">{location.postalCode} {location.city}, {location.country}</span>
            </dd>
          </div>
          <div>
            <dt>Strefa czasowa</dt>
            <dd>{location.timezone}</dd>
          </div>
        </dl>
      </section>
      <section className="card details-card device-panel-wide">
        <h2 className="details-heading">Bieżące zlecenie</h2>
        {currentOrder ? (
          <PanelOrder order={currentOrder} to={orderUrl(currentOrder.id)} timeZone={location.timezone} />
        ) : <p className="muted">Brak bieżącego zlecenia.</p>}
      </section>
      <section className="card details-card device-panel-wide">
        <h2 className="details-heading">Historia zleceń</h2>
        {orderHistory.length ? (
          <ul className="device-panel-list">
            {orderHistory.map((order) => (
              <li key={order.id}><PanelOrder order={order} to={orderUrl(order.id)} timeZone={location.timezone} /></li>
            ))}
          </ul>
        ) : <p className="muted">Brak zleceń w historii.</p>}
      </section>
      <section className="card details-card device-panel-wide">
        <h2 className="details-heading">Sfinalizowane raporty</h2>
        {finalReports.length ? (
          <ul className="device-panel-list">
            {finalReports.map((report) => {
              const orderType = orderTypes.get(report.serviceOrderId);
              return (
                <li key={report.id}>
                  <details className="device-panel-report">
                    <summary>
                      {orderType ? `Raport • ${serviceOrderTypeLabel(orderType)}` : 'Raport serwisowy'}
                      {report.finalizedAt && ` • ${formatMoment(report.finalizedAt, location.timezone)}`}
                    </summary>
                    <FinalReportDetails report={report} orderType={orderType ?? ''} />
                    <Link to={orderUrl(report.serviceOrderId)} className="cell-link">Szczegóły zlecenia</Link>
                  </details>
                </li>
              );
            })}
          </ul>
        ) : <p className="muted">Brak sfinalizowanych raportów.</p>}
      </section>
    </div>
  );
}

function PanelOrder({ order, to, timeZone }: { order: DevicePanelOrder; to: string; timeZone: string }) {
  return (
    <div>
      <div className="visit-head">
        <Link to={to} className="cell-link">{serviceOrderTypeLabel(order.orderType)}</Link>
        <ServiceOrderStatusBadge status={order.currentStatus} />
      </div>
      <p className="details-sub">Utworzono {formatMoment(order.createdAt, timeZone)}</p>
      {order.closedAt && <p className="details-sub">Zakończono {formatMoment(order.closedAt, timeZone)}</p>}
    </div>
  );
}
