package com.wallet.controller;

import com.wallet.dto.FraudCaseResponse;
import com.wallet.dto.FraudDecisionRequest;
import com.wallet.entity.FraudReviewStatus;
import com.wallet.entity.FraudRiskLevel;
import com.wallet.exception.InvalidCredentialsException;
import com.wallet.security.UserPrincipal;
import com.wallet.service.FraudCaseService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/compliance/fraud-cases")
public class FraudCaseController {

    private final FraudCaseService fraudCaseService;

    public FraudCaseController(FraudCaseService fraudCaseService) {
        this.fraudCaseService = fraudCaseService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('COMPLIANCE_ANALYST', 'ADMIN', 'AUDITOR')")
    public ResponseEntity<Page<FraudCaseResponse>> listCases(
            @RequestParam(required = false) FraudRiskLevel riskLevel,
            @RequestParam(required = false) FraudReviewStatus reviewStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;
        PageRequest pageRequest = PageRequest.of(
                effectivePage, effectiveSize, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return ResponseEntity.ok(fraudCaseService.listCases(riskLevel, reviewStatus, pageRequest));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('COMPLIANCE_ANALYST', 'ADMIN', 'AUDITOR')")
    public ResponseEntity<FraudCaseResponse> getCase(@PathVariable("id") Long id) {
        return ResponseEntity.ok(fraudCaseService.getCaseById(id));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('COMPLIANCE_ANALYST', 'ADMIN')")
    public ResponseEntity<FraudCaseResponse> approveCase(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") Long id,
            @Valid @RequestBody FraudDecisionRequest request) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        return ResponseEntity.ok(fraudCaseService.approveCase(principal.getId(), id, request));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('COMPLIANCE_ANALYST', 'ADMIN')")
    public ResponseEntity<FraudCaseResponse> rejectCase(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") Long id,
            @Valid @RequestBody FraudDecisionRequest request) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        return ResponseEntity.ok(fraudCaseService.rejectCase(principal.getId(), id, request));
    }
}
