package com.wallet.repository;

import com.wallet.entity.AuditAction;
import com.wallet.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:actorUserId IS NULL OR a.actorUserId = :actorUserId)
              AND (:action IS NULL OR a.action = :action)
              AND (:resourceType IS NULL OR a.resourceType = :resourceType)
              AND (:resourceId IS NULL OR a.resourceId = :resourceId)
              AND (:correlationId IS NULL OR a.correlationId = :correlationId)
            """)
    Page<AuditLog> search(
            @Param("actorUserId") Long actorUserId,
            @Param("action") AuditAction action,
            @Param("resourceType") String resourceType,
            @Param("resourceId") String resourceId,
            @Param("correlationId") String correlationId,
            Pageable pageable);
}
