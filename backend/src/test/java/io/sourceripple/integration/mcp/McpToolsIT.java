package io.sourceripple.integration.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.sourceripple.support.AbstractIntegrationTest;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class McpToolsIT extends AbstractIntegrationTest {

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private Cookie maintainer;
    private String key;
    private UUID change;

    @BeforeEach
    void setUp() throws Exception {
        maintainer = registerAndLogin("MAINTAINER");
        String organization = createOrganization(maintainer, "Agents");
        String checkout = createProject(maintainer, organization, "Checkout");
        String billing = createProject(maintainer, organization, "Billing");
        change = seedChange(UUID.fromString(organization), UUID.fromString(checkout), UUID.fromString(billing));
        key = JsonPath.read(postJson("/api/v1/projects/" + checkout + "/api-keys", maintainer,
                        "{\"name\":\"agent\",\"scopes\":[\"READ\"]}")
                .andReturn().getResponse().getContentAsString(), "$.key");
    }

    @Test
    void getChangeMatchesRestAndLabelsPageText() throws Exception {
        String session = initialize();
        String result = call(session, 2, "tools/call",
                "{\"name\":\"sourceripple_get_change\",\"arguments\":{\"changeId\":\"" + change + "\"}}");
        String text = JsonPath.read(result, "$.result.content[0].text");

        assertThat(JsonPath.<String>read(text, "$.change.changeId")).isEqualTo(change.toString());
        assertThat(JsonPath.<List<String>>read(text, "$.affectedDependencies[*].externalId"))
                .containsExactly("checkout-service");
        assertThat(JsonPath.<String>read(text, "$.untrusted_web_content.sections[0].newText"))
                .isEqualTo("customer_reference is required");

        String rest = mvc.perform(get("/api/v1/changes/{id}", change).header("Authorization", "Bearer " + key))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Object>read(text, "$.untrusted_web_content.sections"))
                .isEqualTo(JsonPath.read(rest, "$.sections"));
        assertThat(JsonPath.<List<String>>read(rest, "$.affectedDependencies[*].externalId"))
                .containsExactly("checkout-service");
    }

    @Test
    void listToolsNamesTheThreeReadTools() throws Exception {
        String session = initialize();
        String result = call(session, 3, "tools/list", "{}");

        assertThat(JsonPath.<List<String>>read(result, "$.result.tools[*].name")).containsExactlyInAnyOrder(
                "sourceripple_list_projects", "sourceripple_list_impacts", "sourceripple_get_change");
        String projects = call(session, 4, "tools/call", "{\"name\":\"sourceripple_list_projects\",\"arguments\":{}}");
        assertThat((String) JsonPath.read(projects, "$.result.content[0].text")).contains("Checkout")
                .doesNotContain("Billing");
    }

    @Test
    void mcpWithoutAKeyIsUnauthorized() throws Exception {
        var response = http.send(request(null, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(401);
    }

    private String initialize() throws Exception {
        var response = http.send(request(null, """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
                "capabilities":{},"clientInfo":{"name":"it","version":"1"}}}
                """, true), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        String session = response.headers().firstValue("Mcp-Session-Id").orElse(null);
        http.send(request(session, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", true),
                HttpResponse.BodyHandlers.ofString());
        return session;
    }

    private String call(String session, int id, String method, String params) throws Exception {
        var response = http.send(request(session,
                "{\"jsonrpc\":\"2.0\",\"id\":%d,\"method\":\"%s\",\"params\":%s}".formatted(id, method, params), true),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json(response.body());
    }

    /** Streamable HTTP may answer as plain JSON or as one SSE event; either way, take the JSON-RPC message. */
    private static String json(String body) {
        String trimmed = body.strip();
        if (trimmed.startsWith("{")) {
            return trimmed;
        }
        return trimmed.lines().filter(line -> line.startsWith("data:")).map(line -> line.substring(5).strip())
                .reduce("", String::concat);
    }

    private HttpRequest request(String session, String body) {
        return request(session, body, false);
    }

    private HttpRequest request(String session, String body, boolean withKey) {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (withKey) {
            builder.header("Authorization", "Bearer " + key);
        }
        if (session != null) {
            builder.header("Mcp-Session-Id", session);
        }
        return builder.build();
    }

    private UUID seedChange(UUID organization, UUID checkout, UUID billing) {
        UUID source = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        UUID section = UUID.randomUUID();
        jdbc.update("""
                insert into sources (id, organization_id, canonical_url, kind, status)
                values (?, ?, 'https://vendor.example/payments', 'HTML', 'ACTIVE')
                """, source, organization);
        jdbc.update("""
                insert into change_events (id, source_id, fingerprint, sections_changed, occurred_at)
                values (?, ?, ?, 1, now())
                """, event, source, (event.toString() + source).replace("-", "").substring(0, 64));
        jdbc.update("""
                insert into change_event_sections (id, change_event_id, section_key, title, change_type, match_state,
                  old_text, new_text, diff_ops)
                values (?, ?, 'payments/parameters', 'Parameters', 'MODIFIED', 'MATCHED',
                  'customer_id is required', 'customer_reference is required', '[]'::jsonb)
                """, section, event);
        impact(checkout, source, event, "checkout-service");
        impact(billing, source, event, "billing-service");
        return event;
    }

    private void impact(UUID project, UUID source, UUID event, String externalId) {
        UUID watch = UUID.randomUUID();
        UUID dependency = UUID.randomUUID();
        jdbc.update("""
                insert into watches (id, project_id, source_id, mode, interval_hours, status, created_by, created_at)
                select ?, ?, ?, 'WHOLE_PAGE', 24, 'ACTIVE', o.owner_user_id, now()
                from projects p join organizations o on o.id = p.organization_id where p.id = ?
                """, watch, project, source, project);
        jdbc.update("""
                insert into dependencies (id, watch_id, object_type, external_id, display_name, created_at)
                values (?, ?, 'SERVICE', ?, ?, now())
                """, dependency, watch, externalId, externalId);
        jdbc.update("""
                insert into impacts (id, change_event_id, dependency_id, project_id, match_confidence, review_status,
                  created_at)
                values (?, ?, ?, ?, 'MATCHED', 'NEW', now())
                """, UUID.randomUUID(), event, dependency, project);
    }
}
