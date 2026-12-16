package com.raghunath.hotelview.policy.restaurantandinstant;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmployeeAccessPolicyTest {

    // ==========================================
    // EXISTING EMPLOYEE
    // ==========================================

    @Test
    void legacyEmployeeShouldHaveLoginAccess() {

        Employee employee = Employee.builder()

                .name("Existing Captain")

                .username("captain123")

                .password("exampleStoredPasswordHash")

                .role("WAITER")

                .isActive(true)

                .loginEnabled(null)

                .build();

        assertTrue(
                EmployeeAccessPolicy.isLoginEnabled(
                        employee
                )
        );

        assertTrue(
                EmployeeAccessPolicy.canAuthenticate(
                        employee
                )
        );

        assertTrue(
                EmployeeAccessPolicy.consumesLoginSlot(
                        employee
                )
        );
    }

    // ==========================================
    // NEW NON-LOGIN EMPLOYEE
    // ==========================================

    @Test
    void nonLoginEmployeeShouldNotConsumeSlot() {

        Employee employee = Employee.builder()

                .name("Cleaner")

                .designation("Cleaner")

                .loginEnabled(false)

                .isActive(true)

                .build();

        assertFalse(
                EmployeeAccessPolicy.isLoginEnabled(
                        employee
                )
        );

        assertFalse(
                EmployeeAccessPolicy.canAuthenticate(
                        employee
                )
        );

        assertFalse(
                EmployeeAccessPolicy.consumesLoginSlot(
                        employee
                )
        );
    }

    // ==========================================
    // NEW LOGIN EMPLOYEE
    // ==========================================

    @Test
    void newLoginEmployeeShouldConsumeSlot() {

        Employee employee = Employee.builder()

                .name("Chef")

                .username("chef123")

                .password("exampleStoredPasswordHash")

                .role("CHEF")

                .loginEnabled(true)

                .isActive(true)

                .build();

        assertTrue(
                EmployeeAccessPolicy.isLoginEnabled(
                        employee
                )
        );

        assertTrue(
                EmployeeAccessPolicy.canAuthenticate(
                        employee
                )
        );

        assertTrue(
                EmployeeAccessPolicy.consumesLoginSlot(
                        employee
                )
        );
    }

    // ==========================================
    // INACTIVE LOGIN EMPLOYEE
    // ==========================================

    @Test
    void inactiveEmployeeShouldNotAuthenticate() {

        Employee employee = Employee.builder()

                .username("waiter123")

                .password("exampleStoredPasswordHash")

                .role("WAITER")

                .loginEnabled(true)

                .isActive(false)

                .build();

        assertFalse(
                EmployeeAccessPolicy.canAuthenticate(
                        employee
                )
        );

        assertTrue(
                EmployeeAccessPolicy.consumesLoginSlot(
                        employee
                )
        );
    }

    // ==========================================
    // ARCHIVED EMPLOYEE
    // ==========================================

    @Test
    void archivedEmployeeShouldNotConsumeSlot() {

        Employee employee = Employee.builder()

                .username("oldemployee")

                .password("exampleStoredPasswordHash")

                .role("WAITER")

                .loginEnabled(true)

                .archived(true)

                .build();

        assertFalse(
                EmployeeAccessPolicy.canAuthenticate(
                        employee
                )
        );

        assertFalse(
                EmployeeAccessPolicy.consumesLoginSlot(
                        employee
                )
        );
    }

    // ==========================================
    // DISABLED LOGIN ACCESS
    // ==========================================

    @Test
    void explicitFalseShouldOverrideCredentials() {

        Employee employee = Employee.builder()

                .username("disabledemployee")

                .password("exampleStoredPasswordHash")

                .role("CHEF")

                .loginEnabled(false)

                .build();

        assertFalse(
                EmployeeAccessPolicy.isLoginEnabled(
                        employee
                )
        );

        assertFalse(
                EmployeeAccessPolicy.canAuthenticate(
                        employee
                )
        );
    }

    // ==========================================
    // INVALID ROLE
    // ==========================================

    @Test
    void unsupportedRoleShouldBeRejected() {

        assertThrows(
                IllegalArgumentException.class,
                () -> EmployeeAccessPolicy
                        .normalizeRole("ADMIN")
        );
    }

    // ==========================================
    // ROLE NORMALIZATION
    // ==========================================

    @Test
    void legacyLowercaseRoleShouldBeSupported() {

        assertEquals(
                "WAITER",
                EmployeeAccessPolicy.normalizeRole(
                        " waiter "
                )
        );
    }
}