package com.wallet.service;

import com.wallet.dto.UserResponse;
import com.wallet.entity.AuditAction;
import com.wallet.entity.Role;
import com.wallet.entity.User;
import com.wallet.exception.UserNotFoundException;
import com.wallet.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Administrative operations restricted to ROLE_ADMIN.
 */
@Service
public class AdminService {

    private final UserRepository userRepository;
    private final AuditService auditService;

    public AdminService(UserRepository userRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> listUsers(Pageable pageable) {
        Pageable effectivePageable = (pageable != null && pageable.getSort().isSorted())
                ? pageable
                : PageRequest.of(
                        pageable != null ? pageable.getPageNumber() : 0,
                        pageable != null ? pageable.getPageSize() : 20,
                        Sort.by(Sort.Direction.ASC, "id"));

        return userRepository.findAll(effectivePageable).map(UserResponse::fromEntity);
    }

    @Transactional
    public UserResponse updateUserRole(Long actorUserId, Long targetUserId, Role newRole) {
        if (newRole == null) {
            throw new IllegalArgumentException("New role is required");
        }
        if (targetUserId == null) {
            throw new IllegalArgumentException("Target user ID is required");
        }

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new UserNotFoundException("User not found with id: " + targetUserId));

        Role previousRole = target.getRole();
        if (previousRole == Role.ADMIN && newRole != Role.ADMIN) {
            long adminCount = userRepository.countByRole(Role.ADMIN);
            if (adminCount <= 1) {
                throw new IllegalArgumentException("Cannot remove ADMIN role from the last remaining administrator");
            }
        }

        if (target.isSystemAccount()) {
            throw new IllegalArgumentException("System accounts cannot be given a role");
        }

        target.setRole(newRole);
        target.revokeTokens();
        User saved = userRepository.save(target);

        auditService.record(
                actorUserId,
                AuditAction.ROLE_CHANGED,
                "USER",
                String.valueOf(saved.getId()),
                "SUCCESS",
                Map.of("role", previousRole.name()),
                Map.of("role", newRole.name()),
                "Admin changed user role from " + previousRole + " to " + newRole
        );

        return UserResponse.fromEntity(saved);
    }
}
