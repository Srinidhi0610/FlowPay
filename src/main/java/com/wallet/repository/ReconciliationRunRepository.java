package com.wallet.repository;

import com.wallet.entity.ReconciliationRun;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ReconciliationRunRepository extends JpaRepository<ReconciliationRun, Long> {

    Optional<ReconciliationRun> findTopByOrderByStartedAtDescIdDesc();

    Page<ReconciliationRun> findAllByOrderByStartedAtDescIdDesc(Pageable pageable);
}
