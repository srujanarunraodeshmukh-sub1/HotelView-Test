package com.raghunath.hotelview.mapper.restaurantandinstant;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeResponse;
import com.raghunath.hotelview.entity.restaurantandinstant.Employee;
import com.raghunath.hotelview.policy.restaurantandinstant.EmployeeAccessPolicy;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class EmployeeMapper {

    // ==========================================
    // CONVERT SINGLE EMPLOYEE
    // ==========================================

    public EmployeeResponse toResponse(
            Employee employee
    ) {

        if (employee == null) {
            return null;
        }

        boolean loginEnabled =
                EmployeeAccessPolicy.isLoginEnabled(
                        employee
                );

        return EmployeeResponse.builder()

                .id(employee.getId())

                .hotelId(employee.getHotelId())

                .name(employee.getName())

                .mobile(employee.getMobile())

                .address(employee.getAddress())

                .designation(employee.getDesignation())

                .joiningDate(employee.getJoiningDate())

                .active(
                        employee.isActive()
                                && !employee.isArchived()
                )

                .archived(employee.isArchived())

                .loginEnabled(loginEnabled)

                .username(
                        loginEnabled
                                ? employee.getUsername()
                                : null
                )

                .role(
                        loginEnabled
                                ? employee.getRole()
                                : null
                )

                .maxLogins(
                        loginEnabled
                                ? Math.max(
                                1,
                                employee.getMaxLogins()
                        )
                                : 0
                )

                .salaryAmount(employee.getSalaryAmount())

                .salaryType(employee.getSalaryType())

                .createdAt(employee.getCreatedAt())

                .updatedAt(employee.getUpdatedAt())

                .archivedAt(employee.getArchivedAt())

                .build();
    }

    // ==========================================
    // CONVERT EMPLOYEE LIST
    // ==========================================

    public List<EmployeeResponse> toResponseList(
            List<Employee> employees
    ) {

        if (employees == null) {
            return List.of();
        }

        return employees.stream()

                .map(this::toResponse)

                .toList();
    }
}