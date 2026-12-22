package serwio.rest.order;

import java.time.Instant;
import java.time.ZoneOffset;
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
import serwio.restsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {"app.demo.seed.enabled=true", "app.demo.seed.password=test-password-123"})
class ServiceOrderQrGenerationTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeRepository qrCodes;
    @Autowired @Qualifier("seedDemoLocation") private CommandLineRunner seed;

    @Override
    @BeforeEach
    protected void setUp() {
        when(visitClock.getZone()).thenReturn(ZoneOffset.UTC);
        when(visitClock.instant()).thenAnswer(invocation -> Instant.now());
        owner = accounts.findByEmail("owner@example.com").orElseThrow();
        serviceObject = objectAtNewLocation(owners.findByUserId(owner.getId()).orElseThrow(), "Lokalizacja QR");
    }

    @Test
    void createsOneCodeForTheFirstAndLaterOrdersWithGenerationAudit() throws Exception {
        var session = ownerWithAvailability();
        createOrder(session, "FIRST_SERVICE").andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderType").value("FIRST_SERVICE"));

        var object = objects.findById(serviceObject.getId()).orElseThrow();
        assertThat(object.getPublicId()).isNotNull();
        var code = qrCodes.findByPublicId(object.getPublicId()).orElseThrow();
        assertThat(code.getStatus()).isEqualTo(ServiceObjectQrCode.Status.ACTIVE);
        assertThat(code.getServiceObject().getId()).isEqualTo(object.getId());
        assertThat(code.getGeneratedByUser().getId()).isEqualTo(owner.getId());
        assertThat(code.getGeneratedAt()).isEqualTo(object.getQrGeneratedAt());
        assertThat(code.getConfirmedAt()).isNull();

        createOrder(session, "REPAIR").andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderType").value("REPAIR"));
        createOrder(session, "INSPECTION").andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderType").value("INSPECTION"));
        assertThat(objects.findById(object.getId()).orElseThrow().getPublicId()).isEqualTo(code.getPublicId());
        assertThat(codeCount(object.getId())).isEqualTo(1);
    }

    @Test
    void concurrentFirstOrdersCreateOnlyOneOrderAndCode() throws Exception {
        var firstSession = ownerWithAvailability();
        var secondSession = login(owner);
        var results = concurrently(
                () -> createOrder(firstSession, "FIRST_SERVICE").andReturn(),
                () -> createOrder(secondSession, "FIRST_SERVICE").andReturn());

        assertThat(results.stream().map(result -> result.getResponse().getStatus()).toList())
                .containsExactlyInAnyOrder(201, 409);
        var rejected = results.stream().filter(result -> result.getResponse().getStatus() == 409).findFirst().orElseThrow();
        assertThat(mapper.readTree(rejected.getResponse().getContentAsString()).path("code").asText())
                .isEqualTo("ORDER_TYPE_NOT_AVAILABLE");
        assertThat(jdbc.queryForObject("select count(*) from service_order where service_object_id = ?",
                Integer.class, serviceObject.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from order_status_history h join service_order o on h.service_order_id = o.id
                where o.service_object_id = ? and h.status = 'NEW'
                """, Integer.class, serviceObject.getId())).isEqualTo(1);
        assertThat(codeCount(serviceObject.getId())).isEqualTo(1);
        var publicId = objects.findById(serviceObject.getId()).orElseThrow().getPublicId();
        createOrder(firstSession, "REPAIR").andExpect(status().isCreated())
                .andExpect(jsonPath("$.firstOrder").value(false));
        assertThat(objects.findById(serviceObject.getId()).orElseThrow().getPublicId()).isEqualTo(publicId);
        assertThat(codeCount(serviceObject.getId())).isEqualTo(1);
    }

    @Test
    void rollsBackTheCodeAndTheObjectPointerWithTheOrder() throws Exception {
        var session = ownerWithAvailability();
        new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
            try {
                createOrder(session, "FIRST_SERVICE").andExpect(status().isCreated());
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
        createOrder(session, "FIRST_SERVICE").andExpect(status().isCreated())
                .andExpect(jsonPath("$.firstOrder").value(true));
    }

    @Test
    void keepsTheExistingPublicIdentifierWhenBackfillingItsHistory() throws Exception {
        var publicId = UUID.randomUUID();
        var generatedAt = now().minusDays(1).truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("update service_object set public_id = ?, qr_generated_at = ? where id = ?",
                publicId, generatedAt, serviceObject.getId());

        var session = ownerWithAvailability();
        mvc.perform(get("/api/service-objects/" + serviceObject.getId()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstOrderRequired").value(true))
                .andExpect(jsonPath("$.qrWillBeGenerated").value(false));
        createOrder(session, "FIRST_SERVICE").andExpect(status().isCreated());

        var code = qrCodes.findByPublicId(publicId).orElseThrow();
        assertThat(code.getGeneratedAt()).isEqualTo(generatedAt);
        assertThat(code.getGeneratedByUser()).isNull();
        assertThat(codeCount(serviceObject.getId())).isEqualTo(1);
    }

    @Test
    void firstOrderKeepsAnExistingConfirmedCodeAndItsAudit() throws Exception {
        var existing = storedCode(ServiceObjectQrCode.Status.ACTIVE);
        var technician = accounts.findByEmail("technician@example.com").orElseThrow();
        var confirmedAt = existing.getGeneratedAt().plusHours(1);
        existing.setConfirmedAt(confirmedAt);
        existing.setConfirmedByUser(technician);
        qrCodes.saveAndFlush(existing);
        setCurrentCode(existing);
        var session = ownerWithAvailability();

        mvc.perform(get("/api/service-objects/" + serviceObject.getId()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstOrderRequired").value(true))
                .andExpect(jsonPath("$.qrWillBeGenerated").value(false));
        createOrder(session, "FIRST_SERVICE").andExpect(status().isCreated())
                .andExpect(jsonPath("$.qrCode.confirmed").value(true))
                .andExpect(jsonPath("$.qrCode.confirmedByUserId").value(technician.getId().toString()));

        var object = objects.findById(serviceObject.getId()).orElseThrow();
        var unchanged = qrCodes.findByPublicId(existing.getPublicId()).orElseThrow();
        assertThat(object.getPublicId()).isEqualTo(existing.getPublicId());
        assertThat(object.getQrGeneratedAt()).isEqualTo(existing.getGeneratedAt());
        assertThat(unchanged.getConfirmedAt()).isEqualTo(confirmedAt);
        assertThat(unchanged.getGeneratedByUser().getId()).isEqualTo(owner.getId());
        assertThat(codeCount(object.getId())).isEqualTo(1);
    }

    @Test
    void generatesNewCodeWhenTheReferencedCodeWasRevoked() throws Exception {
        var revoked = storedCode(ServiceObjectQrCode.Status.REVOKED);
        setCurrentCode(revoked);
        var session = ownerWithAvailability();
        mvc.perform(get("/api/service-objects/" + serviceObject.getId()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrWillBeGenerated").value(true))
                .andExpect(jsonPath("$.qrCode.generated").value(false));

        createOrder(session, "FIRST_SERVICE").andExpect(status().isCreated())
                .andExpect(jsonPath("$.qrCode.generated").value(true))
                .andExpect(jsonPath("$.qrCode.confirmed").value(false));

        var object = objects.findById(serviceObject.getId()).orElseThrow();
        assertThat(object.getPublicId()).isNotEqualTo(revoked.getPublicId());
        var active = qrCodes.findByPublicId(object.getPublicId()).orElseThrow();
        assertThat(active.getStatus()).isEqualTo(ServiceObjectQrCode.Status.ACTIVE);
        assertThat(active.getGeneratedByUser().getId()).isEqualTo(owner.getId());
        assertThat(active.getGeneratedAt()).isEqualTo(object.getQrGeneratedAt());
        var old = qrCodes.findByPublicId(revoked.getPublicId()).orElseThrow();
        assertThat(old.getStatus()).isEqualTo(ServiceObjectQrCode.Status.REVOKED);
        assertThat(old.getRevokedAt()).isEqualTo(revoked.getRevokedAt());
        assertThat(codeCount(object.getId())).isEqualTo(2);
        mvc.perform(get("/api/qr-codes/" + revoked.getPublicId()).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED"));
    }

    @Test
    void restoresThePointerToAnExistingActiveCodeInsteadOfGeneratingAnother() throws Exception {
        var revoked = storedCode(ServiceObjectQrCode.Status.REVOKED);
        var active = storedCode(ServiceObjectQrCode.Status.ACTIVE);
        setCurrentCode(revoked);

        createOrder(ownerWithAvailability(), "FIRST_SERVICE").andExpect(status().isCreated());

        var object = objects.findById(serviceObject.getId()).orElseThrow();
        assertThat(object.getPublicId()).isEqualTo(active.getPublicId());
        assertThat(object.getQrGeneratedAt()).isEqualTo(active.getGeneratedAt());
        assertThat(codeCount(object.getId())).isEqualTo(2);
        assertThat(qrCodes.findAllByServiceObjectIdAndStatus(object.getId(), ServiceObjectQrCode.Status.ACTIVE))
                .hasSize(1);
    }

    @Test
    void rejectsAmbiguousActiveCodesWithoutCreatingAnOrder() throws Exception {
        var first = storedCode(ServiceObjectQrCode.Status.ACTIVE);
        storedCode(ServiceObjectQrCode.Status.ACTIVE);
        setCurrentCode(first);

        createOrder(ownerWithAvailability(), "FIRST_SERVICE").andExpect(status().isConflict());

        assertThat(orders.existsByServiceObjectId(serviceObject.getId())).isFalse();
        assertThat(codeCount(serviceObject.getId())).isEqualTo(2);
        assertThat(objects.findById(serviceObject.getId()).orElseThrow().getPublicId()).isEqualTo(first.getPublicId());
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

    @Test
    void seedKeepsOneExampleReplacementRequest() throws Exception {
        seed.run();
        assertThat(jdbc.queryForObject("""
                select count(*) from qr_replacement_request r join service_object o on o.id = r.service_object_id
                where o.serial_number = 'DEMO-QR-002' and o.public_id is not null and r.closed_at is null
                """, Integer.class)).isEqualTo(1);
    }

    @Test
    void showsTheGenerationNoticeAndTheCurrentConfirmationState() throws Exception {
        var session = ownerWithAvailability();
        var objectPath = "/api/service-objects/" + serviceObject.getId();
        mvc.perform(get(objectPath).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstOrderRequired").value(true))
                .andExpect(jsonPath("$.qrWillBeGenerated").value(true))
                .andExpect(jsonPath("$.qrCode.generated").value(false));

        var orderUrl = createOrder(session, "FIRST_SERVICE").andExpect(status().isCreated())
                .andExpect(jsonPath("$.firstOrder").value(true))
                .andExpect(jsonPath("$.qrCode.generated").value(true))
                .andExpect(jsonPath("$.qrCode.generatedAt").isString())
                .andExpect(jsonPath("$.qrCode.confirmed").value(false))
                .andReturn().getResponse().getHeader("Location");
        createOrder(session, "REPAIR").andExpect(status().isCreated()).andExpect(jsonPath("$.firstOrder").value(false));

        var technician = accounts.findByEmail("technician@example.com").orElseThrow();
        var confirmedAt = now().truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("update service_object_qr_code set confirmed_at = ?, confirmed_by_user_id = ? "
                + "where service_object_id = ?", confirmedAt, technician.getId(), serviceObject.getId());

        mvc.perform(get(objectPath).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstOrderRequired").value(false))
                .andExpect(jsonPath("$.qrWillBeGenerated").value(false))
                .andExpect(jsonPath("$.qrCode.confirmed").value(true))
                .andExpect(jsonPath("$.qrCode.confirmedByUserId").value(technician.getId().toString()))
                .andExpect(jsonPath("$.qrCode.confirmedAt").value(confirmedAt.format(
                        java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME)));
        mvc.perform(get(orderUrl).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstOrder").value(true))
                .andExpect(jsonPath("$.qrCode.confirmed").value(true))
                .andExpect(jsonPath("$.qrCode.confirmedByName").value("Serwisant testowy"));

        var foreignOwner = login(account("ASSET_OWNER", "ACTIVE"));
        mvc.perform(get(objectPath).session(foreignOwner)).andExpect(status().isNotFound());
        mvc.perform(get(orderUrl).session(foreignOwner)).andExpect(status().isNotFound());
    }

    @Test
    void countsOlderOrdersWithoutCodesInTheObjectHistory() throws Exception {
        var historical = newOrder(companies.findAll().getFirst(), "CANCELLED", serviceObject);
        jdbc.update("update service_order set created_at = ?, closed_at = ? where id = ?",
                now().minusDays(2), now().minusDays(1), historical.getId());
        var session = ownerWithAvailability();

        mvc.perform(get("/api/service-objects/" + serviceObject.getId()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstOrderRequired").value(false))
                .andExpect(jsonPath("$.qrWillBeGenerated").value(true));
        createOrder(session, "FIRST_SERVICE").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_TYPE_NOT_AVAILABLE"));
        createOrder(session, "INSPECTION").andExpect(status().isCreated())
                .andExpect(jsonPath("$.firstOrder").value(false))
                .andExpect(jsonPath("$.qrCode.generated").value(true));
        mvc.perform(get(orderPath(historical.getId())).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderType").value("REPAIR"))
                .andExpect(jsonPath("$.firstOrder").value(true));
    }

    @Test
    void requiresTheFirstServiceTypeOnlyBeforeTheFirstOrder() throws Exception {
        var session = ownerWithAvailability();
        for (var type : new String[]{"REPAIR", "INSPECTION"}) {
            createOrder(session, type).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ORDER_TYPE_NOT_AVAILABLE"));
        }
        assertThat(codeCount(serviceObject.getId())).isZero();
        assertThat(orders.existsByServiceObjectId(serviceObject.getId())).isFalse();

        var url = createOrder(session, "FIRST_SERVICE").andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        var id = url.substring(url.lastIndexOf('/') + 1);
        var company = login(accounts.findByEmail("company@example.com").orElseThrow());
        for (var reader : new MockHttpSession[]{session, company}) {
            mvc.perform(get(url).session(reader)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.orderType").value("FIRST_SERVICE"));
            mvc.perform(get(ORDERS_PATH).session(reader)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.id == '%s')].orderType".formatted(id), containsInAnyOrder("FIRST_SERVICE")));
        }
        mvc.perform(post(url + "/cancel").session(company).with(csrf())).andExpect(status().isOk());
        createOrder(session, "FIRST_SERVICE").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_TYPE_NOT_AVAILABLE"));
        mvc.perform(get("/api/service-objects/" + serviceObject.getId()).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.firstOrderRequired").value(false));
        assertThat(codeCount(serviceObject.getId())).isEqualTo(1);
    }

    private MockHttpSession ownerWithAvailability() throws Exception {
        var session = login(owner);
        setTuesdayHours(session, serviceObject.getLocation().getId(), "08:00", "16:00");
        return session;
    }

    private ResultActions createOrder(MockHttpSession session, String type) throws Exception {
        return mvc.perform(post(ORDERS_PATH).session(session).with(csrf()).contentType("application/json")
                .content(mapper.writeValueAsString(Map.of("serviceObjectId", serviceObject.getId(),
                        "orderType", type, "description", "Urządzenie nie chłodzi."))));
    }

    private int codeCount(UUID objectId) {
        return jdbc.queryForObject("select count(*) from service_object_qr_code where service_object_id = ?",
                Integer.class, objectId);
    }

    private ServiceObjectQrCode storedCode(ServiceObjectQrCode.Status status) {
        var code = new ServiceObjectQrCode();
        code.setServiceObject(serviceObject);
        code.setPublicId(UUID.randomUUID());
        code.setStatus(status);
        code.setGeneratedByUser(owner);
        code.setGeneratedAt(now().minusDays(1).truncatedTo(ChronoUnit.SECONDS));
        if (status == ServiceObjectQrCode.Status.REVOKED) {
            code.setRevokedAt(code.getGeneratedAt().plusHours(2));
            code.setRevokedByUser(accounts.findByEmail("technician@example.com").orElseThrow());
        }
        return qrCodes.saveAndFlush(code);
    }

    private void setCurrentCode(ServiceObjectQrCode code) {
        jdbc.update("update service_object set public_id = ?, qr_generated_at = ? where id = ?",
                code.getPublicId(), code.getGeneratedAt(), serviceObject.getId());
    }

    private ServiceObject demoObject() {
        var objectId = jdbc.queryForObject("select id from service_object where serial_number = 'DEMO-QR-001'",
                UUID.class);
        return objects.findById(objectId).orElseThrow();
    }
}
