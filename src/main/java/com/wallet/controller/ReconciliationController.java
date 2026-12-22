package com.wallet.controller;

import com.wallet.dto.ReconciliationDiscrepancyResponse;
import com.wallet.dto.ReconciliationRunResponse;
import com.wallet.dto.ResolveDiscrepancyRequest;
import com.wallet.entity.DiscrepancyResolutionStatus;
import com.wallet.entity.DiscrepancySeverity;
import com.wallet.entity.ReconciliationType;
import com.wallet.exception.InvalidCredentialsException;
import com.wallet.security.UserPrincipal;
import com.wallet.service.ReconciliationService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ReconciliationController {

    private final ReconciliationService reconciliationService;

    public ReconciliationController(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    // =========================================================================
    // Admin Execution & Discrepancy Resolution
    // =========================================================================

    @PostMapping("/admin/reconciliation/run")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ReconciliationRunResponse> triggerManualRun(
            @AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        return ResponseEntity.ok(reconciliationService.runReconciliation(ReconciliationType.MANUAL, principal.getId()));
    }

    @PatchMapping("/admin/reconciliation/discrepancies/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ReconciliationDiscrepancyResponse> updateDiscrepancy(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") Long id,
            @Valid @RequestBody ResolveDiscrepancyRequest request) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        return ResponseEntity.ok(reconciliationService.updateDiscrepancyStatus(principal.getId(), id, request));
    }

    // =========================================================================
    // Read-Only Reports (ADMIN, AUDITOR, COMPLIANCE_ANALYST)
    // =========================================================================

    @GetMapping("/audit/reconciliation/latest")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR', 'COMPLIANCE_ANALYST')")
    public ResponseEntity<ReconciliationRunResponse> getLatestRun() {
        return ResponseEntity.ok(reconciliationService.getLatestRun());
    }

    @GetMapping("/audit/reconciliation/runs")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR', 'COMPLIANCE_ANALYST')")
    public ResponseEntity<Page<ReconciliationRunResponse>> getRunHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;
        return ResponseEntity.ok(reconciliationService.getRunHistory(PageRequest.of(effectivePage, effectiveSize)));
    }

    @GetMapping("/audit/reconciliation/runs/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR', 'COMPLIANCE_ANALYST')")
    public ResponseEntity<ReconciliationRunResponse> getRunById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(reconciliationService.getRunById(id));
    }

    @GetMapping("/audit/reconciliation/discrepancies")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR', 'COMPLIANCE_ANALYST')")
    public ResponseEntity<Page<ReconciliationDiscrepancyResponse>> getDiscrepancies(
            @RequestParam(required = false) Long runId,
            @RequestParam(required = false) DiscrepancySeverity severity,
            @RequestParam(required = false) DiscrepancyResolutionStatus resolutionStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;
        PageRequest pageRequest = PageRequest.of(
                effectivePage, effectiveSize, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return ResponseEntity.ok(reconciliationService.getDiscrepancies(runId, severity, resolutionStatus, pageRequest));
    }

    @GetMapping("/audit/reconciliation/discrepancies/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR', 'COMPLIANCE_ANALYST')")
    public ResponseEntity<ReconciliationDiscrepancyResponse> getDiscrepancyById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(reconciliationService.getDiscrepancyById(id));
    }
}
