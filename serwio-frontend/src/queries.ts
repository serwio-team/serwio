import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ApiError, PAGE_SIZE, api } from './api';
import type {
  VisitStaffingRequest,
  VisitTimeRange,
  OrderAssignmentRequest,
  AvailabilityRequest,
  LocationRequest,
  PasswordChangeRequest,
  ReportDraftRequest,
  ServiceBranchRequest,
  ServiceObjectRequest,
  ServiceOrderRequest,
  ServiceOrderResponse,
  ServiceVisitResponse,
  ServiceVisitsResponse,
  TechnicianCreateRequest,
  TechnicianPasswordRequest,
  TechnicianServiceOrderResponse,
  TechnicianUpdateRequest,
  VisitAction,
} from './types';

export const queryKeys = {
  currentUser: ['users', 'me'] as const,
  currentOwner: ['owners', 'me'] as const,
  currentCompany: ['companies', 'me'] as const,
  currentTechnician: ['technicians', 'me'] as const,
  locations: ['locations'] as const,
  locationList: ['locations', 'list'] as const,
  allLocations: ['locations', 'all'] as const,
  location: (id: string) => ['locations', 'detail', id] as const,
  availability: (id: string) => ['locations', 'availability', id] as const,
  serviceObjects: ['service-objects'] as const,
  serviceObjectList: (locationId?: string) => ['service-objects', 'list', locationId ?? 'all'] as const,
  serviceObject: (id: string) => ['service-objects', 'detail', id] as const,
  devicePanel: (id: string, userId: string) => ['service-objects', 'panel', id, userId] as const,
  qrHistory: (id: string) => ['service-objects', 'qr-history', id] as const,
  serviceOrders: ['service-orders'] as const,
  serviceOrderList: (statuses: string[]) => ['service-orders', 'list', statuses.join(',')] as const,
  companyOrderList: (status?: string) => ['service-orders', 'company', status ?? 'all'] as const,
  orderAssignment: (id: string) => ['service-orders', 'assignment', id] as const,
  orderVisits: (id: string) => ['service-orders', 'visits', id] as const,
  visitCandidates: (id: string) => ['service-orders', 'visit-candidates', id] as const,
  serviceReport: (id: string) => ['service-orders', 'report', id] as const,
  serviceOrder: (id: string) => ['service-orders', 'detail', id] as const,
  technicianOrderList: (userId: string) => ['technician-orders', userId, 'list'] as const,
  technicianOrder: (userId: string, id: string) => ['technician-orders', userId, 'detail', id] as const,
  serviceVisits: (userId: string, orderId: string) => ['service-visits', userId, orderId] as const,
  technicianVisitCandidates: (userId: string, orderId: string) => ['visit-candidates', userId, orderId] as const,
  technicianServiceReport: (userId: string, orderId: string) => ['service-report', userId, orderId] as const,
  companySummary: ['companies', 'me', 'summary'] as const,
  branches: ['branches'] as const,
  branchList: ['branches', 'list'] as const,
  allBranches: ['branches', 'all'] as const,
  branch: (id: string) => ['branches', 'detail', id] as const,
  technicians: ['technicians'] as const,
  allTechnicians: ['technicians', 'all'] as const,
  technicianList: (branchId?: string) => ['technicians', 'list', branchId ?? 'all'] as const,
  technician: (id: string) => ['technicians', 'detail', id] as const,
};

function nextPage<T>(lastPage: T[], pages: T[][]): number | undefined {
  return lastPage.length < PAGE_SIZE ? undefined : pages.length;
}

export function useCurrentUser() {
  return useQuery({ queryKey: queryKeys.currentUser, queryFn: api.currentUser });
}

export function useCurrentOwner(enabled = true) {
  return useQuery({ queryKey: queryKeys.currentOwner, queryFn: api.currentOwner, enabled });
}

export function useCurrentCompany(enabled = true) {
  return useQuery({ queryKey: queryKeys.currentCompany, queryFn: api.currentCompany, enabled });
}

