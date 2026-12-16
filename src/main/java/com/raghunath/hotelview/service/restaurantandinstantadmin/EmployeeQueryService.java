package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeResponse;
import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeSubscriptionUsageResponse;
import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeExpenseDTO;
import com.raghunath.hotelview.dto.restaurantandinstant.MonthlyEmployeeExpenseDTO;
import com.raghunath.hotelview.dto.restaurantandinstant.EmployeeExpensePageResponse;

import com.raghunath.hotelview.entity.restaurantandinstant.Employee;
import com.raghunath.hotelview.mapper.restaurantandinstant.EmployeeMapper;
import com.raghunath.hotelview.repository.restaurantandinstant.EmployeeRepository;

import lombok.RequiredArgsConstructor;

import org.bson.Document;
import org.bson.types.Decimal128;

import org.springframework.data.domain.Sort;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class EmployeeQueryService {

    private final EmployeeRepository employeeRepository;

    private final EmployeeMapper employeeMapper;

    private final EmployeeSubscriptionService subscriptionService;

    private final MongoTemplate mongoTemplate;

    private static final String EXPENSE_COLLECTION =
            "employee_expenses";

    private static final ZoneId IST =
            ZoneId.of("Asia/Kolkata");

    private static final int PAGE_SIZE = 10;


    // ==========================================
    // 1. GET ALL CURRENT EMPLOYEES
    // ==========================================

    public List<EmployeeResponse> getEmployees(
            String hotelId
    ) {

        List<Employee> employees =
                employeeRepository.findCurrentEmployees(
                        hotelId
                );

        // Fetch current month salary totals
        // for all employees in one aggregation

        Map<String, BigDecimal> monthlyPaidAmounts =
                getCurrentMonthPaidAmounts(hotelId);

        return employees.stream()

                .sorted(
                        Comparator.comparing(
                                Employee::getName,
                                Comparator.nullsLast(
                                        String.CASE_INSENSITIVE_ORDER
                                )
                        )
                )

                .map(employee -> {

                    EmployeeResponse response =
                            employeeMapper.toResponse(
                                    employee
                            );

                    response.setCurrentMonthPaidAmount(

                            monthlyPaidAmounts.getOrDefault(
                                    employee.getId(),
                                    BigDecimal.ZERO
                            )
                    );

                    return response;
                })

                .toList();
    }


    // ==========================================
    // 2. GET PARTICULAR EMPLOYEE DETAILS
    // ==========================================

    public EmployeeResponse getEmployeeById(
            String hotelId,
            String employeeId
    ) {

        Employee employee =
                employeeRepository.findByIdAndHotelId(
                        employeeId,
                        hotelId
                ).orElseThrow(() ->
                        new IllegalArgumentException(
                                "Employee not found"
                        )
                );

        EmployeeResponse response =
                employeeMapper.toResponse(employee);

        // Include current month's payment total

        Document monthlyTotals =
                getMonthlyExpenseTotals(
                        hotelId,
                        employeeId,
                        YearMonth.now(IST)
                );

        response.setCurrentMonthPaidAmount(
                readExpenseAmount(
                        monthlyTotals.get("totalAmount")
                )
        );

        return response;
    }


    // ==========================================
    // 3. GET ARCHIVED EMPLOYEES
    // ==========================================

    public List<EmployeeResponse> getArchivedEmployees(
            String hotelId
    ) {

        List<Employee> employees =
                employeeRepository.findArchivedEmployees(
                        hotelId
                );

        Map<String, BigDecimal> monthlyPaidAmounts =
                getCurrentMonthPaidAmounts(hotelId);

        return employees.stream()

                .sorted(
                        Comparator.comparing(
                                Employee::getName,
                                Comparator.nullsLast(
                                        String.CASE_INSENSITIVE_ORDER
                                )
                        )
                )

                .map(employee -> {

                    EmployeeResponse response =
                            employeeMapper.toResponse(
                                    employee
                            );

                    response.setCurrentMonthPaidAmount(

                            monthlyPaidAmounts.getOrDefault(
                                    employee.getId(),
                                    BigDecimal.ZERO
                            )
                    );

                    return response;
                })

                .toList();
    }


    // ==========================================
    // 4. GET SUBSCRIPTION USAGE
    // ==========================================

    public EmployeeSubscriptionUsageResponse
    getSubscriptionUsage(String hotelId) {

        return subscriptionService
                .getSubscriptionUsage(hotelId);
    }


    // ==========================================
    // 5. GET CURRENT MONTH PAYMENT TOTALS
    //    FOR ALL EMPLOYEES
    // ==========================================

    public Map<String, BigDecimal>
    getCurrentMonthPaidAmounts(String hotelId) {

        YearMonth currentMonth =
                YearMonth.now(IST);

        String firstDay =
                currentMonth.atDay(1).toString();

        String nextMonth =
                currentMonth.plusMonths(1)
                        .atDay(1)
                        .toString();

        Aggregation aggregation =
                Aggregation.newAggregation(

                        Aggregation.match(

                                Criteria.where("hotelId")
                                        .is(hotelId)

                                        .and("date")
                                        .gte(firstDay)
                                        .lt(nextMonth)
                        ),

                        Aggregation.group("employeeId")

                                .sum("amount")
                                .as("totalPaidAmount")
                );

        AggregationResults<Document> results =
                mongoTemplate.aggregate(
                        aggregation,
                        EXPENSE_COLLECTION,
                        Document.class
                );

        Map<String, BigDecimal> employeeTotals =
                new HashMap<>();

        for (Document document :
                results.getMappedResults()) {

            String employeeId =
                    document.getString("_id");

            BigDecimal totalPaidAmount =
                    readExpenseAmount(
                            document.get("totalPaidAmount")
                    );

            if (employeeId != null) {

                employeeTotals.put(
                        employeeId,
                        totalPaidAmount
                );
            }
        }

        return employeeTotals;
    }


    // ==========================================
    // 6. GET PAGINATED EMPLOYEE EXPENSE HISTORY
    // ==========================================

    public EmployeeExpensePageResponse
    getEmployeeExpensesPaged(

            String hotelId,

            String employeeId,

            int pageNumber,

            LocalDate fromDate,

            LocalDate toDate

    ) {

        // 1. Validate page number

        if (pageNumber < 0) {

            throw new IllegalArgumentException(
                    "Page number cannot be negative"
            );
        }

        // 2. Validate date range

        if (fromDate != null
                && toDate != null
                && fromDate.isAfter(toDate)) {

            throw new IllegalArgumentException(
                    "From date cannot be after to date"
            );
        }

        // 3. Validate employee ownership

        employeeRepository.findByIdAndHotelId(
                employeeId,
                hotelId
        ).orElseThrow(() ->
                new IllegalArgumentException(
                        "Employee not found"
                )
        );

        // 4. Prepare MongoDB criteria

        Criteria criteria =
                Criteria.where("hotelId")
                        .is(hotelId)

                        .and("employeeId")
                        .is(employeeId);

        // Optional date filtering

        if (fromDate != null || toDate != null) {

            Criteria dateCriteria =
                    criteria.and("date");

            if (fromDate != null) {

                dateCriteria.gte(
                        fromDate.toString()
                );
            }

            if (toDate != null) {

                dateCriteria.lte(
                        toDate.toString()
                );
            }
        }

        // 5. Count total matching expense entries

        long totalElements =
                mongoTemplate.count(
                        new Query(criteria),
                        EXPENSE_COLLECTION
                );

        long totalPages =
                totalElements / PAGE_SIZE
                        + (totalElements % PAGE_SIZE == 0
                        ? 0 : 1);

        // 6. Fetch current page of expense entries

        Query pagedQuery =
                new Query(criteria)

                        .with(
                                Sort.by(
                                        Sort.Order.desc("date"),
                                        Sort.Order.desc("time"),
                                        Sort.Order.desc("_id")
                                )
                        )

                        .skip(
                                (long) pageNumber * PAGE_SIZE
                        )

                        .limit(PAGE_SIZE);

        List<Document> documents =
                mongoTemplate.find(
                        pagedQuery,
                        Document.class,
                        EXPENSE_COLLECTION
                );

        // 7. Group current page entries by month

        Map<String, List<EmployeeExpenseDTO>>
                groupedExpenses = new LinkedHashMap<>();

        for (Document document : documents) {

            EmployeeExpenseDTO expense =
                    EmployeeExpenseDTO.builder()

                            .id(
                                    String.valueOf(
                                            document.get("_id")
                                    )
                            )

                            .employeeId(
                                    document.getString("employeeId")
                            )

                            .employeeName(
                                    document.getString("employeeName")
                            )

                            .amount(
                                    readExpenseAmount(
                                            document.get("amount")
                                    )
                            )

                            .date(
                                    document.getString("date")
                            )

                            .time(
                                    document.getString("time")
                            )

                            .givenBy(
                                    document.getString("givenBy")
                            )

                            .givenByName(
                                    document.getString("givenByName")
                            )

                            .build();

            String month =
                    YearMonth.from(
                            LocalDate.parse(expense.getDate())
                    ).toString();

            groupedExpenses

                    .computeIfAbsent(
                            month,
                            key -> new ArrayList<>()
                    )

                    .add(expense);
        }

        // 8. Prepare monthly expense groups

        List<MonthlyEmployeeExpenseDTO> content =
                new ArrayList<>();

        groupedExpenses.forEach(

                (monthStr, expenses) -> {

                    YearMonth yearMonth =
                            YearMonth.parse(monthStr);

                    // Fetch complete month's total
                    // instead of current page total

                    Document monthlyTotals =
                            getMonthlyExpenseTotals(
                                    hotelId,
                                    employeeId,
                                    yearMonth
                            );

                    BigDecimal totalAmount =
                            readExpenseAmount(
                                    monthlyTotals.get("totalAmount")
                            );

                    Object count =
                            monthlyTotals.get("totalEntries");

                    long totalEntries =
                            count instanceof Number number
                                    ? number.longValue()
                                    : 0L;

                    content.add(

                            MonthlyEmployeeExpenseDTO.builder()

                                    .month(monthStr)

                                    .monthName(
                                            yearMonth.getMonth()
                                                    .getDisplayName(
                                                            TextStyle.FULL,
                                                            Locale.ENGLISH
                                                    )
                                    )

                                    .year(
                                            yearMonth.getYear()
                                    )

                                    .totalAmount(totalAmount)

                                    .totalEntries(totalEntries)

                                    .expenses(expenses)

                                    .build()
                    );
                }
        );

        // 9. Prepare pagination response

        return EmployeeExpensePageResponse.builder()

                .content(content)

                .number(pageNumber)

                .size(PAGE_SIZE)

                .totalElements(totalElements)

                .totalPages(totalPages)

                .numberOfElements(documents.size())

                .first(pageNumber == 0)

                .last(
                        (long) pageNumber + 1 >= totalPages
                )

                .empty(documents.isEmpty())

                .build();
    }


    // ==========================================
    // 7. GET COMPLETE MONTHLY EXPENSE TOTAL
    //    FOR A PARTICULAR EMPLOYEE
    // ==========================================

    private Document getMonthlyExpenseTotals(

            String hotelId,

            String employeeId,

            YearMonth yearMonth

    ) {

        String firstDay =
                yearMonth.atDay(1).toString();

        String nextMonth =
                yearMonth.plusMonths(1)
                        .atDay(1)
                        .toString();

        Aggregation aggregation =
                Aggregation.newAggregation(

                        Aggregation.match(

                                Criteria.where("hotelId")
                                        .is(hotelId)

                                        .and("employeeId")
                                        .is(employeeId)

                                        .and("date")
                                        .gte(firstDay)
                                        .lt(nextMonth)
                        ),

                        Aggregation.group()

                                .sum("amount")
                                .as("totalAmount")

                                .count()
                                .as("totalEntries")
                );

        AggregationResults<Document> results =
                mongoTemplate.aggregate(
                        aggregation,
                        EXPENSE_COLLECTION,
                        Document.class
                );

        Document result =
                results.getUniqueMappedResult();

        if (result == null) {

            return new Document()

                    .append("totalAmount", 0.0)

                    .append("totalEntries", 0);
        }

        return result;
    }


    // ==========================================
    // 8. SAFE EXPENSE AMOUNT CONVERSION
    // ==========================================

    private BigDecimal readExpenseAmount(Object value) {

        if (value == null) {

            return BigDecimal.ZERO.setScale(2);
        }

        BigDecimal amount;

        if (value instanceof Decimal128 decimal128) {

            amount = decimal128.bigDecimalValue();

        } else if (value instanceof BigDecimal bigDecimal) {

            amount = bigDecimal;

        } else if (value instanceof Number number) {

            amount = new BigDecimal(
                    number.toString()
            );

        } else {

            throw new IllegalStateException(
                    "Invalid stored expense amount"
            );
        }

        return amount.setScale(
                2,
                RoundingMode.HALF_UP
        );
    }
}