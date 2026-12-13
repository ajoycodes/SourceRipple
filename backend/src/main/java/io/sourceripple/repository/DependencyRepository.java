package io.sourceripple.repository;

import io.sourceripple.entity.Dependency;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DependencyRepository extends JpaRepository<Dependency, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Dependency d where d.id = :dependencyId")
    Optional<Dependency> findByIdForUpdate(UUID dependencyId);

    @Query("select d.watch.project.organization.id from Dependency d where d.id = :dependencyId")
    Optional<UUID> findOrganizationIdById(UUID dependencyId);

    boolean existsByIdAndWatchProjectId(UUID id, UUID projectId);

    Page<Dependency> findByWatchProjectId(UUID projectId, Pageable pageable);

    @Query("""
            select count(d) > 0 from Dependency d
            where d.watch.id = :watchId and d.externalId = :externalId
              and coalesce(d.sectionKey, '') = coalesce(:sectionKey, '')
              and (:excludedId is null or d.id <> :excludedId)
            """)
    boolean duplicate(UUID watchId, String sectionKey, String externalId, UUID excludedId);

    @Query("""
            select d from Dependency d join fetch d.watch w join fetch w.project p
            where w.source.id = :sourceId and w.status = io.sourceripple.entity.enums.WatchStatus.ACTIVE
              and p.archivedAt is null and d.active = true
            order by d.id
            """)
    List<Dependency> findActiveTargets(UUID sourceId);
}
