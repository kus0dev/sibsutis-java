package com.example.repairdesk;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RepairDeskIntegrationTest {

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void httpRequestPassesControllerServiceAndStorageFromReceptionToIssuance() throws Exception {
        HttpResponse<String> created = post("/tickets", """
                {"deviceName":"Integration laptop","issueDescription":"No display"}
                """);

        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.headers().firstValue("Location")).isPresent();
        Number createdId = JsonPath.read(created.body(), "$.id");
        long id = createdId.longValue();

        HttpResponse<String> assigned = patch("/tickets/" + id + "/status", """
                {"status":"IN_PROGRESS","technicianId":2}
                """);
        assertThat(assigned.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Number>read(assigned.body(), "$.technicianId").longValue()).isEqualTo(2);

        HttpResponse<String> ready = patch("/tickets/" + id + "/status", """
                {"status":"READY","resolution":"Display cable replaced"}
                """);
        assertThat(ready.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(ready.body(), "$.resolution")).isEqualTo("Display cable replaced");

        HttpResponse<String> issued = patch("/tickets/" + id + "/status", """
                {"status":"ISSUED"}
                """);
        assertThat(issued.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(issued.body(), "$.status")).isEqualTo("ISSUED");

        HttpResponse<String> report = get("/reports/workload");
        assertThat(report.statusCode()).isEqualTo(200);
        Number issuedCount = JsonPath.read(report.body(), "$.byStatus.ISSUED");
        assertThat(issuedCount.longValue()).isGreaterThanOrEqualTo(1);
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return send("POST", path, body);
    }

    private HttpResponse<String> patch(String path, String body) throws Exception {
        return send("PATCH", path, body);
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
