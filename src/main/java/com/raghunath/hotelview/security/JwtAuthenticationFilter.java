package com.raghunath.hotelview.security;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;
import com.raghunath.hotelview.policy.restaurantandinstant.EmployeeAccessPolicy;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRefreshTokenRepository;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final CacheManager cacheManager;
    private final EmployeeRepository employeeRepository;

    // 🌟 Roles that carry no hotelId and skip the staff single-session-kill check
    private static final Set<String> NON_STAFF_ROLES = Set.of("CUSTOMER", "DELIVERY_BOY");

    private static final Set<String> EMPLOYEE_ROLES = Set.of("WAITER", "CHEF");

    @Override
    protected boolean shouldNotFilter(
            HttpServletRequest request
    ) throws ServletException {

        String path = request.getServletPath();

        return path.equals("/api/v1/user/auth/login")

                || path.equals("/api/v1/delivery/auth/login")

                || path.startsWith("/api/v1/info/")

                || path.startsWith("/api/v1/admin/login")

                || path.startsWith("/api/v1/admin/register")

                || path.equals("/api/v1/employees/login")

                || path.equals("/api/v1/employees/refresh-token")

                || path.startsWith("/actuator/health");
    }

    private boolean isValidEmployeeAccessToken(
            String token,
            String employeeId,
            String hotelId,
            String role
    ) {

        if (employeeId == null
                || employeeId.isBlank()
                || hotelId == null
                || hotelId.isBlank()) {

            return false;
        }

        // Only access tokens are accepted.
        // Refresh tokens cannot authenticate protected APIs.

        String tokenType =
                jwtUtil.extractTokenType(token);

        if (!"ACCESS".equals(tokenType)) {

            return false;
        }

        // Verify employee belongs to the same hotel.

        Employee employee =
                employeeRepository.findByIdAndHotelId(
                        employeeId,
                        hotelId
                ).orElse(null);

        // Verify active, archived and login-enabled status.

        if (!EmployeeAccessPolicy.canAuthenticate(employee)) {

            return false;
        }

        // Verify employee authentication role.

        String currentRole =
                EmployeeAccessPolicy.normalizeRole(
                        employee.getRole()
                );

        if (!Objects.equals(currentRole, role)) {

            return false;
        }

        // Verify token version.

        long currentVersion =
                employee.getTokenVersion() == null

                        ? 1L

                        : employee.getTokenVersion();

        long tokenVersion =
                jwtUtil.extractTokenVersion(token);

        return currentVersion == tokenVersion;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String authHeader =
                request.getHeader("Authorization");

        // No bearer token.
        // Let Spring Security handle endpoint authorization.

        if (authHeader == null
                || !authHeader.startsWith("Bearer ")) {

            filterChain.doFilter(request, response);

            return;
        }

        String token =
                authHeader.substring(7).trim();

        // Validate JWT signature and expiration.

        if (token.isBlank()
                || !jwtUtil.validateToken(token)) {

            sendUnauthorized(
                    response,
                    "INVALID_TOKEN",
                    "Invalid or expired access token"
            );

            return;
        }

        String role;
        String tokenType;
        String subjectId;

        try {

            role = jwtUtil.extractRole(token);

            tokenType = jwtUtil.extractTokenType(token);

            subjectId = jwtUtil.extractUserId(token);

        } catch (RuntimeException exception) {

            sendUnauthorized(
                    response,
                    "INVALID_TOKEN",
                    "Invalid token claims"
            );

            return;
        }

        if (role == null
                || role.isBlank()
                || subjectId == null
                || subjectId.isBlank()) {

            sendUnauthorized(
                    response,
                    "INVALID_TOKEN",
                    "Invalid authentication identity"
            );

            return;
        }

        role = role.trim().toUpperCase(Locale.ROOT);

        // ==========================================
        // REJECT REFRESH TOKEN AS ACCESS TOKEN
        // ==========================================

        if ("REFRESH".equals(tokenType)) {

            sendUnauthorized(
                    response,
                    "INVALID_TOKEN_TYPE",
                    "Refresh token cannot be used as an access token"
            );

            return;
        }

        // ==========================================
        // CUSTOMER AND DELIVERY BOY AUTHENTICATION
        // ==========================================

        if (NON_STAFF_ROLES.contains(role)) {

            List<GrantedAuthority> authorities =
                    new ArrayList<>();

            authorities.add(
                    new SimpleGrantedAuthority(
                            "ROLE_" + role
                    )
            );

            setAuthentication(
                    subjectId,
                    authorities,
                    request
            );

            filterChain.doFilter(request, response);

            return;
        }

        // ==========================================
        // ADMIN AND EMPLOYEE AUTHENTICATION
        // ==========================================

        String hotelId;
        String userType;

        try {

            hotelId = jwtUtil.extractHotelId(token);

            userType = jwtUtil.extractUserType(token);

        } catch (RuntimeException exception) {

            sendUnauthorized(
                    response,
                    "INVALID_TOKEN",
                    "Invalid hotel authentication claims"
            );

            return;
        }

        if (hotelId == null || hotelId.isBlank()) {

            sendUnauthorized(
                    response,
                    "INVALID_HOTEL",
                    "Hotel identity is missing"
            );

            return;
        }

        // ==========================================
        // EMPLOYEE-SPECIFIC VALIDATION
        // ==========================================

        if (EMPLOYEE_ROLES.contains(role)) {

            if (!isValidEmployeeAccessToken(
                    token,
                    subjectId,
                    hotelId,
                    role
            )) {

                sendUnauthorized(
                        response,
                        "EMPLOYEE_SESSION_EXPIRED",
                        "Employee session expired or login access disabled"
                );

                return;
            }
        }

        // ==========================================
        // EXISTING HOTEL SESSION VALIDATION
        // ==========================================

        Cache activeSessionsCache =
                cacheManager.getCache(
                        "activeSessionsCache"
                );

        Boolean isSessionActive = null;

        if (activeSessionsCache != null) {

            isSessionActive =
                    activeSessionsCache.get(
                            hotelId,
                            Boolean.class
                    );
        }

        if (Boolean.FALSE.equals(isSessionActive)) {

            sendUnauthorized(
                    response,
                    "SESSION_EXPIRED",
                    "Your session was terminated by another device."
            );

            return;
        }

        // ==========================================
        // BUILD AUTHORITIES
        // ==========================================

        List<GrantedAuthority> authorities =
                new ArrayList<>();

        authorities.add(
                new SimpleGrantedAuthority(
                        "ROLE_" + role
                )
        );

        if (userType != null && !userType.isBlank()) {

            authorities.add(
                    new SimpleGrantedAuthority(

                            "USERTYPE_"
                                    + userType.trim()
                                    .toUpperCase(Locale.ROOT)
                    )
            );
        }

        // IMPORTANT:
        // Preserve hotelId as authentication principal.
        // Existing restaurant APIs depend on this.

        setAuthentication(
                hotelId,
                authorities,
                request
        );

        filterChain.doFilter(request, response);
    }

    private void setAuthentication(
            String principal,
            List<GrantedAuthority> authorities,
            HttpServletRequest request
    ) {

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        authorities
                );

        authentication.setDetails(
                new WebAuthenticationDetailsSource()
                        .buildDetails(request)
        );

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }

    // ==========================================
    // SEND UNAUTHORIZED RESPONSE
    // ==========================================

    private void sendUnauthorized(
            HttpServletResponse response,
            String error,
            String message
    ) throws IOException {

        SecurityContextHolder.clearContext();

        response.setStatus(
                HttpServletResponse.SC_UNAUTHORIZED
        );

        response.setContentType("application/json");

        response.setCharacterEncoding("UTF-8");

        response.getWriter().write(
                "{\"error\":\"" + error
                        + "\",\"message\":\""
                        + message + "\"}"
        );
    }
}