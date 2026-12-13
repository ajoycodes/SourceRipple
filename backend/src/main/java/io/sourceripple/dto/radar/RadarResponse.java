package io.sourceripple.dto.radar;

import io.sourceripple.entity.enums.ChangeLabel;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the public radar has seen. Only page names, section titles and model summaries, never the page text. */
public record RadarResponse(
        Instant since,
        int intervalHours,
        boolean labelsEnabled,
        int pagesWatched,
        int pagesChecked,
        long changesDetected,
        Map<ChangeLabel, Long> labels,
        List<Page> pages,
        List<Change> recent) {

    public record Page(String name, String url, String status, Instant lastCheckedAt, long changes) {}

    public record Change(
            UUID changeId,
            String pageName,
            String url,
            Instant occurredAt,
            int sectionsChanged,
            List<String> sectionTitles,
            ChangeLabel label,
            String summary) {}
}
