package serwio.order;

import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import serwio.asset.model.ServiceObject;
import serwio.asset.model.ServiceObjectQrCode;
import serwio.asset.repository.ServiceObjectQrCodeRepository;
import serwio.testsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {"app.demo.seed.enabled=true", "app.demo.seed.password=test-password-123"})
class ServiceOrderQrGenerationTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeRepository qrCodes;
    @Autowired @Qualifier("seedDemoLocation") private CommandLineRunner seed;

    @Override
    @BeforeEach
    protected void setUp() {
        owner = accounts.findByEmail("owner@example.com").orElseThrow();
        serviceObject = objectAtNewLocation(owners.findByUserId(owner.getId()).orElseThrow(), "Lokalizacja QR");
    }

    @Test
    void createsOneCodeForTheFirstAndLaterOrdersWithGenerationAudit() throws Exception {
        var session = ownerWithAvailability();
        createOrder(session).andExpect(status().isCreated());

        var object = objects.findById(serviceObject.getId()).orElseThrow();
        assertThat(object.getPublicId()).isNotNull();
        var code = qrCodes.findByPublicId(object.getPublicId()).orElseThrow();
        assertThat(code.getStatus()).isEqualTo(ServiceObjectQrCode.Status.ACTIVE);
        assertThat(code.getServiceObject().getId()).isEqualTo(object.getId());
        assertThat(code.getGeneratedByUser().getId()).isEqualTo(owner.getId());
        assertThat(code.getGeneratedAt()).isEqualTo(object.getQrGeneratedAt());
        assertThat(code.getConfirmedAt()).isNull();

        createOrder(session).andExpect(status().isCreated());
        assertThat(objects.findById(object.getId()).orElseThrow().getPublicId()).isEqualTo(code.getPublicId());
        assertThat(codeCount(object.getId())).isEqualTo(1);
    }

    @Test
    void concurrentOrdersReuseOneCode() throws Exception {
        var firstSession = ownerWithAvailability();
        var secondSession = login(owner);
        var results = concurrently(
                () -> createOrder(firstSession).andExpect(status().isCreated()).andReturn(),
                () -> createOrder(secondSession).andExpect(status().isCreated()).andReturn());

        assertThat(results.getFirst().getResponse().getHeader("Location"))
                .isNotEqualTo(results.getLast().getResponse().getHeader("Location"));
        assertThat(codeCount(serviceObject.getId())).isEqualTo(1);
    }

    @Test
    void rollsBackTheCodeAndTheObjectPointerWithTheOrder() throws Exception {
        var session = ownerWithAvailability();
        new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
            try {
                createOrder(session).andExpect(status().isCreated());
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
            qrCodes.flush();
            assertThat(codeCount(serviceObject.getId())).isEqualTo(1);
            transaction.setRollbackOnly();
        });

        assertThat(codeCount(serviceObject.getId())).isZero();
        var object = objects.findById(serviceObject.getId()).orElseThrow();
        assertThat(object.getPublicId()).isNull();
        assertThat(object.getQrGeneratedAt()).isNull();
        assertThat(jdbc.queryForObject("select count(*) from service_order where service_object_id = ?",
                Integer.class, object.getId())).isZero();
    }

    @Test
    void keepsTheExistingPublicIdentifierWhenBackfillingItsHistory() throws Exception {
        var publicId = UUID.randomUUID();
        var generatedAt = now().minusDays(1).truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("update service_object set public_id = ?, qr_generated_at = ? where id = ?",
                publicId, generatedAt, serviceObject.getId());

        createOrder(ownerWithAvailability()).andExpect(status().isCreated());

        var code = qrCodes.findByPublicId(publicId).orElseThrow();
        assertThat(code.getGeneratedAt()).isEqualTo(generatedAt);
        assertThat(code.getGeneratedByUser()).isNull();
        assertThat(codeCount(serviceObject.getId())).isEqualTo(1);
    }

    @Test
    void seedKeepsAnActiveUnconfirmedCodeAcrossRuns() throws Exception {
        var demo = demoObject();
        var code = qrCodes.findByPublicId(demo.getPublicId()).orElseThrow();
        assertThat(code.getStatus()).isEqualTo(ServiceObjectQrCode.Status.ACTIVE);
        assertThat(code.getConfirmedAt()).isNull();

        seed.run();

        assertThat(demoObject().getPublicId()).isEqualTo(code.getPublicId());
        assertThat(codeCount(demo.getId())).isEqualTo(1);
    }

    private MockHttpSession ownerWithAvailability() throws Exception {
        var session = login(owner);
        setTuesdayHours(session, serviceObject.getLocation().getId(), "08:00", "16:00");
        return session;
    }

    private ResultActions createOrder(MockHttpSession session) throws Exception {
        return mvc.perform(post(ORDERS_PATH).session(session).with(csrf()).contentType("application/json")
                .content(mapper.writeValueAsString(Map.of("serviceObjectId", serviceObject.getId(),
                        "orderType", "REPAIR", "description", "Urządzenie nie chłodzi."))));
    }

    private int codeCount(UUID objectId) {
        return jdbc.queryForObject("select count(*) from service_object_qr_code where service_object_id = ?",
                Integer.class, objectId);
    }

    private ServiceObject demoObject() {
        var objectId = jdbc.queryForObject("select id from service_object where serial_number = 'DEMO-QR-001'",
                UUID.class);
        return objects.findById(objectId).orElseThrow();
    }
}
