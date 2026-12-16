package com.raghunath.hotelview.dto.restaurantandinstant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MonthlyEmployeeExpenseDTO {

    private String month;

    private String monthName;

    private Integer year;

    private BigDecimal totalAmount;

    private Long totalEntries;

    private List<EmployeeExpenseDTO> expenses;
}