export function useCurrentTechnician(enabled = true) {
  return useQuery({ queryKey: queryKeys.currentTechnician, queryFn: api.currentTechnician, enabled });
}

export function useChangeOwnPassword() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (data: PasswordChangeRequest) => api.changeOwnPassword(data),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.currentUser }),
  });
}

export function useLocationList() {
  return useInfiniteQuery({
    queryKey: queryKeys.locationList,
    queryFn: ({ pageParam }) => api.listLocations(pageParam),
    initialPageParam: 0,
    getNextPageParam: nextPage,
  });
}

export function useAllLocations() {
  return useQuery({ queryKey: queryKeys.allLocations, queryFn: api.allLocations });
}

export function useLocation(id: string | undefined) {
  return useQuery({
    queryKey: queryKeys.location(id ?? ''),
    queryFn: () => api.getLocation(id!),
    enabled: Boolean(id),
  });
}

export function useAvailability(id: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.availability(id),
    queryFn: () => api.getAvailability(id),
    enabled,
    refetchOnWindowFocus: false,
  });
}

export function useSaveAvailability(id: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (data: AvailabilityRequest) => api.saveAvailability(id, data),
    onSuccess: (saved) => queryClient.setQueryData(queryKeys.availability(id), saved),
  });
}

export function useServiceObjectList(locationId: string | undefined) {
  return useInfiniteQuery({
    queryKey: queryKeys.serviceObjectList(locationId),
    queryFn: ({ pageParam }) => api.listServiceObjects(pageParam, locationId),
    initialPageParam: 0,
    getNextPageParam: nextPage,
  });
}

export function useServiceObject(id: string | undefined) {
  return useQuery({
    queryKey: queryKeys.serviceObject(id ?? ''),
    queryFn: () => api.getServiceObject(id!),
    enabled: Boolean(id),
  });
}

export function useDevicePanel(id: string, userId: string) {
  return useQuery({
    queryKey: queryKeys.devicePanel(id, userId),
    queryFn: () => api.getDevicePanel(id),
    gcTime: 0,
  });
}

export function useRequestQrReplacement(serviceObjectId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (description: string | null) => api.requestQrReplacement(serviceObjectId, description),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.serviceObject(serviceObjectId) }),
  });
}

export function useSaveLocation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, data }: { id?: string; data: LocationRequest }) =>
      id ? api.updateLocation(id, data) : api.createLocation(data),
    onSuccess: (_saved, { id }) => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.locations });
      if (id) void queryClient.invalidateQueries({ queryKey: queryKeys.serviceObjects });
    },
    onError: (error) => {
      if (isNotFound(error)) void queryClient.invalidateQueries({ queryKey: queryKeys.locations });
    },
  });
}

const isNotFound = (error: unknown) => error instanceof ApiError && error.status === 404;

export function useDeleteLocation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.deleteLocation(id),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.locations }),
  });
}

export function useSaveServiceObject() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, data }: { id?: string; data: ServiceObjectRequest }) =>
      id ? api.updateServiceObject(id, data) : api.createServiceObject(data),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.serviceObjects }),
    onError: (error) => {
      if (!isNotFound(error)) return;
      void queryClient.invalidateQueries({ queryKey: queryKeys.serviceObjects });
      void queryClient.invalidateQueries({ queryKey: queryKeys.locations });
    },
  });
}

export function useDeleteServiceObject() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.deleteServiceObject(id),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.serviceObjects }),
  });
}

export function useServiceOrderList(statuses: string[]) {
  return useInfiniteQuery({
    queryKey: queryKeys.serviceOrderList(statuses),
    queryFn: ({ pageParam }) => api.listServiceOrders(statuses, pageParam),
    initialPageParam: 0,
    getNextPageParam: (lastPage) => lastPage.nextPage,
  });
}

export function useCompanyServiceOrderList(status: string | undefined) {
  return useInfiniteQuery({
    queryKey: queryKeys.companyOrderList(status),
    queryFn: ({ pageParam }) => api.listCompanyServiceOrders(pageParam, status),
    initialPageParam: 0,
    getNextPageParam: nextPage,
  });
}

