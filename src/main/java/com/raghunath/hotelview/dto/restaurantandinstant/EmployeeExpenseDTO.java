package com.raghunath.hotelview.dto.restaurantandinstant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeExpenseDTO {

    private String id;

    private String employeeId;

    private String employeeName;

    private BigDecimal amount;

    private String date;

    private String time;

    private String givenBy;

    private String givenByName;
}