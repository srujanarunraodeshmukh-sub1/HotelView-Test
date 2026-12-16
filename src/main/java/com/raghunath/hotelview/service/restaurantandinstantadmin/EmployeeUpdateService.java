package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeUpdateRequest;
import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeLoginAccessRequest;
import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeResponse;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;

import com.raghunath.hotelview.mapper.restaurantandinstant.EmployeeMapper;

import com.raghunath.hotelview.policy.restaurantandinstant.EmployeeAccessPolicy;

import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRepository;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRefreshTokenRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class EmployeeUpdateService {

    private final EmployeeRepository employeeRepository;

    private final EmployeeRefreshTokenRepository
            employeeRefreshTokenRepository;

    private final EmployeeSubscriptionService
            subscriptionService;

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
    // UPDATE EMPLOYEE
    // ==========================================

    @CacheEvict(
            value = "dashboardStatsCache",
            key = "#hotelId"
    )
    public EmployeeResponse updateEmployee(
            String hotelId,
            String employeeId,
            EmployeeUpdateRequest request
    ) {

        if (request == null) {

            throw new IllegalArgumentException(
                    "Employee update details are required"
            );
        }

        try {

            return mutationGuard.execute(
                    hotelId,
                    () -> updateInternal(
                            hotelId,
                            employeeId,
                            request
                    )
            );

        } catch (DuplicateKeyException exception) {

            throw new IllegalArgumentException(
                    "Username already taken"
            );
        }
    }

    // ==========================================
    // INTERNAL UPDATE
    // ==========================================

    private EmployeeResponse updateInternal(
            String hotelId,
            String employeeId,
            EmployeeUpdateRequest request
    ) {

        Employee employee = getCurrentEmployee(
                hotelId,
                employeeId
        );

        boolean oldLoginEnabled =
                EmployeeAccessPolicy.isLoginEnabled(
                        employee
                );

        boolean oldActive = employee.isActive();

        String oldUsername = employee.getUsername();

        String oldRole = employee.getRole();

        String oldPassword = employee.getPassword();

        int oldMaxLogins = employee.getMaxLogins();

        // Update personal information

        updatePersonalDetails(employee, request);

        // Update salary information

        updateSalaryDetails(employee, request);

        // Update active status

        if (request.getActive() != null) {

            employee.setActive(
                    request.getActive()
            );
        }

        // Determine requested login status

        boolean targetLoginEnabled =
                request.getLoginEnabled() == null

                        ? oldLoginEnabled

                        : request.getLoginEnabled();

        if (targetLoginEnabled) {

            configureLoginAccess(
                    employee,
                    request,
                    hotelId,
                    oldLoginEnabled
            );

        } else {

            disableLoginAccess(employee);
        }

        // Check whether authentication changed

        boolean authenticationChanged =

                oldLoginEnabled != targetLoginEnabled

                        || oldActive != employee.isActive()

                        || !Objects.equals(
                        oldUsername,
                        employee.getUsername()
                )

                        || !Objects.equals(
                        oldRole,
                        employee.getRole()
                )

                        || !Objects.equals(
                        oldPassword,
                        employee.getPassword()
                )

                        || oldMaxLogins != employee.getMaxLogins();

        if (authenticationChanged) {

            revokeEmployeeSessions(employee);
        }

        employee.setUpdatedAt(
                LocalDateTime.now()
        );

        Employee savedEmployee =
                employeeRepository.save(employee);

        return employeeMapper.toResponse(
                savedEmployee
        );
    }

    // ==========================================
    // UPDATE PERSONAL DETAILS
    // ==========================================

    private void updatePersonalDetails(
            Employee employee,
            EmployeeUpdateRequest request
    ) {

        if (request.getName() != null) {

            if (request.getName().isBlank()) {

                throw new IllegalArgumentException(
                        "Employee name cannot be empty"
                );
            }

            employee.setName(
                    request.getName().trim()
            );
        }

        if (request.getMobile() != null) {

            employee.setMobile(
                    clean(request.getMobile())
            );
        }

        if (request.getAddress() != null) {

            employee.setAddress(
                    clean(request.getAddress())
            );
        }

        if (request.getDesignation() != null) {

            if (request.getDesignation().isBlank()) {

                throw new IllegalArgumentException(
                        "Designation cannot be empty"
                );
            }

            employee.setDesignation(
                    request.getDesignation().trim()
            );
        }

        if (request.getJoiningDate() != null) {

            employee.setJoiningDate(
                    request.getJoiningDate()
            );
        }
    }

    // ==========================================
    // UPDATE SALARY DETAILS
    // ==========================================

    private void updateSalaryDetails(
            Employee employee,
            EmployeeUpdateRequest request
    ) {

        if (request.getSalaryAmount() != null) {

            if (request.getSalaryAmount().signum() < 0) {

                throw new IllegalArgumentException(
                        "Salary cannot be negative"
                );
            }

            employee.setSalaryAmount(
                    request.getSalaryAmount()
            );
        }

        if (request.getSalaryType() != null) {

            String salaryType =
                    request.getSalaryType()
                            .trim()
                            .toUpperCase(Locale.ROOT);

            if (!SALARY_TYPES.contains(salaryType)) {

                throw new IllegalArgumentException(
                        "Invalid salary type. Allowed types: "
                                + "MONTHLY, WEEKLY, DAILY, HOURLY"
                );
            }

            employee.setSalaryType(salaryType);
        }

        if (employee.getSalaryAmount() != null
                && clean(employee.getSalaryType()) == null) {

            throw new IllegalArgumentException(
                    "Salary type is required"
            );
        }
    }

    // ==========================================
    // CONFIGURE LOGIN ACCESS
    // ==========================================

    private void configureLoginAccess(
            Employee employee,
            EmployeeUpdateRequest request,
            String hotelId,
            boolean oldLoginEnabled
    ) {

        String username =
                request.getUsername() != null

                        ? clean(request.getUsername())

                        : employee.getUsername();

        String requestedRole =
                request.getRole() != null

                        ? request.getRole()

                        : employee.getRole();

        String role =
                subscriptionService.normalizeRole(
                        requestedRole
                );

        if (clean(username) == null) {

            throw new IllegalArgumentException(
                    "Username is required for login access"
            );
        }

        if (employeeRepository.existsByUsernameAndIdNot(
                username,
                employee.getId()
        )) {

            throw new IllegalArgumentException(
                    "Username already taken"
            );
        }

        // Validate subscription only when enabling
        // login access or changing authentication role.

        boolean roleChanged =
                employee.getRole() == null

                        || !employee.getRole()
                        .trim()
                        .equalsIgnoreCase(role);

        if (!oldLoginEnabled || roleChanged) {

            subscriptionService
                    .validateExistingEmployeeLoginAccess(
                            hotelId,
                            employee.getId(),
                            role
                    );
        }

        // Require a new password when enabling login

        if (!oldLoginEnabled
                && clean(request.getPassword()) == null) {

            throw new IllegalArgumentException(
                    "Password is required to enable login"
            );
        }

        if (request.getPassword() != null
                && !request.getPassword().isEmpty()) {

            validatePassword(
                    request.getPassword()
            );

            employee.setPassword(
                    passwordEncoder.encode(
                            request.getPassword()
                    )
            );
        }

        if (clean(employee.getPassword()) == null) {

            throw new IllegalArgumentException(
                    "Password is required for login access"
            );
        }

        int maxLogins =
                request.getMaxLogins() != null

                        ? request.getMaxLogins()

                        : Math.max(
                        1,
                        employee.getMaxLogins()
                );

        if (maxLogins < 1) {

            throw new IllegalArgumentException(
                    "Max logins must be at least 1"
            );
        }

        employee.setLoginEnabled(true);

        employee.setUsername(username);

        employee.setRole(role);

        employee.setMaxLogins(maxLogins);
    }

    // ==========================================
    // DISABLE LOGIN ACCESS
    // ==========================================

    private void disableLoginAccess(
            Employee employee
    ) {

        employee.setLoginEnabled(false);

        employee.setUsername(null);

        employee.setPassword(null);

        employee.setRole(null);

        employee.setMaxLogins(0);
    }

    // ==========================================
    // ENABLE OR DISABLE LOGIN API
    // ==========================================

    @CacheEvict(
            value = "dashboardStatsCache",
            key = "#hotelId"
    )
    public EmployeeResponse updateLoginAccess(
            String hotelId,
            String employeeId,
            EmployeeLoginAccessRequest request
    ) {

        if (request == null
                || request.getLoginEnabled() == null) {

            throw new IllegalArgumentException(
                    "Login enabled status is required"
            );
        }

        EmployeeUpdateRequest updateRequest =
                EmployeeUpdateRequest.builder()

                        .loginEnabled(
                                request.getLoginEnabled()
                        )

                        .username(request.getUsername())

                        .password(request.getPassword())

                        .role(request.getRole())

                        .maxLogins(request.getMaxLogins())

                        .build();

        return updateEmployee(
                hotelId,
                employeeId,
                updateRequest
        );
    }

    // ==========================================
    // REVOKE EMPLOYEE SESSIONS
    // ==========================================

    private void revokeEmployeeSessions(
            Employee employee
    ) {

        Long currentVersion =
                employee.getTokenVersion();

        employee.setTokenVersion(

                currentVersion == null

                        ? 2L

                        : currentVersion + 1L
        );

        employeeRefreshTokenRepository
                .deleteByUserId(
                        employee.getId()
                );
    }

    // ==========================================
    // FETCH EMPLOYEE WITH OWNERSHIP VALIDATION
    // ==========================================

    private Employee getCurrentEmployee(
            String hotelId,
            String employeeId
    ) {

        Employee employee =
                employeeRepository.findByIdAndHotelId(
                                employeeId,
                                hotelId
                        )

                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Employee not found"
                                )
                        );

        if (employee.isArchived()) {

            throw new IllegalArgumentException(
                    "Archived employee must be restored "
                            + "before updating"
            );
        }

        return employee;
    }

    // ==========================================
    // VALIDATE PASSWORD
    // ==========================================

    private void validatePassword(String password) {

        if (password == null || password.isBlank()) {

            throw new IllegalArgumentException(
                    "Password cannot be empty"
            );
        }

        if (password.getBytes(
                StandardCharsets.UTF_8
        ).length > 72) {

            throw new IllegalArgumentException(
                    "Password must not exceed 72 bytes"
            );
        }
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