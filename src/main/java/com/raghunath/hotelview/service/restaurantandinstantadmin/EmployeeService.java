package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.raghunath.hotelview.dto.restaurantandinstant.*;
import com.raghunath.hotelview.entity.restaurantandinstant.Admin;
import com.raghunath.hotelview.entity.restaurantandinstant.Employee;
import com.raghunath.hotelview.entity.restaurantandinstant.EmployeeRefreshToken;

import com.raghunath.hotelview.policy.restaurantandinstant.EmployeeAccessPolicy;

import com.raghunath.hotelview.repository.restaurantandinstant.AdminRepository;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRepository;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRefreshTokenRepository;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeExpensePageResponse;

import java.time.LocalDate;

import com.raghunath.hotelview.security.JwtUtil;

import lombok.RequiredArgsConstructor;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class EmployeeService {

    private final EmployeeRepository employeeRepository;

    private final AdminRepository adminRepository;

    private final EmployeeRefreshTokenRepository
            employeeRefreshTokenRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtUtil jwtUtil;

    private final EmployeeMutationGuard mutationGuard;

    private final EmployeeRegistrationService registrationService;

    private final EmployeeQueryService queryService;

    private final EmployeeUpdateService updateService;

    private final EmployeeArchiveService archiveService;

    private final EmployeeQueryService employeeQueryService;

    // ==========================================
    // REGISTER EMPLOYEE
    // ==========================================

    public EmployeeResponse registerEmployee(
            EmployeeRegistrationRequest request,
            String hotelId
    ) {

        return registrationService.registerEmployee(
                request,
                hotelId
        );
    }

    // ==========================================
    // GET ALL EMPLOYEES
    // ==========================================

    public List<EmployeeResponse> getEmployees(
            String hotelId
    ) {

        return queryService.getEmployees(hotelId);
    }

    // ==========================================
    // GET EMPLOYEE DETAILS
    // ==========================================

    public EmployeeResponse getEmployeeById(
            String hotelId,
            String employeeId
    ) {

        return queryService.getEmployeeById(
                hotelId,
                employeeId
        );
    }

    // ==========================================
    // UPDATE EMPLOYEE
    // ==========================================

    public EmployeeResponse updateEmployee(
            String hotelId,
            String employeeId,
            EmployeeUpdateRequest request
    ) {

        return updateService.updateEmployee(
                hotelId,
                employeeId,
                request
        );
    }

    // ==========================================
    // UPDATE LOGIN ACCESS
    // ==========================================

    public EmployeeResponse updateLoginAccess(
            String hotelId,
            String employeeId,
            EmployeeLoginAccessRequest request
    ) {

        return updateService.updateLoginAccess(
                hotelId,
                employeeId,
                request
        );
    }

    public EmployeeExpensePageResponse
    getEmployeeExpensesPaged(

            String hotelId,

            String employeeId,

            int pageNumber,

            LocalDate fromDate,

            LocalDate toDate

    ) {

        return employeeQueryService
                .getEmployeeExpensesPaged(

                        hotelId,

                        employeeId,

                        pageNumber,

                        fromDate,

                        toDate
                );
    }

    // ==========================================
    // ARCHIVE EMPLOYEE
    // ==========================================

    public EmployeeResponse archiveEmployee(
            String hotelId,
            String employeeId
    ) {

        return archiveService.archiveEmployee(
                hotelId,
                employeeId
        );
    }

    // ==========================================
    // RESTORE EMPLOYEE
    // ==========================================

    public EmployeeResponse restoreEmployee(
            String hotelId,
            String employeeId
    ) {

        return archiveService.restoreEmployee(
                hotelId,
                employeeId
        );
    }

    // ==========================================
    // GET ARCHIVED EMPLOYEES
    // ==========================================

    public List<EmployeeResponse> getArchivedEmployees(
            String hotelId
    ) {

        return queryService.getArchivedEmployees(
                hotelId
        );
    }

    // ==========================================
    // GET SUBSCRIPTION USAGE
    // ==========================================

    public EmployeeSubscriptionUsageResponse
    getSubscriptionUsage(String hotelId) {

        return queryService.getSubscriptionUsage(
                hotelId
        );
    }

    // ==========================================
    // EMPLOYEE LOGIN
    // ==========================================

    public Map<String, String> login(
            String username,
            String password
    ) {

        if (username == null
                || username.isBlank()
                || password == null
                || password.isBlank()) {

            throw new IllegalArgumentException(
                    "Username and password are required"
            );
        }

        Employee employee =
                employeeRepository.findByUsername(
                        username.trim()
                ).orElseThrow(() ->
                        new IllegalArgumentException(
                                "Invalid credentials"
                        )
                );

        if (!EmployeeAccessPolicy.canAuthenticate(employee)
                || !passwordEncoder.matches(
                password,
                employee.getPassword()
        )) {

            throw new IllegalArgumentException(
                    "Invalid credentials or account disabled"
            );
        }

        return mutationGuard.execute(
                employee.getHotelId(),
                () -> loginInternal(
                        employee.getHotelId(),
                        employee.getId(),
                        username.trim(),
                        password
                )
        );
    }

    // ==========================================
    // INTERNAL LOGIN
    // ==========================================

    private Map<String, String> loginInternal(
            String hotelId,
            String employeeId,
            String username,
            String password
    ) {

        Employee employee = getAuthenticatableEmployee(
                hotelId,
                employeeId
        );

        if (!Objects.equals(
                username,
                employee.getUsername()
        ) || !passwordEncoder.matches(
                password,
                employee.getPassword()
        )) {

            throw new IllegalArgumentException(
                    "Invalid credentials"
            );
        }

        Admin admin = getAdmin(hotelId);

        List<EmployeeRefreshToken> sessions =
                employeeRefreshTokenRepository
                        .findByUserIdOrderByIdAsc(
                                employeeId
                        );

        LocalDateTime now = LocalDateTime.now();

        // Remove expired sessions

        for (EmployeeRefreshToken session : sessions) {

            if (session.getExpiryDate() == null
                    || !session.getExpiryDate().isAfter(now)) {

                employeeRefreshTokenRepository.delete(
                        session
                );
            }
        }

        List<EmployeeRefreshToken> activeSessions =
                employeeRefreshTokenRepository
                        .findByUserIdOrderByIdAsc(
                                employeeId
                        );

        int allowedLogins = Math.max(
                1,
                employee.getMaxLogins()
        );

        // Remove oldest sessions when limit is reached

        int sessionsToRemove = Math.max(
                0,
                activeSessions.size() - allowedLogins + 1
        );

        for (int i = 0; i < sessionsToRemove; i++) {

            employeeRefreshTokenRepository.delete(
                    activeSessions.get(i)
            );
        }

        String role = EmployeeAccessPolicy.normalizeRole(
                employee.getRole()
        );

        long version = getTokenVersion(employee);

        String accessToken =
                jwtUtil.generateEmployeeAccessToken(
                        employeeId,
                        hotelId,
                        role,
                        admin.getUserType(),
                        version
                );

        String refreshToken =
                jwtUtil.generateEmployeeRefreshToken(
                        employeeId,
                        hotelId,
                        role,
                        admin.getUserType(),
                        version
                );

        EmployeeRefreshToken session =
                EmployeeRefreshToken.builder()

                        .userId(employeeId)

                        .token(refreshToken)

                        .expiryDate(now.plusDays(7))

                        .version(version)

                        .build();

        employeeRefreshTokenRepository.save(session);

        return Map.of(
                "accessToken", accessToken,
                "refreshToken", refreshToken,
                "role", role,
                "name", employee.getName(),
                "employeeId", employeeId
        );
    }

    // ==========================================
    // REFRESH EMPLOYEE TOKEN
    // ==========================================

    public Map<String, String> refreshEmployeeToken(
            String refreshToken
    ) {

        if (refreshToken == null
                || refreshToken.isBlank()) {

            throw new IllegalArgumentException(
                    "Refresh token is required"
            );
        }

        String token = refreshToken.trim();

        if (!jwtUtil.validateToken(token)) {

            throw new IllegalArgumentException(
                    "Refresh token is invalid or expired"
            );
        }

        String employeeId =
                jwtUtil.extractUserId(token);

        String hotelId =
                jwtUtil.extractHotelId(token);

        return mutationGuard.execute(
                hotelId,
                () -> refreshInternal(
                        token,
                        employeeId,
                        hotelId
                )
        );
    }

    // ==========================================
    // INTERNAL TOKEN ROTATION
    // ==========================================

    private Map<String, String> refreshInternal(
            String refreshToken,
            String employeeId,
            String hotelId
    ) {

        EmployeeRefreshToken storedToken =
                employeeRefreshTokenRepository
                        .findByToken(refreshToken)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Session revoked"
                                )
                        );

        if (!Objects.equals(
                storedToken.getUserId(),
                employeeId
        )) {

            throw new IllegalArgumentException(
                    "Invalid session"
            );
        }

        if (storedToken.getExpiryDate() == null
                || !storedToken.getExpiryDate()
                .isAfter(LocalDateTime.now())) {

            throw new IllegalArgumentException(
                    "Session expired"
            );
        }

        Employee employee = getAuthenticatableEmployee(
                hotelId,
                employeeId
        );

        long currentVersion =
                getTokenVersion(employee);

        long storedVersion =
                storedToken.getVersion() == null
                        ? 1L
                        : storedToken.getVersion();

        if (storedVersion != currentVersion) {

            throw new IllegalArgumentException(
                    "Session revoked. Please login again"
            );
        }

        String tokenType =
                jwtUtil.extractTokenType(refreshToken);

        // Allow previously stored legacy refresh tokens.

        if (tokenType != null
                && !"REFRESH".equals(tokenType)) {

            throw new IllegalArgumentException(
                    "Invalid refresh token type"
            );
        }

        if (tokenType != null
                && jwtUtil.extractTokenVersion(refreshToken)
                != currentVersion) {

            throw new IllegalArgumentException(
                    "Session revoked"
            );
        }

        Admin admin = getAdmin(hotelId);

        String role = EmployeeAccessPolicy.normalizeRole(
                employee.getRole()
        );

        String newAccessToken =
                jwtUtil.generateEmployeeAccessToken(
                        employeeId,
                        hotelId,
                        role,
                        admin.getUserType(),
                        currentVersion
                );

        String newRefreshToken =
                jwtUtil.generateEmployeeRefreshToken(
                        employeeId,
                        hotelId,
                        role,
                        admin.getUserType(),
                        currentVersion
                );

        storedToken.setToken(newRefreshToken);

        storedToken.setVersion(currentVersion);

        storedToken.setExpiryDate(
                LocalDateTime.now().plusDays(7)
        );

        employeeRefreshTokenRepository.save(
                storedToken
        );

        return Map.of(
                "accessToken", newAccessToken,
                "refreshToken", newRefreshToken,
                "role", role,
                "name", employee.getName(),
                "employeeId", employeeId
        );
    }

    // ==========================================
    // LOGOUT EMPLOYEE
    // ==========================================

    public void logout(
            String employeeId,
            String refreshToken
    ) {

        if (refreshToken == null
                || refreshToken.isBlank()) {

            throw new IllegalArgumentException(
                    "Refresh token is required"
            );
        }

        Employee employee =
                employeeRepository.findById(employeeId)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Employee not found"
                                )
                        );

        mutationGuard.execute(
                employee.getHotelId(),
                () -> {

                    EmployeeRefreshToken session =
                            employeeRefreshTokenRepository
                                    .findByToken(
                                            refreshToken.trim()
                                    )
                                    .orElse(null);

                    if (session == null) {
                        return null;
                    }

                    if (!Objects.equals(
                            session.getUserId(),
                            employeeId
                    )) {

                        throw new IllegalArgumentException(
                                "Unauthorized session"
                        );
                    }

                    employeeRefreshTokenRepository.delete(
                            session
                    );

                    return null;
                }
        );
    }

    // ==========================================
    // LEGACY INTERNAL STAFF METHOD
    // ==========================================

    public List<Employee> getMyStaff(String hotelId) {

        return employeeRepository.findCurrentEmployees(
                hotelId
        );
    }

    // ==========================================
    // VALIDATE EMPLOYEE AUTHENTICATION
    // ==========================================

    private Employee getAuthenticatableEmployee(
            String hotelId,
            String employeeId
    ) {

        Employee employee =
                employeeRepository.findByIdAndHotelId(
                        employeeId,
                        hotelId
                ).orElseThrow(() ->
                        new IllegalArgumentException(
                                "Employee not found"
                        )
                );

        if (!EmployeeAccessPolicy.canAuthenticate(employee)) {

            throw new IllegalArgumentException(
                    "Employee login access is disabled"
            );
        }

        return employee;
    }

    // ==========================================
    // FETCH ADMIN
    // ==========================================

    private Admin getAdmin(String hotelId) {

        return adminRepository.findByHotelId(hotelId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Admin profile not found"
                        )
                );
    }

    // ==========================================
    // EFFECTIVE TOKEN VERSION
    // ==========================================

    private long getTokenVersion(Employee employee) {

        return employee.getTokenVersion() == null
                ? 1L
                : employee.getTokenVersion();
    }
}