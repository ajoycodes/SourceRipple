package io.sourceripple.service.change;

import io.sourceripple.dto.PageResponse;
import io.sourceripple.dto.change.ChangeResponse;
import io.sourceripple.dto.change.ChangeSectionResponse;
import io.sourceripple.dto.change.ChangeSummaryResponse;
import io.sourceripple.dto.impact.ImpactResponse;
import io.sourceripple.entity.ChangeAssessment;
import io.sourceripple.entity.ChangeEvent;
import io.sourceripple.exception.NotFoundException;
import io.sourceripple.repository.ChangeAssessmentRepository;
import io.sourceripple.repository.ChangeEventRepository;
import io.sourceripple.repository.ChangeEventSectionRepository;
import io.sourceripple.security.AccessPolicy;
import io.sourceripple.service.impact.ImpactService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ChangeService {

    private final ChangeEventRepository changes;
    private final ChangeEventSectionRepository sections;
    private final ChangeAssessmentRepository assessments;
    private final ImpactService impacts;
    private final AccessPolicy access;

    public ChangeService(
            ChangeEventRepository changes,
            ChangeEventSectionRepository sections,
            ChangeAssessmentRepository assessments,
            ImpactService impacts,
            AccessPolicy access) {
        this.changes = changes;
        this.sections = sections;
        this.assessments = assessments;
        this.impacts = impacts;
        this.access = access;
    }

    public PageResponse<ChangeSummaryResponse> list(UUID projectId, int page, int size) {
        access.requireProjectMember(projectId);

        Sort newestFirst = Sort.by("occurredAt", "id").descending();
        Page<ChangeEvent> found = changes.findProjectChanges(projectId, PageResponse.request(page, size, newestFirst));
        Map<UUID, ChangeAssessment> labels = assessments
                .findByChangeEventIdIn(found.getContent().stream().map(ChangeEvent::getId).toList())
                .stream()
                .collect(Collectors.toMap(ChangeAssessment::getChangeEventId, Function.identity()));
        return PageResponse.from(found, change -> ChangeSummaryResponse.from(change, labels.get(change.getId())));
    }

    public ChangeResponse get(UUID changeId) {
        access.requireChangeMember(changeId);

        ChangeEvent change = changes.findById(changeId)
                .orElseThrow(() -> new NotFoundException("The change was not found."));

        List<ChangeSectionResponse> changedSections = sections.findByChangeEventIdOrderBySectionKeyAsc(changeId)
                .stream()
                .map(ChangeSectionResponse::from)
                .toList();
        List<ImpactResponse> affected = impacts.forChange(changeId);

        ChangeAssessment assessment = assessments.findById(changeId).orElse(null);
        return new ChangeResponse(ChangeSummaryResponse.from(change, assessment), changedSections, affected);
    }
}
