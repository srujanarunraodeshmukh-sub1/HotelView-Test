package com.raghunath.hotelview.dto.restaurantandinstant;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeLoginAccessRequest {

    @NotNull(message = "Login enabled status is required")
    private Boolean loginEnabled;

    @Size(max = 100)
    private String username;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    private String role;

    @Min(1)
    private Integer maxLogins;
}