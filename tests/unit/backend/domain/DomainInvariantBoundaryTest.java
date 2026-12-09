package serwio.unit.domain;

import java.time.OffsetDateTime;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import serwio.asset.model.ServiceObject;
import serwio.location.model.LocationAvailability;
import serwio.report.model.ServiceReport;
import serwio.visit.model.VisitProposal;

import static org.assertj.core.api.Assertions.assertThat;

class DomainInvariantBoundaryTest {
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-25T12:00:00Z");

    @Test
    void finalReportAllowsDraftButRequiresTextWhenFinalized() {
        var report = new ServiceReport();
        assertThat(report.isFinalizationContentValid()).isTrue();

        report.setFinalizedAt(NOW);
        report.setActionsDone(" ");
        report.setDiagnosis("Uszkodzona uszczelka");
        report.setResolution("Wymieniono uszczelkę");
        assertThat(report.isFinalizationContentValid()).isFalse();

        report.setActionsDone("Wymieniono filtr");
        assertThat(report.isFinalizationContentValid()).isTrue();
    }

    @Test
    void proposalResponseNeedsBothUserAndTimestampTogether() {
        var proposal = new VisitProposal();

        assertThat(proposal.isResponseComplete()).isTrue();
        proposal.setRespondedAt(NOW);
        assertThat(proposal.isResponseComplete()).isFalse();
        proposal.setRespondedByUser(new serwio.account.model.UserAccount());
        assertThat(proposal.isResponseComplete()).isTrue();
    }

    @Test
    void qrIsCompleteOnlyWithPublicIdentifierAfterGeneration() {
        var object = new ServiceObject();

        assertThat(object.isQrIdentifierPresent()).isTrue();
        object.setQrGeneratedAt(NOW);
        assertThat(object.isQrIdentifierPresent()).isFalse();
        object.setPublicId(UUID.randomUUID());
        assertThat(object.isQrIdentifierPresent()).isTrue();
    }

    @Test
    void availabilitySupportsStrictOrMidnightIntervals() {
        var availability = new LocationAvailability();
        availability.setAvailableFrom(LocalTime.of(22, 0));
        availability.setAvailableTo(LocalTime.of(22, 0));

        assertThat(availability.isIntervalValid()).isFalse();
        availability.setEndsAtMidnight(true);
        assertThat(availability.isIntervalValid()).isFalse();
        availability.setAvailableTo(LocalTime.MIDNIGHT);
        assertThat(availability.isIntervalValid()).isTrue();
    }
}
