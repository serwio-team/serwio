package serwio.location.service;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import serwio.exception.FieldValidationException;
import serwio.location.dto.AvailabilityRequest;
import serwio.location.model.Location;
import serwio.location.model.LocationAvailability;
import serwio.location.repository.LocationAvailabilityRepository;
import serwio.location.repository.LocationRepository;
import serwio.security.CurrentUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServicesLocationAvailabilityNormalizationTest {
    @Mock
    LocationRepository locations;
    @Mock
    LocationAvailabilityRepository availability;
    @Mock
    CurrentUser currentUser;

    @Test
    void normalizesFullAndOvernightIntervalsInApiResponse() {
        var locationId = UUID.randomUUID();
        var userId = UUID.randomUUID();
        var location = location(locationId);
        when(currentUser.id()).thenReturn(userId);
        when(locations.findForUpdateByIdAndAssetOwnerUserId(locationId, userId)).thenReturn(Optional.of(location));
        var service = new LocationAvailabilityService(locations, availability, currentUser);

        var request = new AvailabilityRequest(List.of(
                new AvailabilityRequest.Day(7, List.of(new AvailabilityRequest.Interval("22:00", "24:00"))),
                new AvailabilityRequest.Day(1, List.of(new AvailabilityRequest.Interval("00:00", "23:00"))),
                new AvailabilityRequest.Day(5, List.of(new AvailabilityRequest.Interval("00:00", "24:00")))
        ));

        var response = service.replace(locationId, request);
        var saved = captor();
        assertThat(saved).extracting(LocationAvailability::getDayOfWeek)
                .containsExactlyInAnyOrder((short) 7, (short) 1, (short) 5);
        assertThat(saved).anySatisfy(row -> {
            if (row.getDayOfWeek() == 1) {
                assertThat(row.getAvailableFrom()).isEqualTo(LocalTime.MIDNIGHT);
                assertThat(row.getAvailableTo()).isEqualTo(LocalTime.of(23, 0));
            }
        });
        assertThat(response.days()).extracting(AvailabilityRequest.Day::dayOfWeek)
                .containsExactly(1, 5, 7);
        assertThat(response.days()).anySatisfy(day -> {
            if (day.dayOfWeek() == 7) assertThat(day.intervals()).containsExactly(new AvailabilityRequest.Interval("22:00", "24:00"));
            if (day.dayOfWeek() == 5) assertThat(day.intervals()).containsExactly(new AvailabilityRequest.Interval("00:00", "24:00"));
        });
    }

    @Test
    void rejectsDuplicateAndOverlappingIntervals() {
        var locationId = UUID.randomUUID();
        var userId = UUID.randomUUID();
        var location = location(locationId);
        when(currentUser.id()).thenReturn(userId);
        when(locations.findForUpdateByIdAndAssetOwnerUserId(locationId, userId)).thenReturn(Optional.of(location));
        var service = new LocationAvailabilityService(locations, availability, currentUser);

        var duplicate = new AvailabilityRequest(List.of(
                new AvailabilityRequest.Day(1, List.of(new AvailabilityRequest.Interval("08:00", "12:00"))),
                new AvailabilityRequest.Day(1, List.of(new AvailabilityRequest.Interval("13:00", "18:00")))
        ));
        assertThatThrownBy(() -> service.replace(locationId, duplicate))
                .isInstanceOfSatisfying(FieldValidationException.class, error -> assertThat(error.getErrors())
                        .containsEntry("days[1].dayOfWeek", List.of("Dzień tygodnia nie może się powtarzać.")));

        var overlap = new AvailabilityRequest(List.of(
                new AvailabilityRequest.Day(2, List.of(
                        new AvailabilityRequest.Interval("08:00", "12:00"),
                        new AvailabilityRequest.Interval("11:00", "18:00")
                ))
        ));
        assertThatThrownBy(() -> service.replace(locationId, overlap))
                .isInstanceOfSatisfying(FieldValidationException.class, error -> assertThat(error.getErrors())
                        .containsEntry("days[0].intervals[0].from", List.of("Przedziały dostępności nie mogą się nakładać."))
                        .containsEntry("days[0].intervals[1].from", List.of("Przedziały dostępności nie mogą się nakładać.")));
    }

    private List<LocationAvailability> captor() {
        var captor = ArgumentCaptor.forClass(List.class);
        verify(availability).saveAll(captor.capture());
        return captor.getValue();
    }

    private static Location location(UUID id) {
        var location = new Location();
        location.setId(id);
        location.setTimezone("Europe/Warsaw");
        return location;
    }
}
