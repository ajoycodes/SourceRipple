package io.sourceripple.repository;

import io.sourceripple.entity.ChangeAssessment;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ChangeAssessmentRepository extends JpaRepository<ChangeAssessment, UUID> {

    List<ChangeAssessment> findByChangeEventIdIn(Collection<UUID> changeEventIds);

    /** Queues every change since the given time that has no assessment yet. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into change_assessments (change_event_id, status, attempts, updated_at)
            select c.id, 'PENDING', 0, :now from change_events c
            where c.occurred_at >= :since
              and not exists (select 1 from change_assessments a where a.change_event_id = c.id)
            on conflict (change_event_id) do nothing
            """)
    int queueMissing(Instant since, Instant now);

    /** Locks up to {@code limit} pending changes, oldest first, skipping rows another scheduler holds. */
    @Query(nativeQuery = true, value = """
            select * from change_assessments
            where status = 'PENDING' and attempts < :maxAttempts
              and (claimed_until is null or claimed_until < :now)
            order by updated_at, change_event_id
            limit :limit
            for update skip locked
            """)
    List<ChangeAssessment> lockClaimable(Instant now, int maxAttempts, int limit);

    @Query(nativeQuery = true, value = "select * from change_assessments where change_event_id = :id for update")
    ChangeAssessment lockById(UUID id);
}
