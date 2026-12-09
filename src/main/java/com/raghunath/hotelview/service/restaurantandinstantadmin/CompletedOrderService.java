package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.raghunath.hotelview.dto.restaurantandinstant.*;
import com.raghunath.hotelview.entity.restaurantandinstant.*;
import com.raghunath.hotelview.repository.restaurantandinstant.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.*;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CompletedOrderService {

    private final CompleteOrderRepository completeOrderRepository;
    private final AdminRepository adminRepository;
    private final KitchenOrderRepository kitchenOrderRepository;
    private final TableRepository tableRepository;
    private final VersionService versionService;
    private final MenuItemRepository menuItemRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    // API 1: Paged Fetch
    public Page<DeliverySummaryDTO> getCompletedOrdersPaged(String hotelId, int pageNumber) {

        // Sort by checkoutDate and checkoutTime since checkoutAt field doesn't exist
        Pageable pageable = PageRequest.of(pageNumber, 10,
                Sort.by("checkoutDate").descending().and(Sort.by("checkoutTime").descending()));

        // 1. Fetch the Entity Page from MongoDB
        Page<CompletedOrder> entities = completeOrderRepository.findByHotelId(hotelId, pageable);

        // 2. Map Entities to DeliverySummaryDTO cleanly
        return entities.map(order -> {
            LocalDateTime dateTimeFallback = LocalDateTime.now();

            if (order.getCheckoutDate() != null && order.getCheckoutTime() != null) {
                try {
                    dateTimeFallback = LocalDateTime.parse(order.getCheckoutDate() + "T" + order.getCheckoutTime());
                } catch (Exception ignored) {
                    // Fallback to current time safely if date string parsing glitches
                }
            }

            return DeliverySummaryDTO.builder()
                    .id(order.getId())
                    .creditBillId(order.getCreditBillId())
                    .orderType(order.getOrderType())
                    .customerName(order.getCustomerName())
                    .customerMobile(order.getCustomerMobile())
                    .totalPayable(order.getTotalPayable())
                    .pendingAmount(order.getPendingAmount())
                    .paidAmount(order.getPaidAmount())
                    .checkoutBy(order.getCheckoutBy())
                    .checkoutAt(dateTimeFallback)
                    .build();
        });
    }

    public Page<DailyOrderGroupDTO> getCompletedOrdersByStaffPaged(String hotelId, String checkoutBy, int pageNumber) {
        // Sort by checkoutDate and checkoutTime descending chronologically
        Pageable pageable = PageRequest.of(pageNumber, 10,
                Sort.by("checkoutDate").descending().and(Sort.by("checkoutTime").descending()));

        // 1. Fetch the lightweight projected document page from MongoDB filtered by checkoutBy
        Page<CompletedOrder> entities = completeOrderRepository.findByHotelIdAndCheckoutBy(hotelId, checkoutBy, pageable);

        // 2. Map Entities to standard DeliverySummaryDTOs first
        List<DeliverySummaryDTO> flatSummaries = entities.getContent().stream().map(order -> {
            LocalDateTime dateTimeFallback = LocalDateTime.now();

            if (order.getCheckoutDate() != null && order.getCheckoutTime() != null) {
                try {
                    dateTimeFallback = LocalDateTime.parse(order.getCheckoutDate() + "T" + order.getCheckoutTime());
                } catch (Exception ignored) {}
            }

            double payable = order.getTotalPayable() != null ? order.getTotalPayable() : 0.0;
            double pending = order.getPendingAmount() != null ? order.getPendingAmount() : 0.0;
            double paid = order.getPaidAmount() != null ? order.getPaidAmount() : payable - pending;

            return DeliverySummaryDTO.builder()
                    .id(order.getId())
                    .orderType(order.getOrderType())
                    .customerName(order.getCustomerName())
                    .customerMobile(order.getCustomerMobile())
                    .totalPayable(order.getTotalPayable())
                    .paidAmount(paid)
                    .pendingAmount(pending)
                    .checkoutAt(dateTimeFallback)
                    .build();
        }).collect(Collectors.toList());

        // 3. GROUP BY DATE: Organize the current page slice structure chronologically
        Map<String, List<DeliverySummaryDTO>> groupedMap = flatSummaries.stream().collect(
                Collectors.groupingBy(
                        dto -> dto.getCheckoutAt() != null
                                ? dto.getCheckoutAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                                : "Unknown Date",
                        LinkedHashMap::new, // Maintains descending order sequence safely
                        Collectors.toList()
                )
        );

        // 4. CONSTRUCT THE DATE BUCKETS WITH GLOBAL DATABASE TOTALS
        List<DailyOrderGroupDTO> contentGroups = new ArrayList<>();
        groupedMap.forEach((dateStr, dailyOrders) -> {

            double databaseGrandTotal = 0.0;
            double databasePending = 0.0;                       // NEW
            int databaseTotalOrdersCount = 0;

            // 🌟 Fix: Query the entire database collection for the true global totals of this date
            try {
                // Convert dd/MM/yyyy back to yyyy-MM-dd to match how checkoutDate is stored in MongoDB
                String dbDateStr = LocalDate.parse(dateStr, DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        .format(DateTimeFormatter.ISO_LOCAL_DATE);

                org.springframework.data.mongodb.core.aggregation.Aggregation aggregation =
                        org.springframework.data.mongodb.core.aggregation.Aggregation.newAggregation(
                                org.springframework.data.mongodb.core.aggregation.Aggregation.match(
                                        org.springframework.data.mongodb.core.query.Criteria.where("hotelId").is(hotelId)
                                                .and("checkoutBy").is(checkoutBy)
                                                .and("checkoutDate").is(dbDateStr)
                                ),
                                org.springframework.data.mongodb.core.aggregation.Aggregation.group("checkoutDate")
                                        .sum("totalPayable").as("totalAmount")
                                        .sum("pendingAmount").as("totalPending")   // NEW
                                        .count().as("totalOrder")
                        );

                // ⚠️ Note: Make sure "completed_orders" matches your collection name exactly
                org.springframework.data.mongodb.core.aggregation.AggregationResults<org.bson.Document> results =
                        mongoTemplate.aggregate(aggregation, "completed_orders", org.bson.Document.class);

                org.bson.Document rawDoc = results.getUniqueMappedResult();
                if (rawDoc != null) {
                    databaseGrandTotal = rawDoc.get("totalAmount") != null ? ((Number) rawDoc.get("totalAmount")).doubleValue() : 0.0;
                    databasePending = rawDoc.get("totalPending") != null ? ((Number) rawDoc.get("totalPending")).doubleValue() : 0.0;   // NEW
                    databaseTotalOrdersCount = rawDoc.get("totalOrder") != null ? ((Number) rawDoc.get("totalOrder")).intValue() : 0;
                }
            } catch (Exception e) {
                log.error("AGGREGATION_ERROR: Failed computing full db metrics for date {}", dateStr, e);
                // Fallback to current page slice metrics if aggregation drops out
                databaseGrandTotal = dailyOrders.stream().mapToDouble(o -> o.getTotalPayable() != null ? o.getTotalPayable() : 0.0).sum();
                databasePending = dailyOrders.stream().mapToDouble(o -> o.getPendingAmount() != null ? o.getPendingAmount() : 0.0).sum();   // NEW
                databaseTotalOrdersCount = dailyOrders.size();
            }

            contentGroups.add(DailyOrderGroupDTO.builder()
                    .date(dateStr)
                    .totalAmount(databaseGrandTotal)                                                  // CHANGED
                    .amountReceived(Math.round((databaseGrandTotal - databasePending) * 100.0) / 100.0)   // NEW
                    .amountPending(Math.round(databasePending * 100.0) / 100.0)                           // NEW
                    .totalOrder(databaseTotalOrdersCount)  // ✔️ Global daily count count
                    .orders(dailyOrders)
                    .build());
        });

        // 5. Wrap the structural response back into a PageImpl container
        return new PageImpl<>(contentGroups, pageable, entities.getTotalElements());
    }

    public ReceiptResponse getReceiptDetails(String orderId, String hotelIdFromToken) {
        // 1. Fetch the Completed Order
        CompletedOrder order = completeOrderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        if (!order.getHotelId().equals(hotelIdFromToken)) {
            throw new RuntimeException("Unauthorized access to this order");
        }

        // 2. Fetch Restaurant Profile
        Admin admin = adminRepository.findByHotelId(hotelIdFromToken)
                .orElseThrow(() -> new RuntimeException("Restaurant profile not found"));

        // 3. Fetch Receipt Settings based on Order Type
        String receiptType = ("TABLE".equalsIgnoreCase(order.getOrderType())
                || "HOME".equalsIgnoreCase(order.getOrderType())
                || "PARCEL".equalsIgnoreCase(order.getOrderType()))
                ? "TABLE_HOME" : "INSTANT";

        Query settingsQuery = new Query(
                Criteria.where("hotelId").is(hotelIdFromToken)
                        .and("receiptType").regex("^" + java.util.regex.Pattern.quote(receiptType) + "$", "i")
        );

        ReceiptSettings settings = mongoTemplate.findOne(settingsQuery, ReceiptSettings.class, "receipt_settings");
        if (settings == null) {
            settings = mongoTemplate.findOne(settingsQuery, ReceiptSettings.class);
        }

        // 4. Resolve Restaurant GST Number based on settings toggle
        String gstNo = resolveGstNumber(settings, admin);

        // 5. Extract items and units
        List<ReceiptResponse.FlattenedItem> flattenedItems = new ArrayList<>();
        if (order.getAllOrders() != null) {
            for (KitchenOrderSnapshot kitchenOrder : order.getAllOrders()) {
                if (kitchenOrder == null || kitchenOrder.getItems() == null) continue;

                for (OrderItem item : kitchenOrder.getItems()) {
                    String rawName = item.getItemName() != null ? item.getItemName().trim() : "Unknown Item";
                    rawName = rawName.contains("//") ? rawName.split("//")[0].trim() : rawName;

                    String rawQuantity = item.getQuantity() != null ? item.getQuantity().trim() : "1";
                    rawQuantity = rawQuantity.contains("//") ? rawQuantity.split("//")[0].trim() : rawQuantity;

                    String unit = item.getUnit() != null ? item.getUnit().trim() : "PIECE";
                    unit = unit.contains("//") ? unit.split("//")[0].trim() : unit;
                    if (unit.isEmpty()) {
                        unit = "PIECE";
                    }

                    Double calculatedPreSubTotal = item.getPreSubTotal() != null
                            ? item.getPreSubTotal()
                            : (item.getSubTotal() != null ? item.getSubTotal() : 0.0);

                    flattenedItems.add(ReceiptResponse.FlattenedItem.builder()
                            .itemName(rawName)
                            .unit(unit)
                            .quantity(rawQuantity)
                            .price(item.getPrice())
                            .preSubTotal(calculatedPreSubTotal)
                            .subTotal(item.getSubTotal())
                            .gst(item.getGst()) // 🌟 Included item-level GST
                            .build());
                }
            }
        }

        // 6. Build response respecting receipt settings toggles
        boolean printName = settings == null || settings.isPrintRestaurantName();
        boolean printAddress = settings == null || settings.isPrintBusinessAddress();
        boolean printUpi = settings == null || settings.isPrintUpiAndQr();
        boolean printLogo = settings == null || settings.isIncludeRestaurantLogo();

        double payable = order.getTotalPayable() != null ? order.getTotalPayable() : 0.0;
        double pending = order.getPendingAmount() != null ? order.getPendingAmount() : 0.0;
        double paid = order.getPaidAmount() != null ? order.getPaidAmount() : payable - pending;

        return ReceiptResponse.builder()
                .restaurantName(printName ? admin.getRestaurantName() : null)
                .restaurantAddress(printAddress ? admin.getRestaurantAddress() : null)
                .restaurantContact(admin.getRestaurantContact())
                .restaurantLogo(printLogo ? admin.getRestaurantLogo() : null)
                .restaurantUpi(printUpi ? admin.getRestaurantUpi() : null)
                .restaurantGstNo(gstNo) // 🌟 Added GST Number
                .orderId(order.getId())
                .date(order.getCheckoutDate())
                .time(order.getCheckoutTime())
                .orderType(order.getOrderType())
                .items(flattenedItems)
                .grandTotal(order.getGrandTotal())
                .discountPercent(order.getDiscountPercent())
                .discountAmount(order.getDiscountAmount())
                .extraCharges(order.getExtraCharges())
                .creditBillId(order.getCreditBillId())
                .totalPayable(order.getTotalPayable())
                .paidAmount(paid)          // NEW
                .pendingAmount(pending)    // NEW
                .gsttype(order.getGsttype() != null ? order.getGsttype() : Collections.emptyList()) // 🌟 Added Global GST details
                .customerName(order.getCustomerName())
                .customerMobile(order.getCustomerMobile())
                .customerAddress(order.getCustomerAddress())
                .build();
    }

    private String resolveGstNumber(ReceiptSettings settings, Admin admin) {
        if (settings != null && Boolean.FALSE.equals(settings.isPrintGstNumber())) {
            return null;
        }
        if (admin == null) {
            return null;
        }
        if (StringUtils.hasText(admin.getGstNumber())) {
            return admin.getGstNumber().trim();
        }
        return null;
    }

    public List<CompletedOrder> searchCompletedOrders(String hotelId, String query) {
        return completeOrderRepository.searchOrders(hotelId, query);
    }

    /**
     * FETCH TODAY'S COMPLETED HOME DELIVERIES (Clean Summary)
     */
    public List<DeliverySummaryDTO> getTodayCompletedHomeDeliveries(String hotelId) {
        ZonedDateTime nowIST = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"));
        String todayDate = nowIST.format(DateTimeFormatter.ISO_LOCAL_DATE);

        List<String> externalTypes = List.of("HOME", "PARCEL");

        // ✅ Fix: Update repository method mapping chain to use checkoutTime sorting
        List<CompletedOrder> orders = completeOrderRepository
                .findByHotelIdAndOrderTypeInAndCheckoutDateOrderByCheckoutDateDescCheckoutTimeDesc(
                        hotelId, externalTypes, todayDate);

        return orders.stream().map(order -> {
            // ✅ Fix: Synthesize LocalDateTime from date/time string maps safely
            LocalDateTime dateTimeFallback = LocalDateTime.now();
            if (order.getCheckoutDate() != null && order.getCheckoutTime() != null) {
                try {
                    dateTimeFallback = LocalDateTime.parse(order.getCheckoutDate() + "T" + order.getCheckoutTime());
                } catch (Exception ignored) {}
            }

            return DeliverySummaryDTO.builder()
                    .id(order.getId())
                    .orderType(order.getOrderType())
                    .customerName(order.getCustomerName())
                    .customerMobile(order.getCustomerMobile())
                    .totalPayable(order.getTotalPayable())
                    .checkoutAt(dateTimeFallback)
                    .build();
        }).collect(Collectors.toList());
    }

    /**
     * 12. DELETE COMPLETED ORDER: Completely wipes out a bill document from the database collections
     * and reverses the customer's aggregate stats to keep financial indicators synchronized.
     */

    @Caching(evict = {
            @CacheEvict(value = "dashboardStatsCache", key = "#hotelId"),
            @CacheEvict(value = "orderCache", key = "#hotelId + '-today'"),
            @CacheEvict(value = "orderCache", key = "#hotelId + '-week'"),
            @CacheEvict(value = "orderCache", key = "#hotelId + '-month'"),
            @CacheEvict(value = "orderCache", key = "#hotelId + '-year'"),
            @CacheEvict(value = "menuSummaryCache", key = "#hotelId"),
            @CacheEvict(value = "menuCache", key = "#hotelId")
    })
    @Transactional
    public void deleteCompletedOrderById(
            String hotelId,
            String orderId
    ) {

        log.info(
                "[DELETE_COMPLETED] Deleting completed order: {}",
                orderId
        );

        // 1. Fetch original completed order
        CompletedOrder order =
                completeOrderRepository.findById(orderId)
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "Completed order not found with ID: "
                                                + orderId
                                )
                        );

        // 2. Validate hotel ownership
        if (!hotelId.equals(order.getHotelId())) {

            throw new RuntimeException(
                    "Unauthorized action. Resource isolation block mismatch."
            );
        }

        // 3. Validate original checkout date
        if (!StringUtils.hasText(order.getCheckoutDate())) {

            throw new RuntimeException(
                    "Original checkout date is missing."
            );
        }

        try {

            java.time.LocalDate.parse(
                    order.getCheckoutDate()
            );

        } catch (java.time.format.DateTimeParseException e) {

            throw new RuntimeException(
                    "Invalid original checkout date.",
                    e
            );
        }

        // 4. Get original payable amount
        double totalPayable =
                order.getTotalPayable() != null
                        ? order.getTotalPayable()
                        : 0.0;

        if (!Double.isFinite(totalPayable)
                || totalPayable < 0) {

            throw new RuntimeException(
                    "Invalid completed order payable amount."
            );
        }

        // 5. Restore inventory stock and deduct item sales
        if (order.getAllOrders() != null
                && !order.getAllOrders().isEmpty()) {

            for (KitchenOrderSnapshot snapshot
                    : order.getAllOrders()) {

                if (snapshot == null
                        || snapshot.getItems() == null
                        || snapshot.getItems().isEmpty()) {

                    continue;
                }

                for (OrderItem item : snapshot.getItems()) {

                    if (item == null) {
                        continue;
                    }

                    // Get original sold quantity
                    String originalQuantity =
                            item.getQuantity();

                    double soldQty =
                            parseSoldQuantity(
                                    originalQuantity
                            );

                    if (soldQty == 0.0) {
                        continue;
                    }

                    // 5.1 Restore inventory stock
                    adjustCompletedOrderStock(
                            hotelId,
                            item,
                            originalQuantity,
                            "0"
                    );

                    // 5.2 Deduct original sold quantity
                    // from original date-wise summary
                    adjustDailyItemSales(
                            order,
                            item,
                            -soldQty
                    );

                    log.info(
                            "[DELETE_COMPLETED] Item: {}, Restored Stock Quantity: {}, Deducted Sales Quantity: {}",
                            item.getItemName(),
                            soldQty,
                            soldQty
                    );
                }
            }
        }

        // 6. Deduct original employee's sales amount
        // and restaurant's total collection
        if (totalPayable != 0.0) {

            adjustDailyStaffSales(
                    order,
                    -totalPayable
            );

            log.info(
                    "[DELETE_COMPLETED] Staff sales deducted. Employee: {}, Amount: {}, Date: {}",
                    order.getCheckoutBy(),
                    totalPayable,
                    order.getCheckoutDate()
            );
        }

        // 7. Deduct customer purchase history
        if (StringUtils.hasText(order.getCustomerMobile())
                && !"0000000000".equals(
                order.getCustomerMobile()
        )) {

            Query customerQuery = new Query(
                    Criteria.where("hotelId")
                            .is(hotelId)
                            .and("customerMobile")
                            .is(order.getCustomerMobile())
            );

            Update customerUpdate = new Update()
                    .inc("totalOrders", -1)
                    .inc(
                            "totalAmountPaid",
                            -totalPayable
                    );

            mongoTemplate.updateFirst(
                    customerQuery,
                    customerUpdate,
                    CustomerDetails.class
            );
        }

        // 8. Permanently delete completed order
        completeOrderRepository.delete(order);

        // 9. Update sales synchronization version
        long version =
                versionService.bumpSalesAndGet(hotelId);

        log.info(
                "[DELETE_COMPLETED] Permanently removed finalized order. Order ID: {}, Employee: {}, Amount: {}, Version: {}",
                orderId,
                order.getCheckoutBy(),
                totalPayable,
                version
        );
    }

    @CacheEvict(value = "dashboardStatsCache", key = "#hotelId")
    @Transactional
    public void softDeleteOrders(String hotelId, List<String> orderIds) {
        // 1. Fetch orders from both sources
        List<CompletedOrder> completedOrders = completeOrderRepository.findAllById(orderIds)
                .stream().filter(o -> o.getHotelId().equals(hotelId)).toList();

        List<KitchenOrder> kitchenOrders = kitchenOrderRepository.findAllById(orderIds)
                .stream().filter(o -> o.getHotelId().equals(hotelId)).toList();

        if (completedOrders.isEmpty() && kitchenOrders.isEmpty()) {
            throw new RuntimeException("Unauthorized or Orders not found");
        }

        // ✅ FIX: Map isolated deductions specifically per table to prevent multi-table over-deletion balance wipes!
        Map<String, Double> tableDeductions = new HashMap<>();

        // Process Completed Orders
        for (CompletedOrder o : completedOrders) {
            double amt = (o.getTotalPayable() != null) ? o.getTotalPayable() : 0.0;
            if (o.getAllOrders() != null && !o.getAllOrders().isEmpty()) {
                String tName = o.getTableName();
                if (tName != null) {
                    tableDeductions.put(tName, tableDeductions.getOrDefault(tName, 0.0) + amt);
                }
            }
        }

        // Process Kitchen Orders
        for (KitchenOrder o : kitchenOrders) {
            double amt = (o.getTotalAmount() != null) ? o.getTotalAmount() : 0.0;
            if (o.getTableName() != null) {
                tableDeductions.put(o.getTableName(), tableDeductions.getOrDefault(o.getTableName(), 0.0) + amt);
            }
        }

        // 3. Update the RestaurantTable currentBill accurately using your verified string tableName mapping
        tableDeductions.forEach((tableName, deductionForThisTable) -> {
            tableRepository.findByHotelIdAndTableName(hotelId, tableName).ifPresent(table -> {
                double current = (table.getCurrentBill() != null) ? table.getCurrentBill() : 0.0;
                double newBill = Math.max(0, current - deductionForThisTable);

                table.setCurrentBill(newBill);

                // If bill becomes 0, set status to INACTIVE safely
                if (newBill <= 0) {
                    table.setStatus("INACTIVE");
                }

                tableRepository.save(table);
            });
        });

        // 4. Move to Trash with deletedAt IST
        ZonedDateTime nowIST = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"));
        String deletedAt = nowIST.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        List<org.bson.Document> trashDocs = new ArrayList<>();

        completedOrders.forEach(order -> {
            org.bson.Document doc = new org.bson.Document();
            mongoTemplate.getConverter().write(order, doc);
            doc.put("deletedAt", deletedAt);
            trashDocs.add(doc);
        });

        kitchenOrders.forEach(order -> {
            org.bson.Document doc = new org.bson.Document();
            mongoTemplate.getConverter().write(order, doc);
            doc.put("deletedAt", deletedAt);
            trashDocs.add(doc);
        });

        // 5. Final DB Operations
        if (!trashDocs.isEmpty()) {
            mongoTemplate.insert(trashDocs, "deleted_orders");
            if (!completedOrders.isEmpty()) completeOrderRepository.deleteAll(completedOrders);
            if (!kitchenOrders.isEmpty()) kitchenOrderRepository.deleteAll(kitchenOrders);
        }

        // 6. Sync Versions
        versionService.bumpSales(hotelId);
        versionService.bumpTables(hotelId);
    }

    public List<org.bson.Document> getDeletedOrders(String hotelId) {
        Query query = new Query(Criteria.where("hotelId").is(hotelId));
        List<org.bson.Document> rawDocs = mongoTemplate.find(query, org.bson.Document.class, "deleted_orders");

        return rawDocs.stream().map(doc -> {
            if (doc.containsKey("_id")) {
                doc.put("id", doc.get("_id").toString());
                doc.remove("_id");
            }
            doc.remove("_class");
            return doc;
        }).collect(Collectors.toList());
    }

    private MenuItem resolveInventoryItem(
            String hotelId,
            OrderItem item
    ) {

        if (item == null) {
            return null;
        }

        if ("EXTERNAL".equalsIgnoreCase(item.getItemId())) {
            return null;
        }

        if (StringUtils.hasText(item.getItemId())) {

            Query idQuery = new Query(
                    Criteria.where("_id")
                            .is(item.getItemId().trim())
                            .and("hotelId").is(hotelId)
            );

            MenuItem menuItem = mongoTemplate.findOne(
                    idQuery,
                    MenuItem.class
            );

            if (menuItem != null) {
                return menuItem;
            }
        }

        if (!StringUtils.hasText(item.getItemName())) {
            return null;
        }

        String cleanName = item.getItemName()
                .split("//", 2)[0]
                .trim();

        Query nameQuery = new Query(
                Criteria.where("hotelId").is(hotelId)
                        .and("name").regex(
                                "^" + java.util.regex.Pattern
                                        .quote(cleanName) + "$",
                                "i"
                        )
        );

        List<MenuItem> matches = mongoTemplate.find(
                nameQuery,
                MenuItem.class
        );

        if (matches.size() > 1) {
            throw new IllegalStateException(
                    "Multiple inventory items found: " + cleanName
            );
        }

        return matches.isEmpty() ? null : matches.get(0);
    }

    private double parseSoldQuantity(String quantity) {

        if (!StringUtils.hasText(quantity)) {
            return 1.0;
        }

        String cleanQuantity = quantity
                .split("//", 2)[0]
                .trim();

        String numericPart = cleanQuantity
                .replaceAll("[^0-9.\\-]", "");

        if (numericPart.isEmpty()) {
            throw new IllegalArgumentException(
                    "Invalid item quantity: " + quantity
            );
        }

        double value = Double.parseDouble(numericPart);

        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException(
                    "Invalid item quantity: " + quantity
            );
        }

        return value;
    }

    private double calculateInventoryQuantity(
            MenuItem menuItem,
            String quantity
    ) {

        double numericQuantity = parseSoldQuantity(quantity);

        String quantityText = quantity != null
                ? quantity.toLowerCase(Locale.ROOT)
                .split("//", 2)[0].trim()
                : "";

        String inventoryUnit = menuItem.getUnit() != null
                ? menuItem.getUnit()
                : menuItem.getTotalquantityUnit();

        inventoryUnit = inventoryUnit != null
                ? inventoryUnit.toUpperCase(Locale.ROOT)
                : "PIECE";

        if (quantityText.contains("ml")
                && "LITER".equals(inventoryUnit)) {

            return numericQuantity / 1000.0;
        }

        if (quantityText.contains("gm")
                && "KG".equals(inventoryUnit)) {

            return numericQuantity / 1000.0;
        }

        return numericQuantity;
    }

    private void adjustCompletedOrderStock(
            String hotelId,
            OrderItem item,
            String oldQuantity,
            String newQuantity
    ) {

        MenuItem menuItem = resolveInventoryItem(
                hotelId,
                item
        );

        if (menuItem == null) {

            if ("EXTERNAL".equalsIgnoreCase(item.getItemId())) {
                return;
            }

            throw new IllegalStateException(
                    "Inventory item not found: "
                            + item.getItemName()
            );
        }

        double oldStockQuantity =
                calculateInventoryQuantity(
                        menuItem,
                        oldQuantity
                );

        double newStockQuantity =
                calculateInventoryQuantity(
                        menuItem,
                        newQuantity
                );

        double stockDelta =
                oldStockQuantity - newStockQuantity;

        if (stockDelta == 0.0) {
            return;
        }

        Criteria criteria = Criteria.where("_id")
                .is(menuItem.getId())
                .and("hotelId").is(hotelId);


        Query query = new Query(criteria);

        Update update = new Update()
                .inc("totalQuantity", stockDelta)
                .set("updatedAt", LocalDateTime.now());

        var result = mongoTemplate.updateFirst(
                query,
                update,
                MenuItem.class
        );

        if (result.getMatchedCount() == 0) {
            throw new IllegalStateException(
                    "Stock adjustment failed or insufficient stock: "
                            + menuItem.getName()
            );
        }

        log.info(
                "[STOCK_ADJUSTMENT] Hotel: {}, Item: {}, Old Qty: {}, New Qty: {}, Stock Delta: {}",
                hotelId,
                menuItem.getName(),
                oldStockQuantity,
                newStockQuantity,
                stockDelta
        );
    }

    private void adjustDailyStaffSales(
            CompletedOrder order,
            double financialDelta
    ) {

        if (financialDelta == 0.0) {
            return;
        }

        String hotelId = order.getHotelId();
        String checkoutDate = order.getCheckoutDate();

        if (!StringUtils.hasText(checkoutDate)) {
            throw new IllegalStateException(
                    "Original checkout date is missing"
            );
        }

        String staffIdentifier = order.getCheckoutBy() != null
                ? order.getCheckoutBy()
                : "SYSTEM";

        // Resolve username to employee ID,
        // following the original checkout logic
        Query employeeQuery = new Query(
                Criteria.where("hotelId").is(hotelId)
                        .and("username").is(staffIdentifier)
        );

        Employee employee = mongoTemplate.findOne(
                employeeQuery,
                Employee.class,
                "employees"
        );

        if (employee != null && employee.getId() != null) {
            staffIdentifier = employee.getId();
        }

        String staffDocId = hotelId + "_"
                + checkoutDate + "_STAFF";

        Query staffQuery = new Query(
                Criteria.where("_id").is(staffDocId)
                        .and("restaurantId").is(hotelId)
                        .and("staff.staffId").is(staffIdentifier)
        );

        Update staffUpdate = new Update()
                .inc("totalCollection", financialDelta)
                .inc("staff.$.amount", financialDelta);

        var result = mongoTemplate.updateFirst(
                staffQuery,
                staffUpdate,
                "daily_staff_summary"
        );

        if (result.getMatchedCount() == 0) {
            throw new IllegalStateException(
                    "Original staff summary not found: "
                            + staffIdentifier
            );
        }
    }

    private void adjustDailyItemSales(
            CompletedOrder order,
            OrderItem item,
            double quantityDelta
    ) {

        if (quantityDelta == 0.0) {
            return;
        }

        if (!StringUtils.hasText(item.getItemId())) {
            throw new IllegalStateException(
                    "Original item ID is missing"
            );
        }

        String hotelId = order.getHotelId();
        String checkoutDate = order.getCheckoutDate();

        if (!StringUtils.hasText(checkoutDate)) {
            throw new IllegalStateException(
                    "Original checkout date is missing"
            );
        }

        String itemDocId = hotelId + "_"
                + checkoutDate + "_ITEMS";

        Query itemQuery = new Query(
                Criteria.where("_id").is(itemDocId)
                        .and("restaurantId").is(hotelId)
                        .and("items").elemMatch(
                                Criteria.where("itemId")
                                        .is(item.getItemId().trim())
                                        .and("qty")
                                        .gte(Math.max(
                                                0.0,
                                                -quantityDelta
                                        ))
                        )
        );

        Update itemUpdate = new Update()
                .inc("totalQtySold", quantityDelta)
                .inc("items.$.qty", quantityDelta);

        var result = mongoTemplate.updateFirst(
                itemQuery,
                itemUpdate,
                "daily_item_summary"
        );

        if (result.getMatchedCount() == 0) {
            throw new IllegalStateException(
                    "Daily item summary missing or inconsistent: "
                            + item.getItemName()
            );
        }
    }

    /**
     * 11. EDIT COMPLETED ORDER (Strict Overrides, 7-Day Limit & Inventory Stock Sync)
     * Overwrites quantities directly across all multi-block sub-orders, saves historical billing totals,
     * adjusts inventory dynamically depending on item unit calculations,
     * and strictly restricts modifications to within 7 days of the checkout date.
     */
    /**
     * 11. EDIT COMPLETED ORDER (Strict Overrides, 7-Day Limit, Inventory Stock Sync & Dynamic Financial Mapping)
     * Overwrites quantities directly across all multi-block sub-orders, applies frontend financial values directly,
     * recalculates inner kitchen order totals dynamically, and syncs stock adjustments safely.
     */
    /**
     * 11. EDIT COMPLETED ORDER (Strict Overrides, 7-Day Limit, Inventory Stock Sync & Dynamic Financial Mapping)
     * Overwrites quantities directly across all multi-block sub-orders, applies frontend financial values directly,
     * recalculates inner kitchen order totals dynamically, and syncs stock adjustments safely.
     */
    @Caching(evict = {
            @CacheEvict(value = "dashboardStatsCache", key = "#hotelId"),
            @CacheEvict(value = "orderCache", key = "#hotelId + '-today'"),
            @CacheEvict(value = "orderCache", key = "#hotelId + '-week'"),
            @CacheEvict(value = "orderCache", key = "#hotelId + '-month'"),
            @CacheEvict(value = "orderCache", key = "#hotelId + '-year'"),
            @CacheEvict(value = "menuSummaryCache", key = "#hotelId"),
            @CacheEvict(value = "menuCache", key = "#hotelId")
    })
    @Transactional
    public Long editCompletedOrderDetails(
            String hotelId,
            String orderId,
            CompletedOrderEditDTO editDto
    ) {

        log.info(
                "[EDIT_ORDER] Hitting editCompletedOrderDetails for orderId: {}",
                orderId
        );

        // 1. Fetch original completed order
        CompletedOrder order = completeOrderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException(
                        "Completed order record not found"
                ));

        // 2. Validate hotel ownership
        if (!hotelId.equals(order.getHotelId())) {
            throw new RuntimeException(
                    "Unauthorized action on this resource workspace"
            );
        }

        // 3. Validate total payable before modifying anything
        if (editDto.getCustomTotalPayable() == null) {
            throw new RuntimeException(
                    "Total payable field value must be explicitly provided for this update operation."
            );
        }

        if (!Double.isFinite(editDto.getCustomTotalPayable())
                || editDto.getCustomTotalPayable() < 0) {

            throw new RuntimeException(
                    "Total payable must be a valid non-negative amount."
            );
        }

        // 4. Validate original checkout date and 7-day restriction
        if (!StringUtils.hasText(order.getCheckoutDate())) {
            throw new RuntimeException(
                    "Original checkout date is missing."
            );
        }

        try {

            java.time.LocalDate checkoutDate =
                    java.time.LocalDate.parse(
                            order.getCheckoutDate()
                    );

            java.time.LocalDate todayIST =
                    java.time.LocalDate.now(
                            java.time.ZoneId.of("Asia/Kolkata")
                    );

            if (checkoutDate.plusDays(7).isBefore(todayIST)) {

                throw new RuntimeException(
                        "Modification denied: This completed order is older than 7 days."
                );
            }

        } catch (java.time.format.DateTimeParseException e) {

            log.error(
                    "DATE_PARSE_ERROR: Failed to validate checkout timeline for order {}",
                    orderId,
                    e
            );

            throw new RuntimeException(
                    "Invalid original checkout date."
            );
        }

        // 5. Validate existing kitchen order snapshots
        if (order.getAllOrders() == null
                || order.getAllOrders().isEmpty()) {

            throw new RuntimeException(
                    "This completed order contains no inner order structural array elements"
            );
        }

        // 6. Store original financial values
        double oldTotalPayable = order.getTotalPayable() != null
                ? order.getTotalPayable()
                : 0.0;

        double finalTotalPayable =
                editDto.getCustomTotalPayable();

        // 7. Update item quantities, inventory, item sales,
        // prices, GST and subtotals
        if (editDto.getItems() != null
                && !editDto.getItems().isEmpty()) {

            for (CompletedOrderEditDTO.UpdatedItemPayload incomingItem
                    : editDto.getItems()) {

                if (incomingItem == null) {
                    continue;
                }

                String incomingId =
                        incomingItem.getItemId() != null
                                ? incomingItem.getItemId().trim()
                                : "";

                String incomingNameClean =
                        incomingItem.getItemName() != null
                                ? incomingItem.getItemName().trim()
                                : "";

                incomingNameClean =
                        incomingNameClean.contains("//")
                                ? incomingNameClean.split("//", 2)[0].trim()
                                : incomingNameClean;

                String finalIncomingName = incomingNameClean;

                // 7.1 Locate original completed order item
                OrderItem originalDbItem;

                if (StringUtils.hasText(incomingId)) {

                    originalDbItem = order.getAllOrders()
                            .stream()
                            .filter(ko ->
                                    ko != null
                                            && ko.getItems() != null
                            )
                            .flatMap(ko -> ko.getItems().stream())
                            .filter(item ->
                                    item != null
                                            && incomingId.equals(
                                            item.getItemId()
                                    )
                            )
                            .findFirst()
                            .orElseThrow(() ->
                                    new RuntimeException(
                                            "Item with id '" + incomingId
                                                    + "' does not exist in the original bill. "
                                                    + "Only modifications are allowed."
                                    )
                            );

                } else {

                    originalDbItem = order.getAllOrders()
                            .stream()
                            .filter(ko ->
                                    ko != null
                                            && ko.getItems() != null
                            )
                            .flatMap(ko -> ko.getItems().stream())
                            .filter(item -> {

                                if (item == null
                                        || item.getItemName() == null) {

                                    return false;
                                }

                                String cleanDbName =
                                        item.getItemName()
                                                .replaceAll("[\\r\\n]", "")
                                                .split("//", 2)[0]
                                                .trim()
                                                .toLowerCase(
                                                        java.util.Locale.ROOT
                                                );

                                String cleanPayloadName =
                                        finalIncomingName
                                                .replaceAll("[\\r\\n]", "")
                                                .trim()
                                                .toLowerCase(
                                                        java.util.Locale.ROOT
                                                );

                                return cleanDbName.equals(
                                        cleanPayloadName
                                );
                            })
                            .findFirst()
                            .orElseThrow(() ->
                                    new RuntimeException(
                                            "Item '" + finalIncomingName
                                                    + "' does not exist in the original bill. "
                                                    + "Only modifications are allowed."
                                    )
                            );
                }

                // 7.2 Adjust inventory and daily item sales
                if (incomingItem.getQuantity() != null) {

                    String oldQuantity =
                            originalDbItem.getQuantity();

                    String newQuantity =
                            incomingItem.getQuantity()
                                    .split("//", 2)[0]
                                    .trim()
                                    .toLowerCase(
                                            java.util.Locale.ROOT
                                    );

                    if (!StringUtils.hasText(newQuantity)) {
                        throw new RuntimeException(
                                "Quantity cannot be empty for item: "
                                        + originalDbItem.getItemName()
                        );
                    }

                    double oldQty =
                            parseSoldQuantity(oldQuantity);

                    double newQty =
                            parseSoldQuantity(newQuantity);

                    double quantityDelta = newQty - oldQty;

                    // Adjust available inventory stock.
                    // Also handles changes in measurement units.
                    adjustCompletedOrderStock(
                            hotelId,
                            originalDbItem,
                            oldQuantity,
                            newQuantity
                    );

                    // Adjust original date-wise item sales
                    if (quantityDelta != 0.0) {

                        adjustDailyItemSales(
                                order,
                                originalDbItem,
                                quantityDelta
                        );
                    }

                    log.info(
                            "[EDIT_ORDER] Item: {}, Old Quantity: {}, New Quantity: {}, Delta: {}",
                            originalDbItem.getItemName(),
                            oldQty,
                            newQty,
                            quantityDelta
                    );

                    // Update actual completed order quantity
                    originalDbItem.setQuantity(newQuantity);
                }

                // 7.3 Update item price
                if (incomingItem.getPrice() != null) {

                    originalDbItem.setPrice(
                            incomingItem.getPrice()
                    );
                }

                // 7.4 Update item unit
                if (incomingItem.getUnit() != null) {

                    originalDbItem.setUnit(
                            incomingItem.getUnit()
                    );
                }

                // 7.5 Update item-level GST
                if (incomingItem.getGst() != null) {

                    originalDbItem.setGst(
                            incomingItem.getGst()
                    );
                }

                // 7.6 Update pre-subtotal
                if (incomingItem.getPreSubTotal() != null) {

                    originalDbItem.setPreSubTotal(
                            incomingItem.getPreSubTotal()
                    );

                } else if (incomingItem.getSubTotal() != null) {

                    originalDbItem.setPreSubTotal(
                            incomingItem.getSubTotal()
                    );
                }

                // 7.7 Update subtotal
                if (incomingItem.getSubTotal() != null) {

                    originalDbItem.setSubTotal(
                            incomingItem.getSubTotal()
                    );
                }
            }
        }

        // 8. Recalculate kitchen order snapshot totals
        for (KitchenOrderSnapshot subOrder
                : order.getAllOrders()) {

            if (subOrder != null
                    && subOrder.getItems() != null) {

                double computedBlockTotal =
                        subOrder.getItems()
                                .stream()
                                .filter(java.util.Objects::nonNull)
                                .mapToDouble(item ->
                                        item.getSubTotal() != null
                                                ? item.getSubTotal()
                                                : 0.0
                                )
                                .sum();

                subOrder.setTotalAmount(computedBlockTotal);
            }
        }

        // 9. Apply top-level financial updates
        if (editDto.getGrandTotal() != null) {

            order.setGrandTotal(
                    editDto.getGrandTotal()
            );
        }

        if (editDto.getDiscountAmount() != null) {

            order.setDiscountAmount(
                    editDto.getDiscountAmount()
            );
        }

        if (editDto.getDiscountPercent() != null) {

            order.setDiscountPercent(
                    editDto.getDiscountPercent()
            );
        }

        // 10. Update GST breakdown array
        if (editDto.getGsttype() != null) {

            order.setGsttype(
                    editDto.getGsttype()
            );
        }

        // 11. Update previous and current payable amount
        order.setLastTotalPayable(oldTotalPayable);
        order.setTotalPayable(finalTotalPayable);

        // 12. Calculate financial difference
        double financialDelta =
                finalTotalPayable - oldTotalPayable;

        if (financialDelta != 0.0) {

            // 12.1 Update customer purchase history
            if (StringUtils.hasText(order.getCustomerMobile())
                    && !"0000000000".equals(
                    order.getCustomerMobile()
            )) {

                Query customerQuery = new Query(
                        Criteria.where("hotelId")
                                .is(hotelId)
                                .and("customerMobile")
                                .is(order.getCustomerMobile())
                );

                Update customerUpdate = new Update()
                        .inc(
                                "totalAmountPaid",
                                financialDelta
                        );

                mongoTemplate.updateFirst(
                        customerQuery,
                        customerUpdate,
                        CustomerDetails.class
                );
            }

            // 12.2 Update original employee's sales
            // and restaurant total collection
            adjustDailyStaffSales(
                    order,
                    financialDelta
            );

            log.info(
                    "[EDIT_ORDER] Staff sales adjusted. Order: {}, Employee: {}, Old Amount: {}, New Amount: {}, Delta: {}",
                    orderId,
                    order.getCheckoutBy(),
                    oldTotalPayable,
                    finalTotalPayable,
                    financialDelta
            );
        }

        // 13. Update sales synchronization version
        long version =
                versionService.bumpSalesAndGet(hotelId);

        order.setUpdatedAt(version);

        // 14. Save updated completed order
        completeOrderRepository.save(order);

        log.info(
                "[EDIT_ORDER] CompletedOrder updated successfully for orderId: {}",
                orderId
        );

        return version;
    }

    public List<InventoryItemsResponse> getOrderInventoryDetails(String hotelId, String orderId) {
        // 1. Fetch the master bill tracking instance
        CompletedOrder order = completeOrderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Completed order history record not found"));

        // Tenant protection gate
        if (!order.getHotelId().equals(hotelId)) {
            throw new RuntimeException("Unauthorized resource isolation space query rejected");
        }

        if (order.getAllOrders() == null || order.getAllOrders().isEmpty()) {
            return Collections.emptyList();
        }

        // 2. Extract all items from all order blocks
        List<OrderItem> allOrderedItems = order.getAllOrders().stream()
                .filter(subOrderBlock -> subOrderBlock != null && subOrderBlock.getItems() != null)
                .flatMap(subOrderBlock -> subOrderBlock.getItems().stream())
                .collect(Collectors.toList());

        if (allOrderedItems.isEmpty()) {
            return Collections.emptyList();
        }

        List<InventoryItemsResponse> targetDetailsList = new ArrayList<>();

        // 3. Loop through all items
        for (OrderItem item : allOrderedItems) {
            boolean foundInMenu = false;

            // CASE A: Has valid itemId and not EXTERNAL — fetch from menu_items by explicit ID
            if (item.getItemId() != null
                    && !item.getItemId().trim().isEmpty()
                    && !item.getItemId().equals("EXTERNAL")) {

                Query menuQuery = new Query(Criteria.where("_id").is(item.getItemId()));
                MenuItem menuItem =
                        mongoTemplate.findOne(menuQuery, MenuItem.class, "menu_items");

                if (menuItem != null) {
                    targetDetailsList.add(InventoryItemsResponse.builder()
                            .name(menuItem.getName())
                            .price(String.valueOf(menuItem.getPrice()))
                            .quantity(menuItem.getQuantity())
                            .unit(menuItem.getUnit() != null ? menuItem.getUnit() : menuItem.getTotalquantityUnit())
                            .gstPercent(menuItem.getGstPercent())
                            .isPresent(true)
                            .build());
                    foundInMenu = true;
                }
            }

            // 🌟 FALLBACK CASE: If lookup by ID skipped or returned null, fall back to case-insensitive name mapping
            if (!foundInMenu && item.getItemName() != null) {
                String sanitizedName = item.getItemName().trim();
                Query nameQuery = new Query(Criteria.where("hotelId").is(hotelId)
                        .and("name").regex("^" + java.util.regex.Pattern.quote(sanitizedName) + "$", "i"));

                MenuItem menuItem =
                        mongoTemplate.findOne(nameQuery, MenuItem.class, "menu_items");

                if (menuItem != null) {
                    targetDetailsList.add(InventoryItemsResponse.builder()
                            .name(menuItem.getName())
                            .price(String.valueOf(menuItem.getPrice()))
                            .quantity(menuItem.getQuantity())
                            .unit(menuItem.getUnit() != null ? menuItem.getUnit() : menuItem.getTotalquantityUnit())
                            .isPresent(true)
                            .build());
                    foundInMenu = true;
                }
            }

            // CASE B: Not found in menu catalog by ID or Name — return fallback placeholder state
            if (!foundInMenu) {
                targetDetailsList.add(InventoryItemsResponse.builder()
                        .name(item.getItemName() != null ? item.getItemName() : "Unknown Item")
                        .isPresent(false)
                        .build());
            }
        }

        return targetDetailsList;
    }
}