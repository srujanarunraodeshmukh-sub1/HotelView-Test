package com.raghunath.hotelview.dto.restaurantandinstant;

import com.raghunath.hotelview.entity.restaurantandinstant.ExpenseCategory;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class ExpenseRequest {

    @NotBlank(message = "Item name is required")
    private String item;

    // Optional field
    @DecimalMin(value = "0.00")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal price;

    private String takenFrom;

    @NotNull(message = "Total amount is required")
    @DecimalMin(value = "0.01")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal totalAmount;

    private ExpenseCategory category =
            ExpenseCategory.COMMON;

    // Required only for SALARY category

    private String employeeId;
}