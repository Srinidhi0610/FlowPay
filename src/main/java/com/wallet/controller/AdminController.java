package com.wallet.controller;

import com.wallet.dto.AdjustmentRequest;
import com.wallet.dto.TransferResponse;
import com.wallet.dto.UpdateRoleRequest;
import com.wallet.dto.UserResponse;
import com.wallet.exception.InvalidCredentialsException;
import com.wallet.security.UserPrincipal;
import com.wallet.service.AdminService;
import com.wallet.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AdminService adminService;
    private final TransferService transferService;

    public AdminController(AdminService adminService, TransferService transferService) {
        this.adminService = adminService;
        this.transferService = transferService;
    }

    @GetMapping("/users")
    public ResponseEntity<Page<UserResponse>> listUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int effectivePage = Math.max(page, 0);
        int effectiveSize = (size <= 0 || size > 100) ? 20 : size;
        PageRequest pageRequest = PageRequest.of(effectivePage, effectiveSize, Sort.by(Sort.Direction.ASC, "id"));
        return ResponseEntity.ok(adminService.listUsers(pageRequest));
    }

    @PatchMapping("/users/{id}/role")
    public ResponseEntity<UserResponse> updateUserRole(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateRoleRequest request) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        UserResponse updated = adminService.updateUserRole(principal.getId(), id, request.role());
        return ResponseEntity.ok(updated);
    }

    @PostMapping("/adjustments")
    public ResponseEntity<TransferResponse> createAdjustment(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AdjustmentRequest request) {
        if (principal == null) {
            throw new InvalidCredentialsException("Unauthenticated request");
        }
        TransferResponse response = transferService.createAdjustment(principal.getId(), request);
        return ResponseEntity.ok(response);
    }
}
