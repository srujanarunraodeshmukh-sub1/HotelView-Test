package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeResponse;
import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeSubscriptionUsageResponse;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;

import com.raghunath.hotelview.mapper.restaurantandinstant.EmployeeMapper;

import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EmployeeQueryService {

    private final EmployeeRepository employeeRepository;

    private final EmployeeMapper employeeMapper;

    private final EmployeeSubscriptionService subscriptionService;

    // ==========================================
    // GET ALL CURRENT EMPLOYEES
    // ==========================================

    public List<EmployeeResponse> getEmployees(
            String hotelId
    ) {

        List<Employee> employees =
                employeeRepository.findCurrentEmployees(
                        hotelId
                );

        return sortAndMap(employees);
    }

    // ==========================================
    // GET EMPLOYEE BY ID
    // ==========================================

    public EmployeeResponse getEmployeeById(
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

        return employeeMapper.toResponse(employee);
    }

    // ==========================================
    // GET ARCHIVED EMPLOYEES
    // ==========================================

    public List<EmployeeResponse> getArchivedEmployees(
            String hotelId
    ) {

        List<Employee> employees =
                employeeRepository.findArchivedEmployees(
                        hotelId
                );

        return sortAndMap(employees);
    }

    // ==========================================
    // GET SUBSCRIPTION USAGE
    // ==========================================

    public EmployeeSubscriptionUsageResponse
    getSubscriptionUsage(String hotelId) {

        return subscriptionService.getSubscriptionUsage(
                hotelId
        );
    }

    // ==========================================
    // SORT AND MAP EMPLOYEES
    // ==========================================

    private List<EmployeeResponse> sortAndMap(
            List<Employee> employees
    ) {

        return employees.stream()

                .sorted(
                        Comparator.comparing(
                                Employee::getName,
                                Comparator.nullsLast(
                                        String.CASE_INSENSITIVE_ORDER
                                )
                        )
                )

                .map(employeeMapper::toResponse)

                .toList();
    }
}