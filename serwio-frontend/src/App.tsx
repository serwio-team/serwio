import { useQueryClient } from '@tanstack/react-query';
import { Loader2, SearchX, ServerCrash, ShieldAlert } from 'lucide-react';
import { useEffect, useRef } from 'react';
import { Link, Navigate, Outlet, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { ApiError, UNAUTHORIZED_EVENT, api, errorMessage } from './api';
import { AppLayout } from './components/AppLayout';
import { FullPageMessage } from './components/FullPageMessage';
import { BranchDetailsPage } from './pages/BranchDetailsPage';
import { BranchesPage } from './pages/BranchesPage';
import { CompanyDashboardPage } from './pages/CompanyDashboardPage';
import { CompanyOrdersPage } from './pages/CompanyOrdersPage';
import { DevicePanelPage } from './pages/DevicePanelPage';
import { LocationsPage } from './pages/LocationsPage';
import { OrdersPage } from './pages/OrdersPage';
import { QrScanPage } from './pages/QrScanPage';
import { ServiceObjectDetailsPage } from './pages/ServiceObjectDetailsPage';
import { ServiceObjectsPage } from './pages/ServiceObjectsPage';
import { ServiceOrderDetailsPage } from './pages/ServiceOrderDetailsPage';
import { SignInPage } from './pages/SignInPage';
import { SignUpPage } from './pages/SignUpPage';
import { TechnicianDashboardPage } from './pages/TechnicianDashboardPage';
import { TechnicianOrdersPage } from './pages/TechnicianOrdersPage';
import { TechniciansPage } from './pages/TechniciansPage';
import { queryKeys, useCurrentUser } from './queries';

const HOME_BY_ROLE: Record<string, string> = {
  ASSET_OWNER: '/locations',
  SERVICE_COMPANY: '/company',
  TECHNICIAN: '/technician',
};

export function App() {
  return (
    <>
      <SessionWatcher />
      <Routes>
        <Route path="/sign-in" element={<SignInPage />} />
        <Route path="/sign-up" element={<SignUpPage />} />
        <Route index element={<RequireRole />} />
        <Route element={<RequireRole standalone />}>
          <Route path="/o/:publicId" element={<QrScanPage />} />
        </Route>
        <Route element={<RequireRole roles={['SERVICE_COMPANY', 'TECHNICIAN']} />}>
          <Route path="/service-objects/:id/panel" element={<DevicePanelPage />} />
        </Route>
        <Route element={<RequireRole role="ASSET_OWNER" />}>
          <Route path="/locations" element={<LocationsPage />} />
          <Route path="/service-objects" element={<ServiceObjectsPage />} />
          <Route path="/service-objects/:id" element={<ServiceObjectDetailsPage />} />
          <Route path="/orders" element={<OrdersPage />} />
          <Route path="/orders/:id" element={<ServiceOrderDetailsPage />} />
        </Route>
        <Route element={<RequireRole role="TECHNICIAN" />}>
          <Route path="/technician" element={<TechnicianDashboardPage />} />
          <Route path="/technician/orders" element={<TechnicianOrdersPage />} />
          <Route path="/technician/orders/:id" element={<ServiceOrderDetailsPage />} />
        </Route>
        <Route element={<RequireRole role="SERVICE_COMPANY" />}>
          <Route path="/company" element={<CompanyDashboardPage />} />
          <Route path="/company/branches" element={<BranchesPage />} />
          <Route path="/company/branches/:id" element={<BranchDetailsPage />} />
          <Route path="/company/technicians" element={<TechniciansPage />} />
          <Route path="/company/orders" element={<CompanyOrdersPage />} />
          <Route path="/company/orders/:id" element={<ServiceOrderDetailsPage />} />
        </Route>
        <Route path="*" element={<NotFound />} />
      </Routes>
    </>
  );
}

function RequireRole({ role, roles, standalone = false }: { role?: string; roles?: string[]; standalone?: boolean }) {
  const currentUser = useCurrentUser();
  const location = useLocation();

  if (currentUser.isPending) {
    return (
      <div className="fullpage">
        <Loader2 size={20} className="spin muted" aria-label="Sprawdzanie sesji" />
      </div>
    );
  }
  if (currentUser.isError) {
    if (currentUser.error instanceof ApiError && currentUser.error.status === 401) {
      return <Navigate to="/sign-in" replace state={{ from: location.pathname + location.search + location.hash }} />;
    }
    return (
      <FullPageMessage icon={<ServerCrash size={20} />} title="Brak połączenia z serwerem">
        <p>{errorMessage(currentUser.error)}</p>
        <p className="muted">Upewnij się, że backend działa na <code>localhost:8080</code>.</p>
        <button type="button" className="btn btn-primary" onClick={() => void currentUser.refetch()}>
          Spróbuj ponownie
        </button>
      </FullPageMessage>
    );
  }
  const home = HOME_BY_ROLE[currentUser.data.role];
  if (!home) {
    return (
      <FullPageMessage icon={<ShieldAlert size={20} />} title="Brak dostępu">
        <p>Konto {currentUser.data.email} nie ma dostępu do panelu.</p>
        <LogoutButton />
      </FullPageMessage>
    );
  }
  if (standalone) return <Outlet />;
  if (roles && !roles.includes(currentUser.data.role)) {
    return (
      <FullPageMessage icon={<ShieldAlert size={20} />} title="Brak dostępu">
        <p>Twoje konto nie ma dostępu do tego panelu.</p>
        <Link to={home} className="btn btn-primary">Przejdź do strony głównej</Link>
      </FullPageMessage>
    );
  }
  if (!roles && currentUser.data.role !== role) {
    return <Navigate to={home} replace />;
  }
  return (
    <AppLayout user={currentUser.data}>
      <Outlet context={currentUser.data} />
    </AppLayout>
  );
}

function NotFound() {
  return (
    <FullPageMessage icon={<SearchX size={20} />} title="Nie znaleziono strony">
      <p>Ta strona nie istnieje.</p>
      <Link to="/" className="btn btn-primary">Przejdź do panelu</Link>
    </FullPageMessage>
  );
}

function SessionWatcher() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const location = useLocation();
  const current = useRef(location);
  current.current = location;

  useEffect(() => {
    const onUnauthorized = () => {
      if (!queryClient.getQueryData(queryKeys.currentUser)) return;
      const { pathname, search, hash } = current.current;
      queryClient.clear();
      navigate('/sign-in', { replace: true, state: { reason: 'expired', from: pathname + search + hash } });
    };
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
  }, [queryClient, navigate]);

  return null;
}

function LogoutButton() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  return (
    <button
      type="button"
      className="btn btn-secondary"
      onClick={async () => {
        await api.logout().catch(() => undefined);
        queryClient.clear();
        navigate('/sign-in', { replace: true, state: { reason: 'signed-out' } });
      }}
    >
      Wyloguj się
    </button>
  );
}