export function useOrderAssignment(id: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.orderAssignment(id),
    queryFn: () => api.getOrderAssignment(id),
    enabled,
  });
}

export function useSaveOrderAssignment(id: string) {
  const queryClient = useQueryClient();
  const refreshOrder = () =>
    queryClient.invalidateQueries({
      queryKey: queryKeys.serviceOrders,
      predicate: (query) => query.queryKey[1] !== 'assignment' || query.queryKey[2] === id,
    });
  return useMutation({
    mutationFn: (data: OrderAssignmentRequest) => api.saveOrderAssignment(id, data),
    onSuccess: (saved) => {
      queryClient.setQueryData(queryKeys.orderAssignment(id), saved);
      void queryClient.invalidateQueries({
        queryKey: queryKeys.serviceOrders,
        predicate: (query) => query.queryKey[1] !== 'assignment',
      });
    },
    onError: (error) => {
      if (error instanceof ApiError && (error.status === 404 || error.status === 409)) void refreshOrder();
    },
  });
}

export function useOrderVisits(id: string, companyOrderStatus?: string) {
  const queryClient = useQueryClient();
  return useQuery({
    queryKey: queryKeys.orderVisits(id),
    queryFn: async () => {
      try {
        return await api.getOrderVisits(id);
      } catch (error) {
        if (companyOrderStatus && error instanceof ApiError && [403, 404].includes(error.status)) {
          void queryClient.invalidateQueries({ queryKey: queryKeys.serviceOrder(id) });
        }
        throw error;
      }
    },
    refetchInterval: ({ state }) => {
      if (!companyOrderStatus) return false;
      if (state.error && !isTemporaryReadError(state.error)) return false;
      const activeVisit = state.data?.visits.some(({ status }) => status !== 'COMPLETED' && status !== 'CANCELLED');
      return COMPANY_VISIT_MONITORING_STATUSES.includes(companyOrderStatus) || activeVisit ? SCHEDULING_REFRESH_MS : false;
    },
  });
}

export function useVisitCandidates(id: string) {
  return useQuery({ queryKey: queryKeys.visitCandidates(id), queryFn: () => api.getVisitCandidates(id) });
}

function useOrderMutation<T>(mutationFn: (variables: T) => Promise<unknown>) {
  const queryClient = useQueryClient();
  const refresh = () => queryClient.invalidateQueries({ queryKey: queryKeys.serviceOrders });
  return useMutation({
    mutationFn,
    onSuccess: refresh,
    onError: (error) => {
      if (error instanceof ApiError && (error.status === 404 || error.status === 409)) void refresh();
    },
  });
}

export function useSaveVisitStaffing(orderId: string) {
  return useOrderMutation(({ visitId, data }: { visitId: string; data: VisitStaffingRequest }) =>
    api.updateVisitStaffing(orderId, visitId, data));
}

export function useCancelVisit(orderId: string) {
  return useOrderMutation((visitId: string) => api.cancelVisit(orderId, visitId));
}

export function useRespondToProposal(orderId: string) {
  return useOrderMutation(({ visitId, proposalId, action, range }: {
    visitId: string;
    proposalId: string;
    action: 'accept' | 'reject' | 'counter';
    range?: VisitTimeRange;
  }) => action === 'counter'
    ? api.counterProposal(orderId, visitId, proposalId, range!)
    : api.respondToProposal(orderId, visitId, proposalId, action));
}

export function useServiceReport(id: string, enabled: boolean) {
  return useQuery({ queryKey: queryKeys.serviceReport(id), queryFn: () => api.getServiceReport(id), enabled });
}

export function useQrHistory(serviceObjectId: string, enabled: boolean) {
  return useQuery({ queryKey: queryKeys.qrHistory(serviceObjectId), queryFn: () => api.getQrHistory(serviceObjectId), enabled });
}

