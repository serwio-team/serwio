package serwio.unit.validation;

import java.time.OffsetDateTime;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import serwio.asset.model.CompanyObjectService;
import serwio.order.model.OrderBranchAssignment;
import serwio.order.model.ServiceOrder;
import serwio.technician.model.TechnicianBranchHistory;
import serwio.visit.model.ServiceVisit;

import static org.assertj.core.api.Assertions.assertThat;

class ValidationPeriodAdditionalModelsTest {
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-11-25T10:00:00Z");
    private static final OffsetDateTime END = OffsetDateTime.parse("2026-11-25T11:00:00Z");

    @Test
    void serviceOrderRequiresEndNotBeforeCreation() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var order = new ServiceOrder();
            order.setCreatedAt(START);
            assertThat(validator.validate(order)).noneMatch(error -> error.getPropertyPath().toString().equals("closedAt"));

            order.setClosedAt(START);
            assertThat(validator.validate(order)).noneMatch(error -> error.getPropertyPath().toString().equals("closedAt"));

            order.setClosedAt(START.minusMinutes(1));
            assertThat(validator.validate(order)).anyMatch(error -> error.getPropertyPath().toString().equals("closedAt"));
        }
    }

    @Test
    void visitAllowsOpenAndEqualExecutionPeriods() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var visit = new ServiceVisit();
            visit.setCreatedAt(START);

            assertThat(validator.validate(visit)).noneMatch(error -> error.getPropertyPath().toString().endsWith("At"));
            visit.setStartsAt(START);
            visit.setEndsAt(END);
            visit.setStartedAt(END);
            visit.setCompletedAt(END);
            assertThat(validator.validate(visit)).noneMatch(error -> error.getPropertyPath().toString().endsWith("At"));
            visit.setEndsAt(START.minusMinutes(1));
            assertThat(validator.validate(visit)).anyMatch(error -> error.getPropertyPath().toString().equals("endsAt"));
        }
    }

    @Test
    void assignmentAndAuthorizationPeriodsAllowOpenEndButNotReversedValues() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();

            var branchAssignment = new OrderBranchAssignment();
            branchAssignment.setAssignedAt(START);
            branchAssignment.setUnassignedAt(START);
            assertThat(validator.validate(branchAssignment)).noneMatch(error -> error.getPropertyPath().toString().equals("unassignedAt"));
            branchAssignment.setUnassignedAt(START.minusMinutes(1));
            assertThat(validator.validate(branchAssignment)).anyMatch(error -> error.getPropertyPath().toString().equals("unassignedAt"));

            var branchHistory = new TechnicianBranchHistory();
            branchHistory.setValidFrom(START);
            branchHistory.setValidTo(START.minusMinutes(1));
            assertThat(validator.validate(branchHistory)).anyMatch(error -> error.getPropertyPath().toString().equals("validTo"));

            var companyAccess = new CompanyObjectService();
            companyAccess.setValidFrom(START);
            assertThat(validator.validate(companyAccess)).noneMatch(error -> error.getPropertyPath().toString().equals("validTo"));
            companyAccess.setValidTo(START.minusMinutes(1));
            assertThat(validator.validate(companyAccess)).anyMatch(error -> error.getPropertyPath().toString().equals("validTo"));
        }
    }
}
