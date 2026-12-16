package com.raghunath.hotelview.dto.restaurantandinstant;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeRegistrationRequest {

    @NotBlank(message = "Employee name is required")
    @Size(max = 150)
    private String name;

    @Size(max = 20)
    private String mobile;

    @Size(max = 500)
    private String address;

    @Size(max = 100)
    private String designation;

    private LocalDate joiningDate;

    private Boolean loginEnabled;

    @Size(max = 100)
    private String username;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    private String role;

    @Min(value = 1, message = "Max logins must be at least 1")
    private Integer maxLogins;

    @DecimalMin(
            value = "0.0",
            message = "Salary cannot be negative"
    )
    private BigDecimal salaryAmount;

    private String salaryType;
}