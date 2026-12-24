package com.wallet.controller;

import com.wallet.exception.CurrencyMismatchException;
import com.wallet.exception.InsufficientBalanceException;
import com.wallet.entity.AuditAction;
import com.wallet.service.AuditService;
import com.wallet.dto.ReversalRequest;
import com.wallet.dto.TransferRequest;
import com.wallet.dto.TransferResponse;
import com.wallet.dto.TransferStatusHistoryResponse;
import com.wallet.exception.InvalidCredentialsException;
import com.wallet.security.UserPrincipal;
import com.wallet.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;
    private final AuditService auditService;

    public TransferController(TransferService transferService, AuditService auditService) {
        this.transferService = transferService;
        this.auditService = auditService;
    }

    @PostMapping
    public ResponseEntity<TransferResponse> createTransfer(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody TransferRequest request) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        try {
            return ResponseEntity.ok(transferService.transfer(principal.getId(), request));
        } catch (InsufficientBalanceException | CurrencyMismatchException ex) {
            // The transfer has rolled back; keep a record so the repeated-failures fraud rule can see it
            auditService.recordInNewTransaction(principal.getId(), AuditAction.TRANSFER_FAILED, "WALLET",
                    String.valueOf(request.senderWalletId()), "FAILURE", null, null, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransferResponse> getTransfer(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") Long id) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        TransferResponse response = transferService.getTransferById(principal.getId(), id);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<Page<TransferResponse>> getTransfers(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;

        PageRequest pageRequest = PageRequest.of(
                effectivePage,
                effectiveSize,
                Sort.by(Sort.Direction.DESC, "createdAt", "id")
        );

        Page<TransferResponse> response = transferService.getUserTransfers(principal.getId(), pageRequest);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasAnyRole('ADMIN', 'COMPLIANCE_ANALYST')")
    public ResponseEntity<TransferResponse> reverseTransfer(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") Long id,
            @Valid @RequestBody ReversalRequest request) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        TransferResponse response = transferService.reverseTransfer(principal.getId(), id, request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}/history")
    public ResponseEntity<List<TransferStatusHistoryResponse>> getTransferHistory(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") Long id) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        return ResponseEntity.ok(transferService.getTransferHistory(principal.getId(), principal.getRole(), id));
    }
}
