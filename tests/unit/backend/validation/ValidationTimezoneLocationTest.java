package serwio.unit.validation;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import serwio.location.dto.LocationRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ValidationTimezoneLocationTest {
    @Test
    void acceptsIanaTimezoneAndRejectsUnknownTimezone() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();

            assertThat(validator.validate(location("Europe/Warsaw")))
                    .noneMatch(error -> error.getPropertyPath().toString().equals("timezone"));
            assertThat(validator.validate(location("Mars/Olympus")))
                    .anyMatch(error -> error.getPropertyPath().toString().equals("timezone"));
            assertThat(validator.validate(location(null)))
                    .anyMatch(error -> error.getPropertyPath().toString().equals("timezone"));
        }
    }

    private static LocationRequest location(String timezone) {
        return new LocationRequest("Lokalizacja", "Adres", "Miasto", "00-001", "PL", timezone);
    }
}
