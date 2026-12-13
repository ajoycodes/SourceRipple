package io.sourceripple.integration.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.sourceripple.entity.enums.ChangeLabel;
import io.sourceripple.service.assessment.AssessmentException;
import io.sourceripple.service.assessment.AssessmentInput;
import io.sourceripple.service.assessment.AssessmentResult;
import io.sourceripple.service.assessment.ChangeAssessmentService;
import io.sourceripple.service.assessment.ChangeClassifier;
import io.sourceripple.service.demo.DemoSeeder;
import io.sourceripple.support.AbstractIntegrationTest;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
    "server.port=18089",
    "sourceripple.public-base-url=http://127.0.0.1:18089",
    "sourceripple.demo.enabled=true",
    "sourceripple.demo.user-password=local-assessment-test-password",
    "sourceripple.demo.webhook-secret=assessment-demo-receiver-secret",
    "sourceripple.ai.enabled=true",
    "sourceripple.ai.api-key=unused-in-this-test"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ChangeAssessmentIT extends AbstractIntegrationTest {

    static final List<AssessmentInput> SEEN = new CopyOnWriteArrayList<>();
    static final AtomicReference<Function<AssessmentInput, AssessmentResult>> ANSWER = new AtomicReference<>();

    @TestConfiguration
    static class FakeModel {

        @Bean
        @Primary
        ChangeClassifier fakeClassifier() {
            return input -> {
                SEEN.add(input);
                return ANSWER.get().apply(input);
            };
        }
    }

    @Autowired
    private DemoSeeder seeder;

    @Autowired
    private ChangeAssessmentService assessments;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        SEEN.clear();
        jdbc.update("delete from change_assessments");
    }

    @Test
    void labelsANewChangeOnceAndShowsItInTheApiAndMcpShape() throws Exception {
        UUID change = paymentsChange();
        ANSWER.set(input -> new AssessmentResult(ChangeLabel.BREAKING, "A payment field was renamed.", "fake-model"));

        assertThat(assessments.labelPending()).isEqualTo(1);
        assertThat(assessments.labelPending()).isZero();

        assertThat(SEEN).hasSize(1);
        assertThat(SEEN.getFirst().pageUrl()).endsWith("/demo/vendor/payments");
        assertThat(SEEN.getFirst().sections()).extracting(AssessmentInput.Section::title).isNotEmpty();
        assertThat(jdbc.queryForObject("select status from change_assessments where change_event_id = ?",
                String.class, change)).isEqualTo("DONE");

        Cookie maintainer = maintainer();
        mvc.perform(get("/api/v1/changes/{id}", change).cookie(maintainer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.change.assessment.label").value("BREAKING"))
                .andExpect(jsonPath("$.change.assessment.summary").value("A payment field was renamed."))
                .andExpect(jsonPath("$.change.assessment.model").value("fake-model"));
        UUID project = jdbc.queryForObject("select id from projects where name = 'E-commerce'", UUID.class);
        mvc.perform(get("/api/v1/projects/{id}/changes", project).cookie(maintainer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].assessment.label").value("BREAKING"));
    }

    @Test
    void retriesAFailureAndStopsAfterAFinalOne() throws Exception {
        UUID change = paymentsChange();
        ANSWER.set(input -> {
            throw new AssessmentException("temporarily unavailable", true);
        });

        assertThat(assessments.labelPending()).isZero();
        assertThat(jdbc.queryForMap("select status, attempts from change_assessments where change_event_id = ?",
                change)).containsEntry("status", "PENDING").containsEntry("attempts", 1);
        assertThat(assessments.labelPending()).isZero();
        assertThat(SEEN).hasSize(1);

        jdbc.update("update change_assessments set claimed_until = now() - interval '1 minute'");
        ANSWER.set(input -> {
            throw new AssessmentException("declined", false);
        });
        assertThat(assessments.labelPending()).isZero();
        assertThat(jdbc.queryForObject("select status from change_assessments where change_event_id = ?",
                String.class, change)).isEqualTo("FAILED");

        mvc.perform(get("/api/v1/changes/{id}", change).cookie(maintainer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.change.assessment").doesNotExist());
    }

    private UUID paymentsChange() throws Exception {
        UUID existing = jdbc.query("select id from change_events limit 1", rs -> rs.next()
                ? UUID.fromString(rs.getString(1)) : null);
        if (existing != null) {
            return existing;
        }

        seeder.seed();
        Cookie admin = createAdminAndLogin();
        mvc.perform(put("/api/v1/admin/demo/fixture").cookie(admin).with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":\"v2\"}"))
                .andExpect(status().is2xxSuccessful());
        UUID watch = jdbc.queryForObject("""
                select w.id from watches w join projects p on w.project_id = p.id where p.name = 'E-commerce'
                """, UUID.class);
        var result = postJson("/api/v1/watches/" + watch + "/check", maintainer(), "{}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("CHANGED"));
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(),
                "$.changeEventId"));
    }

    private Cookie maintainer() throws Exception {
        return sessionCookie(login("maintainer@demo.local", "local-assessment-test-password")
                .andExpect(status().isOk()));
    }
}
