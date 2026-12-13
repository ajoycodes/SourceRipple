package io.sourceripple.repository;

import io.sourceripple.entity.ChangeEvent;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ChangeEventRepository extends JpaRepository<ChangeEvent, UUID> {

    boolean existsByFingerprint(String fingerprint);

    @Query("select c.source.organization.id from ChangeEvent c where c.id = :changeId")
    Optional<UUID> findOrganizationIdById(UUID changeId);

    @EntityGraph(attributePaths = "source")
    @Query("""
            select c from ChangeEvent c
            where exists (select 1 from Watch w where w.project.id = :projectId and w.source.id = c.source.id)
            """)
    Page<ChangeEvent> findProjectChanges(UUID projectId, Pageable pageable);

    @Query("""
            select count(w) > 0 from ChangeEvent c, Watch w
            where c.id = :changeId and w.source = c.source and w.project.id = :projectId
            """)
    boolean isWatchedByProject(UUID changeId, UUID projectId);
}
