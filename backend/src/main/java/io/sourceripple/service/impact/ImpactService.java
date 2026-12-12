package io.sourceripple.service.impact;

import io.sourceripple.dto.PageResponse;
import io.sourceripple.dto.impact.ExcerptResponse;
import io.sourceripple.dto.impact.ImpactFilters;
import io.sourceripple.dto.impact.ImpactResponse;
import io.sourceripple.dto.impact.ReviewImpactRequest;
import io.sourceripple.entity.ChangeEvent;
import io.sourceripple.entity.Dependency;
import io.sourceripple.entity.Impact;
import io.sourceripple.entity.enums.ChangeType;
import io.sourceripple.entity.enums.MatchConfidence;
import io.sourceripple.entity.enums.MatchState;
import io.sourceripple.entity.enums.ReviewStatus;
import io.sourceripple.exception.BadRequestException;
import io.sourceripple.exception.ConflictException;
import io.sourceripple.exception.ErrorCode;
import io.sourceripple.exception.NotFoundException;
import io.sourceripple.repository.ChangeEventSectionRepository;
import io.sourceripple.repository.DependencyRepository;
import io.sourceripple.repository.ImpactRepository;
import io.sourceripple.repository.UserRepository;
import io.sourceripple.security.AccessPolicy;
import io.sourceripple.service.SourceRippleMetrics;
import io.sourceripple.service.change.SectionDiffService.ChangedSection;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImpactService {

    private final DependencyRepository dependencies;
    private final ImpactRepository impacts;
    private final ChangeEventSectionRepository changeSections;
    private final UserRepository users;
    private final EntityManager entities;
    private final AccessPolicy access;
    private final Clock clock;
    private final SourceRippleMetrics metrics;

    public ImpactService(
            DependencyRepository dependencies,
            ImpactRepository impacts,
            ChangeEventSectionRepository changeSections,
            UserRepository users,
            EntityManager entities,
            AccessPolicy access,
            Clock clock,
            SourceRippleMetrics metrics) {
        this.dependencies = dependencies;
        this.impacts = impacts;
        this.changeSections = changeSections;
        this.users = users;
        this.entities = entities;
        this.access = access;
        this.clock = clock;
        this.metrics = metrics;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<Impact> createImpacts(UUID eventId, UUID sourceId, List<ChangedSection> changes) {
        if (changes.isEmpty()) {
            return List.of();
        }

        Map<String, ChangedSection> bySection = new HashMap<>();
        changes.forEach(change -> bySection.put(change.key(), change));

        ChangeEvent event = entities.getReference(ChangeEvent.class, eventId);
        Instant now = clock.instant();
        List<Impact> matched = new ArrayList<>();

        for (Dependency dependency : dependencies.findActiveTargets(sourceId)) {
            MatchConfidence confidence = classify(dependency.getSectionKey(), bySection);
            if (confidence != null) {
                matched.add(new Impact(event, dependency, dependency.getWatch().getProject(), confidence, now));
            }
        }

        List<Impact> saved = impacts.saveAll(matched);
        saved.forEach(impact -> metrics.recordImpactCreated(impact.getMatchConfidence().name()));
        return saved;
    }

    public static MatchConfidence classify(String key, Map<String, ChangedSection> bySection) {
        if (key == null) {
            return bySection.isEmpty() ? null : MatchConfidence.MATCHED;
        }

        ChangedSection section = bySection.get(key);
        if (section == null) {
            return null;
        }
        if (section.state() == MatchState.UNCERTAIN || section.state() == MatchState.MISSING) {
            return MatchConfidence.UNCERTAIN;
        }

        return section.type() == ChangeType.ADDED ? null : MatchConfidence.MATCHED;
    }

    @Transactional(readOnly = true)
    public PageResponse<ImpactResponse> list(UUID projectId, ImpactFilters filters, int page, int size) {
        access.requireProjectMember(projectId);

        if (filters.from() != null && filters.to() != null && filters.from().isAfter(filters.to())) {
            throw new BadRequestException(ErrorCode.VALIDATION_FAILED, "The date range start must precede its end.");
        }

        Sort newestFirst = Sort.by("createdAt", "id").descending();
        Page<Impact> result = impacts.findAll(
                specification(projectId, filters), PageResponse.request(page, size, newestFirst));

        Map<UUID, List<ExcerptResponse>> excerpts = excerptsFor(result.getContent());
        return PageResponse.from(result, impact -> toResponse(impact, excerpts));
    }

    @Transactional(readOnly = true)
    public ImpactResponse get(UUID impactId) {
        access.requireImpactMember(impactId);

        Impact impact = impacts.findById(impactId).orElseThrow(ImpactService::impactNotFound);
        return toResponse(impact, excerptsFor(List.of(impact)));
    }

    @Transactional(readOnly = true)
    public List<ImpactResponse> forChange(UUID changeId) {
        access.requireChangeMember(changeId);

        // An API key sees only the impacts on its own project.
        Optional<UUID> keyProject = access.keyProject();
        List<Impact> result = impacts.findByChangeEventIdOrderById(changeId).stream()
                .filter(impact -> keyProject.map(project -> project.equals(impact.getProject().getId())).orElse(true))
                .toList();
        Map<UUID, List<ExcerptResponse>> excerpts = excerptsFor(result);
        return result.stream().map(impact -> toResponse(impact, excerpts)).toList();
    }

    @PreAuthorize("hasAnyRole('MAINTAINER','REVIEWER')")
    @Transactional
    public ImpactResponse review(UUID impactId, ReviewImpactRequest request, UUID reviewerId) {
        access.requireImpactMember(impactId);

        Impact impact = impacts.findByIdForUpdate(impactId).orElseThrow(ImpactService::impactNotFound);
        String note = request.note() == null || request.note().isBlank() ? null : request.note().strip();
        validateTransition(impact.getReviewStatus(), request.status(), note);

        impact.review(request.status(), note, users.getReferenceById(reviewerId), clock.instant());
        metrics.recordImpactReview(request.status().name());

        return toResponse(impact, excerptsFor(List.of(impact)));
    }

    private static void validateTransition(ReviewStatus current, ReviewStatus target, String note) {
        boolean permitted = switch (current) {
            case NEW -> target == ReviewStatus.INVESTIGATING
                    || target == ReviewStatus.RESOLVED
                    || target == ReviewStatus.DISMISSED;
            case INVESTIGATING -> target == ReviewStatus.RESOLVED || target == ReviewStatus.DISMISSED;
            case RESOLVED, DISMISSED -> target == ReviewStatus.INVESTIGATING;
        };

        if (!permitted) {
            throw new ConflictException(ErrorCode.INVALID_TRANSITION, "That review transition is not allowed.");
        }
        if (target == ReviewStatus.DISMISSED && (note == null || note.isBlank())) {
            throw new ConflictException(ErrorCode.INVALID_TRANSITION, "Add a note when dismissing an impact.");
        }
    }

    // Loads a short before and after text for every changed section, grouped by change id.
    private Map<UUID, List<ExcerptResponse>> excerptsFor(List<Impact> values) {
        Collection<UUID> changeIds = values.stream()
                .map(impact -> impact.getChangeEvent().getId())
                .distinct()
                .toList();

        if (changeIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, List<ExcerptResponse>> excerpts = new LinkedHashMap<>();

        for (var row : changeSections.excerpts(changeIds)) {
            ExcerptResponse excerpt =
                    new ExcerptResponse(row.getSectionKey(), row.getTitle(), row.getOldText(), row.getNewText());
            excerpts.computeIfAbsent(row.getChangeId(), id -> new ArrayList<>()).add(excerpt);
        }

        return excerpts;
    }

    // A whole page dependency shows the first changed section, a section dependency shows its own.
    private static ImpactResponse toResponse(Impact impact, Map<UUID, List<ExcerptResponse>> excerpts) {
        List<ExcerptResponse> candidates = excerpts.getOrDefault(impact.getChangeEvent().getId(), List.of());
        String section = impact.getDependency().getSectionKey();

        ExcerptResponse excerpt = candidates.stream()
                .filter(item -> section == null || section.equals(item.key()))
                .findFirst()
                .orElse(null);

        return ImpactResponse.from(impact, excerpt);
    }

    private static Specification<Impact> specification(UUID projectId, ImpactFilters filters) {
        return (root, query, criteria) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(criteria.equal(root.get("project").get("id"), projectId));

            if (filters.status() != null) {
                conditions.add(criteria.equal(root.get("reviewStatus"), filters.status()));
            }
            if (filters.confidence() != null) {
                conditions.add(criteria.equal(root.get("matchConfidence"), filters.confidence()));
            }
            if (filters.sourceId() != null) {
                conditions.add(criteria.equal(root.get("changeEvent").get("source").get("id"), filters.sourceId()));
            }
            if (filters.from() != null) {
                conditions.add(criteria.greaterThanOrEqualTo(root.<Instant>get("createdAt"), filters.from()));
            }
            if (filters.to() != null) {
                conditions.add(criteria.lessThanOrEqualTo(root.<Instant>get("createdAt"), filters.to()));
            }

            return criteria.and(conditions.toArray(Predicate[]::new));
        };
    }

    private static NotFoundException impactNotFound() {
        return new NotFoundException("The impact was not found.");
    }
}
