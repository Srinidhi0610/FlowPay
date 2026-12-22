package com.wallet.entity;

/**
 * Platform roles for role-based access control (RBAC).
 */
public enum Role {
    CUSTOMER,
    ADMIN,
    COMPLIANCE_ANALYST,
    AUDITOR;

    public String getAuthority() {
        return "ROLE_" + name();
    }
}
