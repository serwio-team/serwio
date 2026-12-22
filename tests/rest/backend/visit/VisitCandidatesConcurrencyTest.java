package serwio.rest.visit;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import serwio.order.repository.ServiceOrderRepository;
import serwio.restsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VisitCandidatesConcurrencyTest extends OrderApiFixture {
    @MockitoSpyBean private ServiceOrderRepository observedOrders;

    @Test
    void candidateReadUsesTheSameAssignmentsAsItsAccessCheck() throws Exception {
        var company = login(companyA);
        var originalAssignee = login(technicianLogin);
        var path = orderPath(orderId) + "/visits/candidates";
        put(company, body(0, List.of(), List.of(t1.getId()), t1.getId())).andExpect(status().isOk());

        var accessChecked = new CountDownLatch(1);
        var assignmentChanged = new CountDownLatch(1);
        // Domyślna odpowiedź spy wywołuje rzeczywiste zapytanie proxy Spring Data.
        var repositoryQuery = mockingDetails(observedOrders).getMockCreationSettings().getDefaultAnswer();
        doAnswer(invocation -> {
            var authorized = (boolean) repositoryQuery.answer(invocation);
            accessChecked.countDown();
            assertThat(assignmentChanged.await(10, TimeUnit.SECONDS)).isTrue();
            return authorized;
        }).when(observedOrders).hasCurrentTechnicianAccess(orderId, technicianLogin.getId());

        try (var executor = Executors.newSingleThreadExecutor()) {
            var pending = executor.submit(() -> mvc.perform(get(path).session(originalAssignee))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].id", contains(t1.getId().toString()))));
            try {
                assertThat(accessChecked.await(10, TimeUnit.SECONDS)).isTrue();
                put(company, body(1, List.of(), List.of(t2.getId()), t2.getId())).andExpect(status().isOk());
            } finally {
                assignmentChanged.countDown();
            }
            pending.get(10, TimeUnit.SECONDS);
        }

        mvc.perform(get(path).session(originalAssignee)).andExpect(status().isNotFound());
        mvc.perform(get(path).session(company)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(t2.getId().toString())));
    }
}
