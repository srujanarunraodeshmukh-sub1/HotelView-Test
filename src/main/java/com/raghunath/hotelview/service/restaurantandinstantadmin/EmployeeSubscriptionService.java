package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeSubscriptionUsageResponse;
import com.raghunath.hotelview.entity.restaurantandinstant.Admin;
import com.raghunath.hotelview.entity.restaurantandinstant.Employee;
import com.raghunath.hotelview.policy.restaurantandinstant.EmployeeAccessPolicy;
import com.raghunath.hotelview.repository.restaurantandinstant.AdminRepository;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class EmployeeSubscriptionService {

    private final EmployeeRepository employeeRepository;

    private final AdminRepository adminRepository;

    // ==========================================
    // PLAN LIMITS
    // ==========================================

    public record PlanLimits(
            int waiterLimit,
            int chefLimit
    ) {

        public int totalLoginLimit() {

            return waiterLimit + chefLimit;
        }
    }

    // ==========================================
    // FETCH ADMIN
    // ==========================================

    private Admin getAdmin(String hotelId) {

        return adminRepository.findByHotelId(hotelId)
                .orElseThrow(() ->
                        new RuntimeException(
                                "Admin not found"
                        )
                );
    }

    // ==========================================
    // NORMALIZE ROLE
    // ==========================================

    public String normalizeRole(String role) {

        return EmployeeAccessPolicy.normalizeRole(role);
    }

    // ==========================================
    // GET SUBSCRIPTION PLAN LIMITS
    // ==========================================

    public PlanLimits getPlanLimits(String planType) {

        String normalizedPlan =
                planType == null || planType.isBlank()
                        ? "FREETIER"
                        : planType.trim()
                        .replaceAll("\\s+", "")
                        .toUpperCase(Locale.ROOT);

        return switch (normalizedPlan) {

            case "FREETIER", "FREE", "STANDARD" ->
                    new PlanLimits(1, 1);

            case "PREMIUM" ->
                    new PlanLimits(2, 2);

            case "CUSTOMREQUIREMENT" ->
                    new PlanLimits(10, 10);

            default -> throw new RuntimeException(
                    "Unsupported subscription plan: "
                            + planType
            );
        };
    }

    // ==========================================
    // VALIDATE NEW LOGIN EMPLOYEE
    // ==========================================

    public void validateNewLoginEmployee(
            String hotelId,
            String role
    ) {

        validateLoginSlot(
                hotelId,
                role,
                null
        );
    }

    // ==========================================
    // VALIDATE EXISTING EMPLOYEE LOGIN ACCESS
    // ==========================================

    public void validateExistingEmployeeLoginAccess(
            String hotelId,
            String employeeId,
            String role
    ) {

        validateLoginSlot(
                hotelId,
                role,
                employeeId
        );
    }

    // ==========================================
    // CHECK EMPLOYEE ROLE
    // ==========================================

    private boolean matchesRole(
            Employee employee,
            String role
    ) {

        if (employee.getRole() == null) {
            return false;
        }

        return employee.getRole()
                .trim()
                .equalsIgnoreCase(role);
    }

    // ==========================================
    // COUNT LOGIN SLOTS
    // Supports existing and upcoming employees
    // ==========================================

    private long countLoginSlots(
            List<Employee> employees,
            String role,
            String excludedEmployeeId
    ) {

        return employees.stream()

                .filter(
                        EmployeeAccessPolicy::consumesLoginSlot
                )

                .filter(employee ->
                        matchesRole(employee, role)
                )

                .filter(employee ->
                        excludedEmployeeId == null
                                || !Objects.equals(
                                employee.getId(),
                                excludedEmployeeId
                        )
                )

                .count();
    }

    // ==========================================
    // VALIDATE LOGIN SLOT
    // ==========================================

    private void validateLoginSlot(
            String hotelId,
            String role,
            String excludedEmployeeId
    ) {

        String normalizedRole =
                normalizeRole(role);

        Admin admin = getAdmin(hotelId);

        PlanLimits limits =
                getPlanLimits(admin.getPlanType());

        int allowedLimit =
                "WAITER".equals(normalizedRole)
                        ? limits.waiterLimit()
                        : limits.chefLimit();

        List<Employee> employees =
                employeeRepository.findCurrentEmployees(
                        hotelId
                );

        long currentCount = countLoginSlots(
                employees,
                normalizedRole,
                excludedEmployeeId
        );

        if (currentCount >= allowedLimit) {

            throw new RuntimeException(
                    "Subscription limit reached. Your "
                            + getDisplayPlanName(
                            admin.getPlanType()
                    )
                            + " plan allows only "
                            + allowedLimit
                            + " login-enabled "
                            + normalizedRole
                            + " employee(s)."
            );
        }
    }

    // ==========================================
    // GET SUBSCRIPTION USAGE
    // ==========================================

    public EmployeeSubscriptionUsageResponse
    getSubscriptionUsage(String hotelId) {

        Admin admin = getAdmin(hotelId);

        PlanLimits limits =
                getPlanLimits(admin.getPlanType());

        List<Employee> employees =
                employeeRepository.findCurrentEmployees(
                        hotelId
                );

        long totalEmployees = employees.size();

        long activeEmployees = employees.stream()

                .filter(Employee::isActive)

                .count();

        long loginEmployees = employees.stream()

                .filter(
                        EmployeeAccessPolicy::consumesLoginSlot
                )

                .count();

        long nonLoginEmployees =
                totalEmployees - loginEmployees;

        long archivedEmployees =
                employeeRepository
                        .countByHotelIdAndArchivedTrue(
                                hotelId
                        );

        long waiterUsed = countLoginSlots(
                employees,
                "WAITER",
                null
        );

        long chefUsed = countLoginSlots(
                employees,
                "CHEF",
                null
        );

        long waiterRemaining = Math.max(
                0L,
                limits.waiterLimit() - waiterUsed
        );

        long chefRemaining = Math.max(
                0L,
                limits.chefLimit() - chefUsed
        );

        long totalLoginRemaining =
                waiterRemaining + chefRemaining;

        return EmployeeSubscriptionUsageResponse
                .builder()

                .planType(
                        getDisplayPlanName(
                                admin.getPlanType()
                        )
                )

                .totalEmployees(totalEmployees)

                .activeEmployees(activeEmployees)

                .archivedEmployees(archivedEmployees)

                .loginEmployees(loginEmployees)

                .nonLoginEmployees(nonLoginEmployees)

                .waiterLimit(limits.waiterLimit())

                .waiterUsed(waiterUsed)

                .waiterRemaining(waiterRemaining)

                .chefLimit(limits.chefLimit())

                .chefUsed(chefUsed)

                .chefRemaining(chefRemaining)

                .totalLoginLimit(
                        limits.totalLoginLimit()
                )

                .totalLoginUsed(loginEmployees)

                .totalLoginRemaining(
                        totalLoginRemaining
                )

                .unlimitedNonLoginEmployees(true)

                .canAddWaiter(waiterRemaining > 0)

                .canAddChef(chefRemaining > 0)

                .canAddNonLoginEmployee(true)

                .build();
    }

    // ==========================================
    // GET DISPLAY PLAN NAME
    // ==========================================

    private String getDisplayPlanName(
            String planType
    ) {

        return planType == null || planType.isBlank()
                ? "Free Tier"
                : planType;
    }
}