export function useEndServiceOrder(orderId: string) {
  return useOrderMutation((action: 'cancel' | 'close') => api.endServiceOrder(orderId, action));
}

export function useAllTechnicians() {
  return useQuery({ queryKey: queryKeys.allTechnicians, queryFn: api.allTechnicians });
}

export function useTechnicianServiceOrderList(userId: string) {
  return useInfiniteQuery({
    queryKey: queryKeys.technicianOrderList(userId),
    queryFn: ({ pageParam }) => api.listTechnicianServiceOrders(pageParam),
    initialPageParam: 0,
    getNextPageParam: nextPage,
  });
}

const SCHEDULING_REFRESH_MS = 15_000;
const COMPANY_VISIT_MONITORING_STATUSES = [
  'ASSIGNED', 'AWAITING_SCHEDULING', 'VISIT_CONFIRMED', 'IN_PROGRESS', 'REVISIT_REQUIRED',
];

export function isTemporaryReadError(error: unknown) {
  return error instanceof TypeError || (error instanceof ApiError && error.status >= 500);
}

export function useServiceOrder(id: string | undefined, technicianUserId?: string, monitorCompanyVisit = false) {
  return useQuery<ServiceOrderResponse | TechnicianServiceOrderResponse>({
    queryKey: technicianUserId ? queryKeys.technicianOrder(technicianUserId, id ?? '') : queryKeys.serviceOrder(id ?? ''),
    queryFn: () => technicianUserId ? api.getTechnicianServiceOrder(id!) : api.getServiceOrder(id!),
    enabled: Boolean(id),
    refetchInterval: ({ state }) => {
      if (!state.data) return false;
      const { currentStatus } = state.data;
      const shouldRefresh = technicianUserId
        ? (state.error ? isTemporaryReadError(state.error) : currentStatus === 'AWAITING_SCHEDULING')
        : monitorCompanyVisit && COMPANY_VISIT_MONITORING_STATUSES.includes(currentStatus)
          && (!state.error || isTemporaryReadError(state.error));
      return shouldRefresh ? SCHEDULING_REFRESH_MS : false;
    },
  });
}

function useVisitRead(userId: string, orderId: string) {
  const queryClient = useQueryClient();
  return async <T>(read: () => Promise<T>) => {
    try {
      return await read();
    } catch (error) {
      if (error instanceof ApiError && (error.status === 403 || error.status === 404)) {
        // Przydział mógł się zmienić od otwarcia szczegółów zlecenia.
        void queryClient.invalidateQueries({ queryKey: queryKeys.technicianOrder(userId, orderId) });
        void queryClient.invalidateQueries({ queryKey: queryKeys.technicianOrderList(userId) });
      }
      throw error;
    }
  };
}

export function useTechnicianVisitCandidates(userId: string, orderId: string) {
  const read = useVisitRead(userId, orderId);
  return useQuery({
    queryKey: queryKeys.technicianVisitCandidates(userId, orderId),
    queryFn: () => read(() => api.getVisitCandidates(orderId, fetch)),
    gcTime: 0,
  });
}

export function useServiceVisits(userId: string, orderId: string) {
  const read = useVisitRead(userId, orderId);
  return useQuery({
    queryKey: queryKeys.serviceVisits(userId, orderId),
    queryFn: () => read(() => api.getTechnicianServiceVisits(orderId)),
    gcTime: 0,
    refetchInterval: ({ state }) => state.data?.visits.some((visit) => visit.status === 'DRAFT')
      && (!state.error || isTemporaryReadError(state.error)) ? SCHEDULING_REFRESH_MS : false,
  });
}

