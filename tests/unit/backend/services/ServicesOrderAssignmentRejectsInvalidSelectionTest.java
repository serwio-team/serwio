package serwio.unit.services;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import serwio.account.repository.UserAccountRepository;
import serwio.company.repository.ServiceBranchRepository;
import serwio.exception.FieldValidationException;
import serwio.order.dto.OrderAssignmentRequest;
import serwio.order.repository.OrderBranchAssignmentRepository;
import serwio.order.repository.OrderStatusHistoryRepository;
import serwio.order.repository.OrderTechnicianAssignmentRepository;
import serwio.order.repository.ServiceOrderRepository;
import serwio.order.service.OrderAssignmentService;
import serwio.security.CurrentUser;
import serwio.technician.repository.TechnicianRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class ServicesOrderAssignmentRejectsInvalidSelectionTest {
    @Mock
    ServiceOrderRepository orders;
    @Mock
    OrderBranchAssignmentRepository branchAssignments;
    @Mock
    OrderTechnicianAssignmentRepository technicianAssignments;
    @Mock
    OrderStatusHistoryRepository history;
    @Mock
    ServiceBranchRepository branches;
    @Mock
    TechnicianRepository technicians;
    @Mock
    UserAccountRepository accounts;
    @Mock
    CurrentUser currentUser;

    private OrderAssignmentService service;

    @BeforeEach
    void setUp() {
        service = new OrderAssignmentService(
                orders,
                branchAssignments,
                technicianAssignments,
                history,
                branches,
                technicians,
                accounts,
                currentUser
        );
    }

    @Test
    void rejectsEmptySelection() {
        var request = new OrderAssignmentRequest(0L, List.of(), List.of(), null);

        assertThatThrownBy(() -> service.replace(UUID.randomUUID(), request))
                .isInstanceOf(FieldValidationException.class)
                .satisfies(error -> assertThat(((FieldValidationException) error).getErrors().get("branchIds"))
                        .contains("Wybierz co najmniej jeden oddział lub serwisanta."));
    }

    @Test
    void rejectsDuplicateIdentifiers() {
        var id = UUID.randomUUID();
        var request = new OrderAssignmentRequest(0L, List.of(id, id), List.of(), null);

        assertThatThrownBy(() -> service.replace(UUID.randomUUID(), request))
                .isInstanceOf(FieldValidationException.class)
                .satisfies(error -> assertThat(((FieldValidationException) error).getErrors().get("branchIds"))
                        .contains("Identyfikatory nie mogą się powtarzać."));
    }
}
