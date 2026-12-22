package com.wallet.repository;

import com.wallet.entity.FraudCase;
import com.wallet.entity.FraudReviewStatus;
import com.wallet.entity.FraudRiskLevel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface FraudCaseRepository extends JpaRepository<FraudCase, Long> {

    Optional<FraudCase> findByTransferId(Long transferId);

    @Query("""
            SELECT f FROM FraudCase f
            WHERE (:riskLevel IS NULL OR f.riskLevel = :riskLevel)
              AND (:reviewStatus IS NULL OR f.reviewStatus = :reviewStatus)
            """)
    Page<FraudCase> search(
            @Param("riskLevel") FraudRiskLevel riskLevel,
            @Param("reviewStatus") FraudReviewStatus reviewStatus,
            Pageable pageable);
}
