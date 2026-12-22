package com.wallet.controller;

import com.wallet.dto.AuditLogResponse;
import com.wallet.dto.TransferResponse;
import com.wallet.dto.WalletResponse;
import com.wallet.entity.AuditAction;
import com.wallet.repository.TransferRepository;
import com.wallet.repository.WalletRepository;
import com.wallet.service.AuditService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Strictly read-only audit, compliance, and oversight endpoints.
 * No create, update, or delete endpoints are exposed for audit records.
 */
@RestController
@RequestMapping("/api/audit")
@PreAuthorize("hasAnyRole('AUDITOR', 'ADMIN', 'COMPLIANCE_ANALYST')")
public class AuditController {

    private final AuditService auditService;
    private final TransferRepository transferRepository;
    private final WalletRepository walletRepository;

    public AuditController(AuditService auditService,
                           TransferRepository transferRepository,
                           WalletRepository walletRepository) {
        this.auditService = auditService;
        this.transferRepository = transferRepository;
        this.walletRepository = walletRepository;
    }

    @GetMapping("/logs")
    public ResponseEntity<Page<AuditLogResponse>> getAuditLogs(
            @RequestParam(required = false) Long actorUserId,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) String correlationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;
        PageRequest pageRequest = PageRequest.of(
                effectivePage, effectiveSize, Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        Page<AuditLogResponse> result = auditService.searchLogs(
                actorUserId, action, resourceType, resourceId, correlationId, pageRequest);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/logs/{id}")
    public ResponseEntity<AuditLogResponse> getAuditLog(@PathVariable("id") Long id) {
        return ResponseEntity.ok(auditService.getById(id));
    }

    @GetMapping("/transfers")
    public ResponseEntity<Page<TransferResponse>> getAllTransfers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;
        PageRequest pageRequest = PageRequest.of(
                effectivePage, effectiveSize, Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        return ResponseEntity.ok(transferRepository.findAll(pageRequest).map(TransferResponse::fromEntity));
    }

    @GetMapping("/wallets")
    @PreAuthorize("hasAnyRole('AUDITOR', 'ADMIN')")
    public ResponseEntity<Page<WalletResponse>> getAllWallets(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;
        PageRequest pageRequest = PageRequest.of(effectivePage, effectiveSize, Sort.by(Sort.Direction.ASC, "id"));

        return ResponseEntity.ok(walletRepository.findAll(pageRequest).map(WalletResponse::fromEntity));
    }
}
