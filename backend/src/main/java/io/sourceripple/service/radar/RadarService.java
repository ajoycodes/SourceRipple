package io.sourceripple.service.radar;

import io.sourceripple.config.SourceRippleProperties;
import io.sourceripple.dto.radar.RadarResponse;
import io.sourceripple.entity.enums.ChangeLabel;
import io.sourceripple.exception.NotFoundException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the radar project for the public page. It answers 404 until the radar has been seeded. */
@Service
@Transactional(readOnly = true)
public class RadarService {

    static final String PROJECT_KEY = "radar.project";
    private static final int RECENT = 25;
    private static final int TITLES = 3;
    private static final int TITLE_CHARS = 120;

    private final JdbcTemplate jdbc;
    private final SourceRippleProperties properties;

    public RadarService(JdbcTemplate jdbc, SourceRippleProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    public RadarResponse overview() {
        UUID projectId = jdbc.query("select value ->> 'projectId' from app_settings where key = ?",
                rs -> rs.next() ? UUID.fromString(rs.getString(1)) : null, PROJECT_KEY);
        if (projectId == null) {
            throw new NotFoundException("The public radar is not running.");
        }

        List<RadarResponse.Page> pages = jdbc.query("""
                select w.name, s.canonical_url, w.status, s.last_success_at, s.last_checked_at,
                       (select count(*) from change_events c where c.source_id = s.id) as changes
                from watches w join sources s on s.id = w.source_id
                where w.project_id = ?
                order by w.name
                """, (rs, row) -> new RadarResponse.Page(rs.getString(1), rs.getString(2),
                rs.getTimestamp(4) == null && rs.getString(3).equals("ACTIVE") ? "WAITING" : rs.getString(3),
                instant(rs.getTimestamp(5)), rs.getLong(6)), projectId);

        Instant since = jdbc.queryForObject("select min(created_at) from watches where project_id = ?",
                (rs, row) -> instant(rs.getTimestamp(1)), projectId);
        int checked = jdbc.queryForObject("""
                select count(*) from watches w join sources s on s.id = w.source_id
                where w.project_id = ? and s.last_success_at is not null
                """, Integer.class, projectId);

        Map<ChangeLabel, Long> labels = new EnumMap<>(ChangeLabel.class);
        Arrays.stream(ChangeLabel.values()).forEach(label -> labels.put(label, 0L));
        jdbc.query("""
                select a.label, count(*) from change_assessments a
                join change_events c on c.id = a.change_event_id
                join watches w on w.source_id = c.source_id
                where w.project_id = ? and a.status = 'DONE'
                group by a.label
                """, rs -> {
            labels.put(ChangeLabel.valueOf(rs.getString(1)), rs.getLong(2));
        }, projectId);

        long changes = pages.stream().mapToLong(RadarResponse.Page::changes).sum();
        return new RadarResponse(since, properties.radar().intervalHours(), properties.ai().enabled(), pages.size(),
                checked, changes, labels, pages, recent(projectId));
    }

    private List<RadarResponse.Change> recent(UUID projectId) {
        Map<UUID, RadarResponse.Change> changes = new LinkedHashMap<>();
        jdbc.query("""
                select c.id, w.name, s.canonical_url, c.occurred_at, c.sections_changed, a.label, a.summary
                from change_events c
                join sources s on s.id = c.source_id
                join watches w on w.source_id = s.id and w.project_id = ?
                left join change_assessments a on a.change_event_id = c.id and a.status = 'DONE'
                order by c.occurred_at desc, c.id
                limit ?
                """, rs -> {
            UUID id = UUID.fromString(rs.getString(1));
            String label = rs.getString(6);
            changes.put(id, new RadarResponse.Change(id, rs.getString(2), rs.getString(3),
                    instant(rs.getTimestamp(4)), rs.getInt(5), new ArrayList<>(),
                    label == null ? null : ChangeLabel.valueOf(label), rs.getString(7)));
        }, projectId, RECENT);

        if (!changes.isEmpty()) {
            jdbc.query("""
                    select change_event_id, title from (
                        select change_event_id, title,
                               row_number() over (partition by change_event_id order by section_key) as n
                        from change_event_sections where change_event_id = any(?)
                    ) ranked where n <= ?
                    order by change_event_id, n
                    """, rs -> {
                RadarResponse.Change change = changes.get(UUID.fromString(rs.getString(1)));
                String title = rs.getString(2).strip();
                change.sectionTitles().add(title.length() <= TITLE_CHARS ? title
                        : title.substring(0, TITLE_CHARS - 1).strip() + "…");
            }, changes.keySet().toArray(UUID[]::new), TITLES);
        }
        return List.copyOf(changes.values());
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
