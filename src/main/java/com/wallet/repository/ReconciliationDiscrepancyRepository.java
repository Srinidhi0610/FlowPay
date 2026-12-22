package com.wallet.repository;

import com.wallet.entity.DiscrepancyResolutionStatus;
import com.wallet.entity.DiscrepancySeverity;
import com.wallet.entity.ReconciliationDiscrepancy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReconciliationDiscrepancyRepository extends JpaRepository<ReconciliationDiscrepancy, Long> {

    List<ReconciliationDiscrepancy> findByReconciliationRunIdOrderByIdAsc(Long runId);

    @Query("""
            SELECT d FROM ReconciliationDiscrepancy d
            WHERE (:runId IS NULL OR d.reconciliationRun.id = :runId)
              AND (:severity IS NULL OR d.severity = :severity)
              AND (:resolutionStatus IS NULL OR d.resolutionStatus = :resolutionStatus)
            """)
    Page<ReconciliationDiscrepancy> search(
            @Param("runId") Long runId,
            @Param("severity") DiscrepancySeverity severity,
            @Param("resolutionStatus") DiscrepancyResolutionStatus resolutionStatus,
            Pageable pageable);
}
