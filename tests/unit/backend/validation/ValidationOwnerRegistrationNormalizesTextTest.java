package serwio.unit.validation;

import org.junit.jupiter.api.Test;
import serwio.account.dto.OwnerRegistrationRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ValidationOwnerRegistrationNormalizesTextTest {
    @Test
    void trimsNamesAndNormalizesEmail() {
        var request = new OwnerRegistrationRequest(
                "  Jan  ",
                "\tKowalski ",
                "  JAN.KOWALSKI@Example.COM  ",
                "ValidPassword1!",
                "ValidPassword1!"
        );

        assertThat(request.firstName()).isEqualTo("Jan");
        assertThat(request.lastName()).isEqualTo("Kowalski");
        assertThat(request.email()).isEqualTo("jan.kowalski@example.com");
    }
}