export function useReplaceOrderQr(userId: string, orderId: string) {
  const queryClient = useQueryClient();
  const orderKey = queryKeys.technicianOrder(userId, orderId);
  const refreshOrder = () => queryClient.invalidateQueries({ queryKey: orderKey });

  return useMutation({
    mutationFn: api.replaceQrCode,
    onSuccess: async (result, previousPublicId) => {
      await queryClient.cancelQueries({ queryKey: orderKey });
      queryClient.setQueryData<TechnicianServiceOrderResponse>(orderKey, (order) => {
        if (order?.qrLabel?.path !== `/o/${previousPublicId}`) return order;
        return {
          ...order,
          qrCode: result.qrCode,
          qrLabel: { ...order.qrLabel, path: `/o/${result.publicId}` },
          qrReplacementRequest: null,
          qrReplacementRequested: false,
          replacementQrUnconfirmed: !result.qrCode.confirmed,
        };
      });
      await Promise.all([
        refreshOrder(),
        queryClient.invalidateQueries({ queryKey: queryKeys.technicianOrderList(userId) }),
        queryClient.invalidateQueries({ queryKey: queryKeys.serviceOrders }),
        queryClient.invalidateQueries({ queryKey: queryKeys.serviceObjects }),
      ]);
    },
    onError: refreshOrder,
  });
}

function useTechnicianVisitMutation<T>(userId: string, orderId: string, mutationFn: (input: T) => Promise<ServiceVisitResponse>) {
  const queryClient = useQueryClient();
  const queryKey = queryKeys.serviceVisits(userId, orderId);
  const mutationKey = ['technician-visit', userId, orderId] as const;
  const refresh = () => Promise.all([
    queryClient.invalidateQueries({ queryKey }),
    queryClient.invalidateQueries({ queryKey: queryKeys.technicianOrder(userId, orderId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.technicianOrderList(userId) }),
  ]);

  const mutation = useMutation({
    mutationKey,
    mutationFn,
    onSuccess: async (visit) => {
      await queryClient.cancelQueries({ queryKey });
      queryClient.setQueryData<ServiceVisitsResponse>(queryKey, (data) => {
        if (!data) return data;
        const visits = data.visits.some((v) => v.id === visit.id)
          ? data.visits.map((v) => v.id === visit.id ? visit : v)
          : [visit, ...data.visits];
        return { ...data, visits };
      });
      await refresh();
    },
    onError: (error) => {
      if (error instanceof ApiError && error.status === 401) return;
      if (error instanceof ApiError && error.status === 400) {
        return queryClient.invalidateQueries({ queryKey: queryKeys.technicianVisitCandidates(userId, orderId) });
      }
      return refresh();
    },
  });

  // Drugie kliknięcie może wystąpić, zanim React wyłączy przycisk.
  const mutate: typeof mutation.mutate = (input, options) => {
    if (!queryClient.isMutating({ mutationKey })) mutation.mutate(input, options);
  };
  return { ...mutation, mutate };
}

export function useCreateServiceVisit(userId: string, orderId: string) {
  return useTechnicianVisitMutation(userId, orderId, (data: VisitStaffingRequest) => api.createVisit(orderId, data));
}

export function useUpdateServiceVisit(userId: string, orderId: string) {
  return useTechnicianVisitMutation(userId, orderId, (action: VisitAction) => api.updateServiceVisit(orderId, action));
}

export function useTechnicianServiceReport(userId: string, orderId: string) {
  return useQuery({
    queryKey: queryKeys.technicianServiceReport(userId, orderId),
    queryFn: async () => {
      try {
        return await api.getTechnicianServiceReport(orderId);
      } catch (error) {
        if (isNotFound(error)) return null;
        throw error;
      }
    },
  });
}

type ReportUpdate =
  | { action: 'save'; draft: ReportDraftRequest }
  | { action: 'finalize'; draft?: ReportDraftRequest };

export function useUpdateServiceReport(userId: string, orderId: string) {
  const queryClient = useQueryClient();
  const key = queryKeys.technicianServiceReport(userId, orderId);

  return useMutation({
    onMutate: () => queryClient.cancelQueries({ queryKey: key }),
    mutationFn: async (update: ReportUpdate) => {
      if (update.action === 'save') return api.saveReportDraft(orderId, update.draft);
      if (update.draft) {
        const savedDraft = await api.saveReportDraft(orderId, update.draft);
        queryClient.setQueryData(key, savedDraft);
      }
      return api.finalizeReport(orderId);
    },
    onSuccess: async (report) => {
      await queryClient.cancelQueries({ queryKey: key });
      queryClient.setQueryData(key, report);
    },
    onError: (error) => {
      if (error instanceof ApiError && (error.status === 403 || error.status === 404 || error.status === 409)) {
        return Promise.all([
          queryClient.invalidateQueries({ queryKey: key }),
          queryClient.invalidateQueries({ queryKey: queryKeys.technicianOrder(userId, orderId) }),
        ]);
      }
    },
  });
}

export function useCreateServiceOrder() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (data: ServiceOrderRequest) => api.createServiceOrder(data),
    onSuccess: (created) => {
      queryClient.setQueryData(queryKeys.serviceOrder(created.id), created);
      void queryClient.invalidateQueries({
        queryKey: queryKeys.serviceOrders,
        predicate: (query) => query.queryKey[1] !== 'detail',
      });
    },
    onError: (error) => {
      if (isNotFound(error)) void queryClient.invalidateQueries({ queryKey: queryKeys.serviceObjects });
    },
  });
}

