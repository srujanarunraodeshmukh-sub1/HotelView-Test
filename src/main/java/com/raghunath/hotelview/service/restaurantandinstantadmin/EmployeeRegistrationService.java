package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeRegistrationRequest;
import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeResponse;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;

import com.raghunath.hotelview.mapper.restaurantandinstant.EmployeeMapper;

import com.raghunath.hotelview.repository.restaurantandinstant.AdminRepository;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class EmployeeRegistrationService {

    private final EmployeeRepository employeeRepository;

    private final AdminRepository adminRepository;

    private final EmployeeSubscriptionService subscriptionService;

    private final EmployeeMutationGuard mutationGuard;

    private final EmployeeMapper employeeMapper;

    private final PasswordEncoder passwordEncoder;

    private static final Set<String> SALARY_TYPES =
            Set.of(
                    "MONTHLY",
                    "WEEKLY",
                    "DAILY",
                    "HOURLY"
            );

    // ==========================================
    // REGISTER EMPLOYEE
    // ==========================================

    @CacheEvict(
            value = "dashboardStatsCache",
            key = "#hotelId"
    )
    public EmployeeResponse registerEmployee(
            EmployeeRegistrationRequest request,
            String hotelId
    ) {

        validateRequest(request);

        boolean loginEnabled =
                resolveLoginEnabled(request);

        String encodedPassword = null;

        if (loginEnabled) {

            validateLoginDetails(request);

            encodedPassword = passwordEncoder.encode(
                    request.getPassword()
            );
        }

        final String passwordHash = encodedPassword;

        try {

            return mutationGuard.execute(
                    hotelId,
                    () -> registerInternal(
                            request,
                            hotelId,
                            loginEnabled,
                            passwordHash
                    )
            );

        } catch (DuplicateKeyException exception) {

            throw new IllegalArgumentException(
                    "Username already taken"
            );
        }
    }

    // ==========================================
    // INTERNAL REGISTRATION
    // ==========================================

    private EmployeeResponse registerInternal(
            EmployeeRegistrationRequest request,
            String hotelId,
            boolean loginEnabled,
            String passwordHash
    ) {

        adminRepository.findByHotelId(hotelId)

                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Admin profile not found"
                        )
                );

        LocalDateTime now = LocalDateTime.now();

        Employee employee = Employee.builder()

                .hotelId(hotelId)

                .name(request.getName().trim())

                .mobile(clean(request.getMobile()))

                .address(clean(request.getAddress()))

                .designation(
                        clean(request.getDesignation())
                )

                .joiningDate(request.getJoiningDate())

                .salaryAmount(request.getSalaryAmount())

                .salaryType(
                        normalizeSalaryType(
                                request.getSalaryType()
                        )
                )

                .isActive(true)

                .archived(false)

                .loginEnabled(loginEnabled)

                .tokenVersion(1L)

                .createdAt(now)

                .updatedAt(now)

                .build();

        if (loginEnabled) {

            configureLoginEmployee(
                    employee,
                    request,
                    hotelId,
                    passwordHash
            );

        } else {

            configureNonLoginEmployee(employee);
        }

        Employee savedEmployee =
                employeeRepository.save(employee);

        return employeeMapper.toResponse(savedEmployee);
    }

    // ==========================================
    // CONFIGURE LOGIN EMPLOYEE
    // ==========================================

    private void configureLoginEmployee(
            Employee employee,
            EmployeeRegistrationRequest request,
            String hotelId,
            String passwordHash
    ) {

        String username =
                request.getUsername().trim();

        String role = subscriptionService.normalizeRole(
                request.getRole()
        );

        if (employeeRepository.existsByUsername(username)) {

            throw new IllegalArgumentException(
                    "Username already taken"
            );
        }

        subscriptionService.validateNewLoginEmployee(
                hotelId,
                role
        );

        employee.setUsername(username);

        employee.setPassword(passwordHash);

        employee.setRole(role);

        employee.setMaxLogins(
                request.getMaxLogins() == null
                        ? 1
                        : request.getMaxLogins()
        );

        if (employee.getDesignation() == null) {

            employee.setDesignation(
                    "WAITER".equals(role)
                            ? "Captain"
                            : "Chef"
            );
        }
    }

    // ==========================================
    // CONFIGURE NON-LOGIN EMPLOYEE
    // ==========================================

    private void configureNonLoginEmployee(
            Employee employee
    ) {

        employee.setLoginEnabled(false);

        employee.setUsername(null);

        employee.setPassword(null);

        employee.setRole(null);

        employee.setMaxLogins(0);
    }

    // ==========================================
    // RESOLVE LOGIN ACCESS
    // Supports existing frontend requests
    // ==========================================

    private boolean resolveLoginEnabled(
            EmployeeRegistrationRequest request
    ) {

        if (request.getLoginEnabled() != null) {

            return request.getLoginEnabled();
        }

        // Legacy frontend sends credentials without
        // the loginEnabled field.

        return clean(request.getUsername()) != null
                || clean(request.getPassword()) != null
                || clean(request.getRole()) != null;
    }

    // ==========================================
    // VALIDATE EMPLOYEE DETAILS
    // ==========================================

    private void validateRequest(
            EmployeeRegistrationRequest request
    ) {

        if (request == null) {

            throw new IllegalArgumentException(
                    "Employee details are required"
            );
        }

        if (clean(request.getName()) == null) {

            throw new IllegalArgumentException(
                    "Employee name is required"
            );
        }

        if (!resolveLoginEnabled(request)) {

            if (clean(request.getDesignation()) == null) {

                throw new IllegalArgumentException(
                        "Designation is required for non-login employees"
                );
            }
        }

        if (request.getSalaryAmount() != null
                && request.getSalaryAmount().signum() < 0) {

            throw new IllegalArgumentException(
                    "Salary cannot be negative"
            );
        }

        if (request.getSalaryAmount() != null
                && clean(request.getSalaryType()) == null) {

            throw new IllegalArgumentException(
                    "Salary type is required when salary is provided"
            );
        }

        normalizeSalaryType(request.getSalaryType());
    }

    // ==========================================
    // VALIDATE LOGIN DETAILS
    // ==========================================

    private void validateLoginDetails(
            EmployeeRegistrationRequest request
    ) {

        if (clean(request.getUsername()) == null) {

            throw new IllegalArgumentException(
                    "Username is required"
            );
        }

        if (clean(request.getPassword()) == null) {

            throw new IllegalArgumentException(
                    "Password is required"
            );
        }

        if (request.getPassword().getBytes(
                StandardCharsets.UTF_8
        ).length > 72) {

            throw new IllegalArgumentException(
                    "Password must not exceed 72 bytes"
            );
        }

        subscriptionService.normalizeRole(
                request.getRole()
        );

        if (request.getMaxLogins() != null
                && request.getMaxLogins() < 1) {

            throw new IllegalArgumentException(
                    "Max logins must be at least 1"
            );
        }
    }

    // ==========================================
    // NORMALIZE SALARY TYPE
    // ==========================================

    private String normalizeSalaryType(
            String salaryType
    ) {

        if (clean(salaryType) == null) {

            return null;
        }

        String normalized = salaryType.trim()

                .toUpperCase(Locale.ROOT);

        if (!SALARY_TYPES.contains(normalized)) {

            throw new IllegalArgumentException(
                    "Invalid salary type. Allowed types: "
                            + "MONTHLY, WEEKLY, DAILY, HOURLY"
            );
        }

        return normalized;
    }

    // ==========================================
    // CLEAN OPTIONAL STRINGS
    // ==========================================

    private String clean(String value) {

        return value == null || value.isBlank()
                ? null
                : value.trim();
    }
}