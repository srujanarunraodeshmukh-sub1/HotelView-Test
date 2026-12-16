package com.raghunath.hotelview.dto.restaurantandinstant;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeSubscriptionUsageResponse {

    // Subscription information

    private String planType;

    // Employee counts

    private long totalEmployees;

    private long activeEmployees;

    private long archivedEmployees;

    private long loginEmployees;

    private long nonLoginEmployees;

    // Waiter subscription usage

    private int waiterLimit;

    private long waiterUsed;

    private long waiterRemaining;

    // Chef subscription usage

    private int chefLimit;

    private long chefUsed;

    private long chefRemaining;

    // Overall login usage

    private int totalLoginLimit;

    private long totalLoginUsed;

    private long totalLoginRemaining;

    // Registration permissions

    private boolean unlimitedNonLoginEmployees;

    private boolean canAddWaiter;

    private boolean canAddChef;

    private boolean canAddNonLoginEmployee;
}