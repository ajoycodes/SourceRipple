package io.sourceripple.repository;

import io.sourceripple.entity.Impact;
import io.sourceripple.entity.enums.ReviewStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ImpactRepository extends JpaRepository<Impact, UUID>, JpaSpecificationExecutor<Impact> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Impact i where i.id = :impactId")
    Optional<Impact> findByIdForUpdate(UUID impactId);

    @Query("select i.project.organization.id from Impact i where i.id = :impactId")
    Optional<UUID> findOrganizationIdById(UUID impactId);

    boolean existsByIdAndProjectId(UUID id, UUID projectId);

    List<Impact> findByChangeEventIdOrderById(UUID changeId);

    @Override
    @EntityGraph(attributePaths = {
        "dependency", "dependency.watch", "changeEvent", "changeEvent.source", "project", "reviewedBy"
    })
    Page<Impact> findAll(Specification<Impact> spec, Pageable pageable);

    @Query("""
            select i.reviewStatus as status, count(i) as total
            from Impact i where i.project.id = :projectId
            group by i.reviewStatus
            """)
    List<StatusCount> countByReviewStatus(UUID projectId);

    interface StatusCount {
        ReviewStatus getStatus();
        long getTotal();
    }
}
