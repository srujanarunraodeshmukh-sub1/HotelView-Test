package com.raghunath.hotelview.dto.restaurantandinstant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeExpensePageResponse {

    private List<MonthlyEmployeeExpenseDTO> content;

    private int number;

    private int size;

    private long totalElements;

    private long totalPages;

    private int numberOfElements;

    private boolean first;

    private boolean last;

    private boolean empty;
}