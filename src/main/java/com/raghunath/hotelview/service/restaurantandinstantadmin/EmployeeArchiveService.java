package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeResponse;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;

import com.raghunath.hotelview.mapper.restaurantandinstant.EmployeeMapper;

import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRepository;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRefreshTokenRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class EmployeeArchiveService {

    private final EmployeeRepository employeeRepository;

    private final EmployeeRefreshTokenRepository
            employeeRefreshTokenRepository;

    private final EmployeeMutationGuard mutationGuard;

    private final EmployeeMapper employeeMapper;

    // ==========================================
    // ARCHIVE EMPLOYEE
    // ==========================================

    @CacheEvict(
            value = "dashboardStatsCache",
            key = "#hotelId"
    )
    public EmployeeResponse archiveEmployee(
            String hotelId,
            String employeeId
    ) {

        return mutationGuard.execute(

                hotelId,

                () -> archiveInternal(
                        hotelId,
                        employeeId
                )
        );
    }

    // ==========================================
    // INTERNAL ARCHIVE
    // ==========================================

    private EmployeeResponse archiveInternal(
            String hotelId,
            String employeeId
    ) {

        Employee employee = getEmployee(
                hotelId,
                employeeId
        );

        // Already archived

        if (employee.isArchived()) {

            return employeeMapper.toResponse(
                    employee
            );
        }

        LocalDateTime now = LocalDateTime.now();

        // Preserve employee designation for legacy
        // login employees before removing role.

        if (employee.getDesignation() == null
                && employee.getRole() != null) {

            employee.setDesignation(

                    "WAITER".equalsIgnoreCase(
                            employee.getRole().trim()
                    )

                            ? "Captain"

                            : employee.getRole()
            );
        }

        // Archive employee

        employee.setArchived(true);

        employee.setArchivedAt(now);

        employee.setActive(false);

        // Disable login and release subscription slot

        employee.setLoginEnabled(false);

        employee.setUsername(null);

        employee.setPassword(null);

        employee.setRole(null);

        employee.setMaxLogins(0);

        // Invalidate authentication version

        incrementTokenVersion(employee);

        // Delete all refresh tokens

        employeeRefreshTokenRepository
                .deleteByUserId(
                        employee.getId()
                );

        employee.setUpdatedAt(now);

        Employee savedEmployee =
                employeeRepository.save(employee);

        return employeeMapper.toResponse(
                savedEmployee
        );
    }

    // ==========================================
    // RESTORE EMPLOYEE
    // ==========================================

    @CacheEvict(
            value = "dashboardStatsCache",
            key = "#hotelId"
    )
    public EmployeeResponse restoreEmployee(
            String hotelId,
            String employeeId
    ) {

        return mutationGuard.execute(

                hotelId,

                () -> restoreInternal(
                        hotelId,
                        employeeId
                )
        );
    }

    // ==========================================
    // INTERNAL RESTORE
    // ==========================================

    private EmployeeResponse restoreInternal(
            String hotelId,
            String employeeId
    ) {

        Employee employee = getEmployee(
                hotelId,
                employeeId
        );

        // Already restored

        if (!employee.isArchived()) {

            return employeeMapper.toResponse(
                    employee
            );
        }

        employee.setArchived(false);

        employee.setArchivedAt(null);

        employee.setActive(true);

        // Restore as non-login employee.
        // Admin can enable login separately.

        employee.setLoginEnabled(false);

        employee.setUsername(null);

        employee.setPassword(null);

        employee.setRole(null);

        employee.setMaxLogins(0);

        incrementTokenVersion(employee);

        employeeRefreshTokenRepository
                .deleteByUserId(
                        employee.getId()
                );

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
    // FETCH EMPLOYEE
    // ==========================================

    private Employee getEmployee(
            String hotelId,
            String employeeId
    ) {

        return employeeRepository
                .findByIdAndHotelId(
                        employeeId,
                        hotelId
                )

                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Employee not found"
                        )
                );
    }

    // ==========================================
    // INCREMENT TOKEN VERSION
    // ==========================================

    private void incrementTokenVersion(
            Employee employee
    ) {

        Long currentVersion =
                employee.getTokenVersion();

        employee.setTokenVersion(

                currentVersion == null

                        ? 2L

                        : currentVersion + 1L
        );
    }
}