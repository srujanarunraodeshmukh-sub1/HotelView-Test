package com.raghunath.hotelview.policy.restaurantandinstant;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;

import java.util.Locale;

public final class EmployeeAccessPolicy {

    private EmployeeAccessPolicy() {
    }

    // ==========================================
    // CHECK SUPPORTED AUTHENTICATION ROLE
    // ==========================================

    public static boolean isSupportedRole(String role) {

        if (role == null || role.isBlank()) {
            return false;
        }

        String normalizedRole = role.trim()
                .toUpperCase(Locale.ROOT);

        return "WAITER".equals(normalizedRole)
                || "CHEF".equals(normalizedRole);
    }

    // ==========================================
    // CHECK STORED LOGIN CREDENTIALS
    // ==========================================

    public static boolean hasLoginCredentials(
            Employee employee
    ) {

        if (employee == null) {
            return false;
        }

        return employee.getUsername() != null
                && !employee.getUsername().isBlank()
                && employee.getPassword() != null
                && !employee.getPassword().isBlank()
                && isSupportedRole(employee.getRole());
    }

    // ==========================================
    // EFFECTIVE LOGIN STATUS
    // ==========================================

    public static boolean isLoginEnabled(
            Employee employee
    ) {

        if (employee == null || employee.isArchived()) {
            return false;
        }

        // New employee with explicitly configured access
        if (employee.getLoginEnabled() != null) {

            return Boolean.TRUE.equals(
                    employee.getLoginEnabled()
            );
        }

        // Legacy employee without loginEnabled field
        return hasLoginCredentials(employee);
    }

    // ==========================================
    // CHECK WHETHER EMPLOYEE CAN AUTHENTICATE
    // ==========================================

    public static boolean canAuthenticate(
            Employee employee
    ) {

        return employee != null
                && employee.isActive()
                && !employee.isArchived()
                && isLoginEnabled(employee)
                && hasLoginCredentials(employee);
    }

    // ==========================================
    // CHECK SUBSCRIPTION SLOT USAGE
    // ==========================================

    public static boolean consumesLoginSlot(
            Employee employee
    ) {

        return employee != null
                && !employee.isArchived()
                && isLoginEnabled(employee);
    }

    // ==========================================
    // NORMALIZE ROLE
    // ==========================================

    public static String normalizeRole(String role) {

        if (!isSupportedRole(role)) {

            throw new IllegalArgumentException(
                    "Invalid employee role. "
                            + "Allowed roles are WAITER and CHEF"
            );
        }

        return role.trim().toUpperCase(Locale.ROOT);
    }
}