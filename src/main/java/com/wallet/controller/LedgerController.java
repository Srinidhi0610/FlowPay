package com.wallet.controller;

import com.wallet.dto.LedgerEntryResponse;
import com.wallet.dto.TransferLedgerResponse;
import com.wallet.dto.WalletBalanceResponse;
import com.wallet.entity.LedgerEntryType;
import com.wallet.entity.TransferType;
import com.wallet.exception.InvalidCredentialsException;
import com.wallet.security.UserPrincipal;
import com.wallet.service.LedgerService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api")
public class LedgerController {

    private final LedgerService ledgerService;

    public LedgerController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @GetMapping("/wallets/{walletId}/ledger")
    public ResponseEntity<Page<LedgerEntryResponse>> getWalletLedger(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("walletId") Long walletId,
            @RequestParam(required = false) TransferType transferType,
            @RequestParam(required = false) LedgerEntryType entryType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;
        PageRequest pageRequest = PageRequest.of(
                effectivePage, effectiveSize, Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        Page<LedgerEntryResponse> response = ledgerService.getWalletLedger(
                principal.getId(), principal.getRole(), walletId, transferType, entryType, from, to, pageRequest);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/wallets/{walletId}/ledger/balance")
    public ResponseEntity<WalletBalanceResponse> getWalletLedgerBalance(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("walletId") Long walletId) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        return ResponseEntity.ok(ledgerService.getWalletLedgerBalance(
                principal.getId(), principal.getRole(), walletId));
    }

    @GetMapping("/transfers/{transferId}/ledger")
    public ResponseEntity<TransferLedgerResponse> getTransferLedger(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("transferId") Long transferId) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        return ResponseEntity.ok(ledgerService.getTransferLedger(
                principal.getId(), principal.getRole(), transferId));
    }
}
