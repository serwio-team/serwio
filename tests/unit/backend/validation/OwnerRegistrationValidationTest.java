package serwio.unit.validation;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import serwio.account.dto.OwnerRegistrationRequest;

import static org.assertj.core.api.Assertions.assertThat;

class OwnerRegistrationValidationTest {
    @Test
    void rejectsPasswordMismatchAndTooLongUtf8Password() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();

            var mismatch = request("ValidPassword1!", "DifferentPassword1!");
            var mismatchErrors = validator.validate(mismatch);
            assertThat(mismatchErrors)
                    .anySatisfy(error -> assertThat(error.getPropertyPath().toString()).isEqualTo("confirmPassword"));

            var password = "ą".repeat(73);
            var tooLong = request(password, password);
            var lengthErrors = validator.validate(tooLong);
            assertThat(lengthErrors)
                    .anySatisfy(error -> assertThat(error.getPropertyPath().toString()).isEqualTo("password"));
        }
    }

    @Test
    void acceptsMatchingPasswordsWithinUtf8ByteLimit() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var password = "a".repeat(72);

            assertThat(validator.validate(request(password, password))).isEmpty();
        }
    }

    private static OwnerRegistrationRequest request(String password, String confirmPassword) {
        return new OwnerRegistrationRequest(
                "Jan",
                "Kowalski",
                " Jan.Kowalski@example.com ",
                password,
                confirmPassword
        );
    }
}