export function useCompanySummary() {
  return useQuery({ queryKey: queryKeys.companySummary, queryFn: api.companySummary });
}

export function useBranchList() {
  return useInfiniteQuery({
    queryKey: queryKeys.branchList,
    queryFn: ({ pageParam }) => api.listBranches(pageParam),
    initialPageParam: 0,
    getNextPageParam: nextPage,
  });
}

export function useAllBranches() {
  return useQuery({ queryKey: queryKeys.allBranches, queryFn: api.allBranches });
}

export function useBranch(id: string | undefined) {
  return useQuery({
    queryKey: queryKeys.branch(id ?? ''),
    queryFn: () => api.getBranch(id!),
    enabled: Boolean(id),
  });
}

export function useTechnicianList(branchId: string | undefined) {
  return useInfiniteQuery({
    queryKey: queryKeys.technicianList(branchId),
    queryFn: ({ pageParam }) => api.listTechnicians(pageParam, branchId),
    initialPageParam: 0,
    getNextPageParam: nextPage,
  });
}

export function useTechnician(id: string | undefined) {
  return useQuery({
    queryKey: queryKeys.technician(id ?? ''),
    queryFn: () => api.getTechnician(id!),
    enabled: Boolean(id),
  });
}

function useInvalidateCompanyData() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.companySummary }),
      queryClient.invalidateQueries({ queryKey: queryKeys.branches }),
      queryClient.invalidateQueries({ queryKey: queryKeys.technicians }),
    ]);
}

export function useSaveBranch() {
  const invalidate = useInvalidateCompanyData();
  return useMutation({
    mutationFn: ({ id, data }: { id?: string; data: ServiceBranchRequest }) =>
      id ? api.updateBranch(id, data) : api.createBranch(data),
    onSuccess: invalidate,
    onError: (error) => {
      if (isNotFound(error)) void invalidate();
    },
  });
}

export function useDeactivateBranch() {
  const invalidate = useInvalidateCompanyData();
  return useMutation({
    mutationFn: (id: string) => api.deactivateBranch(id),
    onSettled: invalidate,
  });
}

export function useCreateTechnician() {
  const invalidate = useInvalidateCompanyData();
  return useMutation({
    mutationFn: (data: TechnicianCreateRequest) => api.createTechnician(data),
    onSuccess: invalidate,
    onError: (error) => {
      if (isNotFound(error)) void invalidate();
    },
  });
}

export function useUpdateTechnician() {
  const invalidate = useInvalidateCompanyData();
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: TechnicianUpdateRequest }) => api.updateTechnician(id, data),
    onSettled: invalidate,
  });
}

export function useSetTechnicianPassword() {
  const invalidate = useInvalidateCompanyData();
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: TechnicianPasswordRequest }) =>
      api.setTechnicianPassword(id, data),
    onSettled: invalidate,
  });
}
