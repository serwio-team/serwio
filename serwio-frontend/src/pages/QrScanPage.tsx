import { useMutation, useQuery } from '@tanstack/react-query';
import { Loader2, QrCode, SearchX, ServerCrash, ShieldAlert } from 'lucide-react';
import { Link, Navigate, useParams } from 'react-router-dom';
import { ApiError, api } from '../api';
import { FullPageMessage } from '../components/FullPageMessage';
import { devicePanelPath } from '../routes';

const PUBLIC_ID_PATTERN = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;

export function QrScanPage() {
  const { publicId } = useParams();

  if (!publicId || !PUBLIC_ID_PATTERN.test(publicId)) {
    return <UnavailableQrCode />;
  }

  return <QrScan key={publicId} publicId={publicId} />;
}

function QrScan({ publicId }: { publicId: string }) {
  const scan = useQuery({
    queryKey: ['qr-codes', publicId],
    queryFn: () => api.resolveQrCode(publicId),
    refetchOnWindowFocus: false,
    gcTime: 0,
  });
  const confirmation = useMutation({
    mutationFn: () => api.confirmQrApplication(publicId),
    onError: (error) => {
      if (error instanceof ApiError && error.status === 404) return scan.refetch();
    },
  });

  if (scan.isPending || scan.isFetching) {
    return (
      <main className="fullpage">
        <div className="fullpage-card" role="status">
          <Loader2 className="spin muted" size={20} aria-hidden />
          <p>Sprawdzanie kodu QR…</p>
        </div>
      </main>
    );
  }
  if (scan.isError) {
    const status = scan.error instanceof ApiError ? scan.error.status : undefined;
    if (status === 401) return null;
    if (status === 404 || status === 403) return <UnavailableQrCode forbidden={status === 403} />;
    return (
      <FullPageMessage icon={<ServerCrash size={20} />} title="Nie udało się sprawdzić kodu QR">
        <button type="button" className="btn btn-primary" onClick={() => void scan.refetch()}>
          Spróbuj ponownie
        </button>
      </FullPageMessage>
    );
  }

  const code = scan.data;
  if (code.status === 'REVOKED') {
    return (
      <FullPageMessage icon={<QrCode size={20} />} title="Kod QR jest nieaktualny">
        <p>Skontaktuj się z firmą serwisową.</p>
        <Link to="/" className="btn btn-secondary">Przejdź do strony głównej</Link>
      </FullPageMessage>
    );
  }

  const destination = code.target === 'DEVICE_PANEL'
    ? devicePanelPath(code.serviceObjectId)
    : `/service-objects/${encodeURIComponent(code.serviceObjectId)}`;
  if (!code.canConfirmApplication || confirmation.isSuccess) {
    return <Navigate to={destination} replace />;
  }

  const status = confirmation.error instanceof ApiError ? confirmation.error.status : undefined;
  if (status === 401) return null;
  if (status === 403) return <UnavailableQrCode forbidden />;

  return (
    <FullPageMessage
      icon={<QrCode size={20} />}
      title={<span className="qr-confirm-question">Czy kod jest poprawnie naklejony na urządzeniu {code.serviceObjectName}?</span>}
    >
      {confirmation.isError && (
        <p role="alert">Nie udało się potwierdzić naklejenia kodu. Spróbuj ponownie.</p>
      )}
      <button
        type="button"
        className="btn btn-primary btn-block qr-confirm-button"
        disabled={confirmation.isPending}
        onClick={() => confirmation.mutate()}
      >
        {confirmation.isPending ? 'Zapisywanie…' : 'Potwierdzam'}
      </button>
    </FullPageMessage>
  );
}

function UnavailableQrCode({ forbidden = false }: { forbidden?: boolean }) {
  return (
    <FullPageMessage
      icon={forbidden ? <ShieldAlert size={20} /> : <SearchX size={20} />}
      title={forbidden ? 'Brak dostępu' : 'Kod QR jest niedostępny'}
    >
      <p>{forbidden ? 'Nie masz dostępu do tego kodu QR.' : 'Kod QR jest nieznany lub nie masz do niego dostępu.'}</p>
      <Link to="/" className="btn btn-secondary">Przejdź do strony głównej</Link>
    </FullPageMessage>
  );
}
