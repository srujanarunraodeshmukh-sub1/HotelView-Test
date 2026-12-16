package com.raghunath.hotelview.entity.restaurantandinstant;

import lombok.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@Document(collection = "employees")
public class Employee {
    @Id
    private String id;

    private String hotelId;

    private String name;

    private String mobile;

    private String address;

    private String designation;

    private LocalDate joiningDate;

    @Builder.Default
    private boolean isActive = true;

    @Builder.Default
    private boolean archived = false;

    private LocalDateTime archivedAt;

    private Boolean loginEnabled;

    private String username; // Employee unique login name

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    private String role; // "WAITER" or "CHEF"

    @Builder.Default
    private int maxLogins = 1;

    @Builder.Default
    private Long tokenVersion = 1L;

    private BigDecimal salaryAmount;

    // MONTHLY, WEEKLY, DAILY, HOURLY
    private String salaryType;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}