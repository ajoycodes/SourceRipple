package io.sourceripple.repository;

import io.sourceripple.entity.Watch;
import io.sourceripple.entity.enums.WatchStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface WatchRepository extends JpaRepository<Watch, UUID> {

    boolean existsByProjectIdAndSourceId(UUID projectId, UUID sourceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Watch w where w.id = :watchId and w.project.id = :projectId")
    Optional<Watch> findInProjectForUpdate(UUID projectId, UUID watchId);

    long countByProjectId(UUID projectId);

    long countByStatus(WatchStatus status);

    long countByProjectOrganizationId(UUID organizationId);

    List<Watch> findBySourceIdAndStatus(UUID sourceId, WatchStatus status);

    List<Watch> findBySourceIdAndStatusAndProjectArchivedAtIsNull(UUID sourceId, WatchStatus status);

    @EntityGraph(attributePaths = "source")
    Page<Watch> findByProjectId(UUID projectId, Pageable pageable);

    @Query("select w.project.organization.id from Watch w where w.id = :watchId")
    Optional<UUID> findOrganizationIdById(UUID watchId);

    boolean existsByIdAndProjectId(UUID id, UUID projectId);

    @Query("select w.source.id from Watch w where w.id = :watchId")
    Optional<UUID> findSourceIdById(UUID watchId);

    @Query("select w.project.id from Watch w where w.id = :watchId")
    Optional<UUID> findProjectIdById(UUID watchId);

    @Query("""
            select w.source.id from Watch w
            where w.project.id = :projectId
            order by w.source.id
            """)
    List<UUID> findSourceIds(UUID projectId);

    Optional<Watch> findByProjectIdAndSourceId(UUID projectId, UUID sourceId);

    @Query("select min(w.intervalHours) from Watch w where w.source.id = :sourceId and w.status = :status")
    Optional<Integer> findMinimumInterval(UUID sourceId, WatchStatus status);

    @Query("""
            select count(w) as watchCount,
                   count(case when s.lastErrorCode is not null then 1 else null end) as failingSources,
                   max(s.lastCheckedAt) as lastCheckAt
            from Watch w join w.source s
            where w.project.id = :projectId
            """)
    ProjectWatchSummary summarize(UUID projectId);

    interface ProjectWatchSummary {
        long getWatchCount();
        long getFailingSources();
        Instant getLastCheckAt();
    }
}
