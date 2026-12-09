package serwio.asset.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import serwio.asset.dto.QrHistoryResponse;
import serwio.asset.dto.QrReplacementRequestResponse;
import serwio.asset.model.ServiceObject;
import serwio.asset.model.ServiceObjectQrCode;
import serwio.asset.repository.QrReplacementRequestRepository;
import serwio.asset.repository.ServiceObjectQrCodeRepository;
import serwio.exception.ResourceNotFoundException;
import serwio.order.repository.ServiceOrderRepository;
import serwio.security.CurrentUser;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QrReplacementReadService {
    private final QrReplacementRequestRepository requests;
    private final ServiceObjectQrCodeRepository codes;
    private final ServiceOrderRepository orders;
    private final CurrentUser currentUser;

    public record State(QrReplacementRequestResponse openRequest, boolean replacementUnconfirmed) {
        public static final State NONE = new State(null, false);

        public boolean requested() {
            return openRequest != null;
        }
    }

    public State state(ServiceObject object) {
        return states(List.of(object)).get(object.getId());
    }

    public Map<UUID, State> states(Collection<ServiceObject> serviceObjects) {
        if (serviceObjects.isEmpty()) {
            return Map.of();
        }
        var objectIds = serviceObjects.stream().map(ServiceObject::getId).collect(Collectors.toSet());
        var openRequests = requests.findAllByServiceObjectIdInAndClosedAtIsNull(objectIds).stream()
                .collect(Collectors.toMap(request -> request.getServiceObject().getId(), QrReplacementRequestResponse::from));
        var publicIds = serviceObjects.stream().map(ServiceObject::getPublicId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<UUID> unconfirmed = publicIds.isEmpty() ? Set.of()
                : codes.findUnconfirmedReplacementPublicIds(publicIds, ServiceObjectQrCode.Status.ACTIVE);

        var result = new HashMap<UUID, State>();
        for (var object : serviceObjects) {
            var publicId = object.getPublicId();
            result.put(object.getId(), new State(openRequests.get(object.getId()),
                    publicId != null && unconfirmed.contains(publicId)));
        }
        return result;
    }

    public QrHistoryResponse history(UUID objectId) {
        if (!orders.existsByServiceObjectIdAndServiceCompanyUserId(objectId, currentUser.id())) {
            throw new ResourceNotFoundException("Nie znaleziono historii kodów QR dla tego obiektu serwisowego.");
        }
        var entries = codes.findAllByServiceObjectIdOrderByGeneratedAtDescIdAsc(objectId).stream()
                .map(QrHistoryResponse.Code::from).toList();
        var requestHistory = requests.findAllByServiceObjectIdOrderByRequestedAtDescIdAsc(objectId).stream()
                .map(QrReplacementRequestResponse::from).toList();
        return new QrHistoryResponse(entries, requestHistory);
    }
}
