package com.wallet.repository;

import com.wallet.entity.TransferStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TransferStatusHistoryRepository extends JpaRepository<TransferStatusHistory, Long> {

    List<TransferStatusHistory> findByTransferIdOrderByCreatedAtAscIdAsc(Long transferId);
}
