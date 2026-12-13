package io.sourceripple.integration.radar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.sourceripple.entity.enums.RunTrigger;
import io.sourceripple.service.monitor.MonitorService;
import io.sourceripple.service.radar.RadarSeeder;
import io.sourceripple.support.AbstractIntegrationTest;
import java.time.Duration;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
    "server.port=18089",
    "sourceripple.public-base-url=http://127.0.0.1:18089",
    "sourceripple.demo.enabled=true",
    "sourceripple.demo.user-password=local-radar-test-password",
    "sourceripple.demo.webhook-secret=radar-demo-receiver-secret",
    "sourceripple.radar.enabled=true",
    "sourceripple.radar.pages=classpath:radar/test-pages.json"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RadarIT extends AbstractIntegrationTest {

    @Autowired
    private RadarSeeder seeder;

    @Autowired
    private MonitorService monitors;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void seedsOnceAndShowsWhatItFoundToAnyoneWithoutText() throws Exception {
        seeder.seed();
        seeder.seed();
        await().atMost(Duration.ofSeconds(30)).until(() -> watchCount() == 2);
        assertThat(jdbc.queryForObject(
                "select count(*) from organizations where name = 'Public radar'", Long.class)).isOne();

        mvc.perform(get("/api/v1/public/radar"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", Matchers.containsString("max-age=60")))
                .andExpect(jsonPath("$.intervalHours").value(12))
                .andExpect(jsonPath("$.labelsEnabled").value(false))
                .andExpect(jsonPath("$.pagesWatched").value(2))
                .andExpect(jsonPath("$.pagesChecked").value(2))
                .andExpect(jsonPath("$.changesDetected").value(0))
                .andExpect(jsonPath("$.pages[0].name").value("Nutrition API"));

        var admin = createAdminAndLogin();
        mvc.perform(put("/api/v1/admin/demo/fixture").cookie(admin).with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":\"v2\"}"))
                .andExpect(status().is2xxSuccessful());
        UUID source = jdbc.queryForObject("""
                select s.id from sources s join watches w on w.source_id = s.id where w.name = 'Payments API'
                """, UUID.class);
        jdbc.update("update sources set next_check_at = now() - interval '1 minute' where id = ?", source);

        UUID change = await().atMost(Duration.ofSeconds(60)).until(() -> {
            monitors.runDueWork(Duration.ofSeconds(20), RunTrigger.TICK);
            return jdbc.query("select id from change_events where source_id = ?",
                    rs -> rs.next() ? UUID.fromString(rs.getString(1)) : null, source);
        }, id -> id != null);

        mvc.perform(get("/api/v1/public/radar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changesDetected").value(1))
                .andExpect(jsonPath("$.recent[0].changeId").value(change.toString()))
                .andExpect(jsonPath("$.recent[0].pageName").value("Payments API"))
                .andExpect(jsonPath("$.recent[0].sectionTitles").isNotEmpty())
                .andExpect(jsonPath("$.recent[0].oldText").doesNotExist())
                .andExpect(jsonPath("$.labels.BREAKING").value(0));
    }

    private long watchCount() {
        return jdbc.queryForObject("""
                select count(*) from watches w join projects p on p.id = w.project_id where p.name = 'Vendor API docs'
                """, Long.class);
    }
}
