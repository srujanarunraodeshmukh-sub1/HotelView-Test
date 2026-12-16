package com.raghunath.hotelview.controller.restaurantandinstantadmin;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;
import com.raghunath.hotelview.security.UserTypeAccessGuard;
import com.raghunath.hotelview.dto.restaurantandinstant.*;
import com.raghunath.hotelview.service.restaurantandinstantadmin.EmployeeService;
import com.raghunath.hotelview.security.JwtUtil;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeExpensePageResponse;

import org.springframework.format.annotation.DateTimeFormat;

import org.springframework.security.core.Authentication;

import org.springframework.security.access.prepost.PreAuthorize;

import java.time.LocalDate;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/employees")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;

    private final UserTypeAccessGuard userTypeAccessGuard;

    private final JwtUtil jwtUtil;

    // ==========================================
    // REGISTER EMPLOYEE
    // ==========================================

    @PostMapping("/register")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> registerEmployee(
            @Valid @RequestBody
            EmployeeRegistrationRequest request,
            Authentication authentication
    ) {

        enforceUserType();

        EmployeeResponse employee =
                employeeService.registerEmployee(
                        request,
                        authentication.getName()
                );

        return ResponseEntity.ok(
                "Employee " + employee.getName()
                        + " registered successfully"
        );
    }

    // ==========================================
    // GET EMPLOYEE LIST
    // ==========================================

    @GetMapping("/list")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getEmployees(
            Authentication authentication
    ) {

        enforceUserType();

        return ResponseEntity.ok(
                employeeService.getEmployees(
                        authentication.getName()
                )
        );
    }

    // ==========================================
    // GET EMPLOYEE DETAILS
    // ==========================================

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getEmployeeById(
            @PathVariable String id,
            Authentication authentication
    ) {

        enforceUserType();

        return ResponseEntity.ok(
                employeeService.getEmployeeById(
                        authentication.getName(),
                        id
                )
        );
    }

    // ==========================================
    // UPDATE EMPLOYEE
    // ==========================================

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> updateEmployee(
            @PathVariable String id,
            @Valid @RequestBody
            EmployeeUpdateRequest request,
            Authentication authentication
    ) {

        enforceUserType();

        return ResponseEntity.ok(
                employeeService.updateEmployee(
                        authentication.getName(),
                        id,
                        request
                )
        );
    }

    // ==========================================
    // ENABLE OR DISABLE LOGIN
    // ==========================================

    @PatchMapping("/{id}/login-access")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> updateLoginAccess(
            @PathVariable String id,
            @Valid @RequestBody
            EmployeeLoginAccessRequest request,
            Authentication authentication
    ) {

        enforceUserType();

        return ResponseEntity.ok(
                employeeService.updateLoginAccess(
                        authentication.getName(),
                        id,
                        request
                )
        );
    }

    // ==========================================
    // ARCHIVE EMPLOYEE
    // ==========================================

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> archiveEmployee(
            @PathVariable String id,
            Authentication authentication
    ) {

        enforceUserType();

        employeeService.archiveEmployee(
                authentication.getName(),
                id
        );

        return ResponseEntity.ok(
                "Employee archived successfully"
        );
    }

    // ==========================================
    // RESTORE EMPLOYEE
    // ==========================================

    @PatchMapping("/{id}/restore")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> restoreEmployee(
            @PathVariable String id,
            Authentication authentication
    ) {

        enforceUserType();

        return ResponseEntity.ok(
                employeeService.restoreEmployee(
                        authentication.getName(),
                        id
                )
        );
    }

    // ==========================================
    // GET ARCHIVED EMPLOYEES
    // ==========================================

    @GetMapping("/archived")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getArchivedEmployees(
            Authentication authentication
    ) {

        enforceUserType();

        return ResponseEntity.ok(
                employeeService.getArchivedEmployees(
                        authentication.getName()
                )
        );
    }

    // ==========================================
    // GET SUBSCRIPTION USAGE
    // ==========================================

    @GetMapping("/subscription-usage")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getSubscriptionUsage(
            Authentication authentication
    ) {

        enforceUserType();

        return ResponseEntity.ok(
                employeeService.getSubscriptionUsage(
                        authentication.getName()
                )
        );
    }

    // ==========================================
    // EMPLOYEE LOGIN
    // ==========================================

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody Map<String, String> request
    ) {

        try {

            return ResponseEntity.ok(
                    employeeService.login(
                            request.get("username"),
                            request.get("password")
                    )
            );

        } catch (IllegalArgumentException exception) {

            return ResponseEntity.status(
                    HttpStatus.UNAUTHORIZED
            ).body(
                    Map.of(
                            "message",
                            exception.getMessage()
                    )
            );
        }
    }

    // ==========================================
    // REFRESH TOKEN
    // ==========================================

    @PostMapping("/refresh-token")
    public ResponseEntity<?> refreshToken(
            @RequestBody Map<String, String> request
    ) {

        try {

            return ResponseEntity.ok(
                    employeeService.refreshEmployeeToken(
                            request.get("refreshToken")
                    )
            );

        } catch (IllegalArgumentException exception) {

            return ResponseEntity.status(
                    HttpStatus.UNAUTHORIZED
            ).body(
                    Map.of(
                            "message",
                            exception.getMessage()
                    )
            );
        }
    }

    // ==========================================
    // EMPLOYEE LOGOUT
    // ==========================================

    @PostMapping("/logout")
    @PreAuthorize("hasAnyRole('WAITER','CHEF')")
    public ResponseEntity<?> logout(
            @RequestHeader("Authorization")
            String authorization,

            @RequestBody Map<String, String> request
    ) {

        if (!authorization.startsWith("Bearer ")) {

            return ResponseEntity.status(
                    HttpStatus.UNAUTHORIZED
            ).body("Invalid authorization header");
        }

        String accessToken =
                authorization.substring(7);

        String employeeId =
                jwtUtil.extractUserId(accessToken);

        employeeService.logout(
                employeeId,
                request.get("refreshToken")
        );

        return ResponseEntity.ok(
                "Employee logged out successfully"
        );
    }

    @GetMapping("/{employeeId}/expenses")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getEmployeeExpenses(

            @PathVariable String employeeId,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(required = false)
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE
            )
            LocalDate fromDate,

            @RequestParam(required = false)
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE
            )
            LocalDate toDate,

            Authentication authentication

    ) {

        // 1. Validate restaurant/instant user

        userTypeAccessGuard.enforceUserTypeForCurrentUser(
                "RESTAURANT",
                "INSTANT"
        );

        // 2. Extract logged-in hotel ID

        String hotelId =
                authentication.getName();

        try {

            // 3. Fetch employee expense history

            EmployeeExpensePageResponse response =
                    employeeService.getEmployeeExpensesPaged(

                            hotelId,

                            employeeId,

                            page,

                            fromDate,

                            toDate
                    );

            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException exception) {

            return ResponseEntity.badRequest().body(

                    Map.of(
                            "message",
                            exception.getMessage()
                    )
            );
        }
    }

    // ==========================================
    // USER TYPE VALIDATION
    // ==========================================

    private void enforceUserType() {

        userTypeAccessGuard.enforceUserTypeForCurrentUser(
                "RESTAURANT",
                "INSTANT"
        );
    }

    // ==========================================
    // HANDLE INVALID REQUESTS
    // ==========================================

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> handleInvalidRequest(
            IllegalArgumentException exception
    ) {

        return ResponseEntity.badRequest().body(
                Map.of(
                        "message",
                        exception.getMessage()
                )
        );
    }
}