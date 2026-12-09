package serwio.integration.flow;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        useMainMethod = SpringBootTest.UseMainMethod.ALWAYS, properties = {
        "server.address=127.0.0.1",
        "app.database.temporary=${SERWIO_E2E_H2:true}",
        "app.demo.seed.enabled=true",
        "app.demo.seed.password=company-e2e-fixture-password",
        "spring.docker.compose.enabled=false",
        "spring.datasource.url=${SERWIO_E2E_DB_URL:jdbc:postgresql://127.0.0.1:1/serwio_e2e}",
        "spring.datasource.username=${SERWIO_E2E_DB_USER:serwio_e2e}",
        "spring.datasource.password=${SERWIO_E2E_DB_PASSWORD:serwio_e2e}",
        "spring.jpa.hibernate.ddl-auto=update"
})
abstract class HttpFlowFixture {
    static final String COMPANY_PASSWORD = "company-e2e-fixture-password";
    static final String OWNER_PASSWORD = "owner-e2e-fixture-password";
    static final String TEMPORARY_PASSWORD = "tech-e2e-temporary-password";
    static final String TECHNICIAN_PASSWORD = "tech-e2e-fixture-password";
    static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");

    @LocalServerPort int port;
    @Autowired ObjectMapper mapper;
    @MockitoBean Clock visitClock;

    final Api api() {
        return new Api(port, mapper);
    }

    static final class Api {
        private final int port;
        private final ObjectMapper mapper;
        private final HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build();

        private Api(int port, ObjectMapper mapper) {
            this.port = port;
            this.mapper = mapper;
        }

        void login(String email, String password) throws Exception {
            request("POST", "/login", 200, "username=" + encode(email) + "&password=" + encode(password),
                    "application/x-www-form-urlencoded");
        }

        JsonNode get(String path) throws Exception {
            return request("GET", path, 200, null, null);
        }

        JsonNode post(String path, int status, Map<String, ?> data) throws Exception {
            return sendJson("POST", path, status, data);
        }

        ApiResponse postResponse(String path, Map<String, ?> data) throws Exception {
            return sendJsonResponse("POST", path, data);
        }

        JsonNode put(String path, int status, Map<String, ?> data) throws Exception {
            return sendJson("PUT", path, status, data);
        }

        private JsonNode sendJson(String method, String path, int status, Map<String, ?> data) throws Exception {
            return request(method, path, status, data == null ? null : mapper.writeValueAsString(data), "application/json");
        }

        private ApiResponse sendJsonResponse(String method, String path, Map<String, ?> data) throws Exception {
            return requestResponse(method, path, data == null ? null : mapper.writeValueAsString(data), "application/json");
        }

        JsonNode request(String method, String path, int status, String data, String contentType) throws Exception {
            var response = requestResponse(method, path, data, contentType);
            assertThat(response.status()).as("%s %s", method, path).isEqualTo(status);
            return response.body();
        }

        private ApiResponse requestResponse(String method, String path, String data, String contentType) throws Exception {
            var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .timeout(Duration.ofSeconds(10)).header("Accept", "application/json");
            if (!method.equals("GET")) {
                var token = get("/api/csrf");
                builder.header(token.path("headerName").asText(), token.path("token").asText());
            }
            if (data != null) builder.header("Content-Type", contentType);
            var request = builder.method(method, data == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(data)).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            var body = response.body().isBlank() ? null : mapper.readTree(response.body());
            return new ApiResponse(response.statusCode(), body);
        }

        private String encode(String value) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }
    }

    record ApiResponse(int status, JsonNode body) {}
}
