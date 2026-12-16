package com.raghunath.hotelview.dto.restaurantandinstant;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeResponse {

    private String id;

    private String hotelId;

    private String name;

    private String mobile;

    private String address;

    private String designation;

    private LocalDate joiningDate;

    @JsonProperty("active")
    private boolean active;

    private boolean archived;

    private boolean loginEnabled;

    private String username;

    private String role;

    private int maxLogins;

    private BigDecimal salaryAmount;

    @Builder.Default
    private BigDecimal currentMonthPaidAmount = BigDecimal.ZERO;

    private String salaryType;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private LocalDateTime archivedAt;
}