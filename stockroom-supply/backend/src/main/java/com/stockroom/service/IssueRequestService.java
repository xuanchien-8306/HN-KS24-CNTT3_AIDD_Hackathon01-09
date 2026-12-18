package com.stockroom.service;

import com.stockroom.dto.CreateIssueRequest;
import com.stockroom.exception.ApiException;
import com.stockroom.model.DeliveryType;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
import com.stockroom.model.QuantityIncreaseLog;
import com.stockroom.model.RequestStatus;
import com.stockroom.repository.IssueRequestRepository;
import com.stockroom.repository.MaterialRepository;
import com.stockroom.repository.QuantityIncreaseLogRepository;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IssueRequestService {
  public static final int MAX_INCREASE_COUNT = 3;
  public static final int MAX_ADDED_UNITS = 60;
  public static final int FULL_PRICE_UNITS = 20;
  public static final int SECOND_TIER_LAST_UNIT = 40;
  public static final int MIN_HANDLING_FEE = 10_000;
  public static final int DOOR_DELIVERY_FEE = 30_000;
  public static final int FREE_DOOR_DELIVERY_THRESHOLD = 1_500_000;

  private final IssueRequestRepository issueRequestRepository;
  private final MaterialRepository materialRepository;
  private final QuantityIncreaseLogRepository quantityIncreaseLogRepository;
  private final String configuredToday;

  public IssueRequestService(
      IssueRequestRepository issueRequestRepository,
      MaterialRepository materialRepository,
      QuantityIncreaseLogRepository quantityIncreaseLogRepository,
      @Value("${stockroom.today:2026-12-18}") String configuredToday) {
    this.issueRequestRepository = issueRequestRepository;
    this.materialRepository = materialRepository;
    this.quantityIncreaseLogRepository = quantityIncreaseLogRepository;
    this.configuredToday = configuredToday;
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  public YearMonth parseStrictMonth(String rawMonth, String fieldName) {
    if (rawMonth == null || !rawMonth.matches("^\\d{4}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM month");
    }
    try {
      return YearMonth.parse(rawMonth);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid month");
    }
  }

  public List<Material> listMaterials() {
    return materialRepository.findAllByOrderByIdAsc();
  }

  public List<IssueRequest> listRequests(String statusFilter, String monthFilter) {
    RequestStatus status = null;
    if (statusFilter != null && !statusFilter.isEmpty()) {
      try {
        status = RequestStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid status filter");
      }
    }
    YearMonth month = null;
    if (monthFilter != null && !monthFilter.isEmpty()) {
      month = parseStrictMonth(monthFilter, "month");
    }

    List<IssueRequest> requests = issueRequestRepository.findAllByOrderByIdAsc();
    if (status != null) {
      final RequestStatus targetStatus = status;
      requests = requests.stream().filter(r -> r.getStatus() == targetStatus).toList();
    }
    if (month != null) {
      final YearMonth targetMonth = month;
      requests = requests.stream()
          .filter(r -> YearMonth.from(r.getNeededDate()).equals(targetMonth))
          .toList();
    }
    return requests;
  }

  public static int calculateIncreaseFee(int unitPrice, int addedUnits) {
    int fullPriceUnits = Math.min(addedUnits, FULL_PRICE_UNITS);
    int secondTierUnits = Math.min(
        Math.max(addedUnits - FULL_PRICE_UNITS, 0),
        SECOND_TIER_LAST_UNIT - FULL_PRICE_UNITS);
    int thirdTierUnits = Math.max(addedUnits - SECOND_TIER_LAST_UNIT, 0);
    return unitPrice * fullPriceUnits
        + (int) Math.round(unitPrice * 0.9 * secondTierUnits)
        + (int) Math.round(unitPrice * 0.8 * thirdTierUnits);
  }

  private IssueRequest findRequest(Long requestId) {
    return issueRequestRepository.findById(requestId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request not found"));
  }

  public Map<String, Object> getRequestDetail(Long requestId) {
    IssueRequest request = findRequest(requestId);
    List<QuantityIncreaseLog> history =
        quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(requestId);
    return Map.of("request", request, "history", history);
  }

  public IssueRequest createRequest(CreateIssueRequest payload) {
    if (payload == null || payload.getDepartmentName() == null || payload.getDepartmentName().isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "departmentName is required");
    }
    if (payload.getMaterialId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "materialId is required");
    }
    Material material = materialRepository.findById(payload.getMaterialId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Material not found"));
    LocalDate neededDate = parseStrictDate(payload.getNeededDate(), "neededDate");
    if (neededDate.isBefore(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "neededDate cannot be in the past");
    }
    Integer quantity = payload.getQuantity();
    if (quantity == null || quantity < 1) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "quantity must be a whole number >= 1");
    }
    if (quantity % material.getPackSize() != 0) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "quantity must be a multiple of the pack size (" + material.getPackSize() + ")");
    }
    if (quantity > material.getStockQuantity()) {
      throw new ApiException(HttpStatus.CONFLICT, "Not enough stock for this material");
    }

    IssueRequest request = new IssueRequest();
    request.setMaterial(material);
    request.setDepartmentName(payload.getDepartmentName().trim());
    request.setNeededDate(neededDate);
    request.setQuantity(quantity);
    request.setUnitPrice(material.getUnitPrice());
    request.setBaseAmount(quantity * material.getUnitPrice());
    request.setStatus(RequestStatus.PENDING);
    return issueRequestRepository.save(request);
  }

  public IssueRequest approveRequest(Long requestId) {
    IssueRequest request = findRequest(requestId);
    if (request.getStatus() != RequestStatus.PENDING) {
      throw new ApiException(HttpStatus.CONFLICT, "Only PENDING requests can be approved");
    }
    if (request.getNeededDate().isBefore(getToday())) {
      throw new ApiException(HttpStatus.CONFLICT, "The needed date has passed");
    }
    request.setStatus(RequestStatus.APPROVED);
    return issueRequestRepository.save(request);
  }

  @Transactional
  public Map<String, Object> increaseQuantity(Long requestId, Integer newQuantity) {
    if (newQuantity == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newQuantity is required");
    }
    IssueRequest request = findRequest(requestId);
    if (request.getStatus() != RequestStatus.PENDING && request.getStatus() != RequestStatus.APPROVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only PENDING or APPROVED requests can be increased");
    }
    int oldQuantity = request.getQuantity();
    if (newQuantity <= oldQuantity) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newQuantity must be greater than the current quantity");
    }
    int addedUnits = newQuantity - oldQuantity;
    if (addedUnits > MAX_ADDED_UNITS) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "One increase adds at most 60 units");
    }
    Material material = request.getMaterial();
    if (newQuantity % material.getPackSize() != 0) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "newQuantity must be a multiple of the pack size (" + material.getPackSize() + ")");
    }
    LocalDate today = getToday();
    if (request.getNeededDate().isBefore(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "The needed date has passed");
    }
    if (request.getModifyCount() >= MAX_INCREASE_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum increase limit (3) reached");
    }
    if (newQuantity > material.getStockQuantity()) {
      throw new ApiException(HttpStatus.CONFLICT, "Not enough stock for the new quantity");
    }

    int fee = calculateIncreaseFee(request.getUnitPrice(), addedUnits);
    request.setQuantity(newQuantity);
    request.setModifyCount(request.getModifyCount() + 1);
    request.setAddedAmount(request.getAddedAmount() + fee);
    IssueRequest saved = issueRequestRepository.save(request);

    QuantityIncreaseLog log = new QuantityIncreaseLog();
    log.setRequestId(requestId);
    log.setOldQuantity(oldQuantity);
    log.setNewQuantity(newQuantity);
    log.setAddedQuantity(addedUnits);
    log.setFee(fee);
    log.setCreatedAt(today);
    quantityIncreaseLogRepository.save(log);

    List<QuantityIncreaseLog> history =
        quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(requestId);
    return Map.of("request", saved, "fee", fee, "history", history);
  }

  public static int calculateHandlingFee(int subtotal) {
    long twoPercentFloored = (((long) subtotal * 2L) / 100_000L) * 1_000L;
    return (int) Math.max(MIN_HANDLING_FEE, twoPercentFloored);
  }

  public static int calculateDeliveryFee(DeliveryType deliveryType, int subtotal) {
    if (deliveryType == DeliveryType.DOOR && subtotal < FREE_DOOR_DELIVERY_THRESHOLD) {
      return DOOR_DELIVERY_FEE;
    }
    return 0;
  }

  private DeliveryType parseDeliveryType(String rawDeliveryType) {
    if (rawDeliveryType == null || rawDeliveryType.isBlank()) {
      return DeliveryType.PICKUP;
    }
    try {
      return DeliveryType.valueOf(rawDeliveryType.trim());
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "deliveryType must be PICKUP or DOOR");
    }
  }

  @Transactional
  public IssueRequest issueRequest(Long requestId, String rawDeliveryType) {
    DeliveryType deliveryType = parseDeliveryType(rawDeliveryType);
    IssueRequest request = findRequest(requestId);
    if (request.getStatus() != RequestStatus.APPROVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only APPROVED requests can be issued");
    }
    Material material = materialRepository.findByIdForUpdate(request.getMaterial().getId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Material not found"));
    if (request.getQuantity() > material.getStockQuantity()) {
      throw new ApiException(HttpStatus.CONFLICT, "Not enough stock to issue this request");
    }

    int subtotal = request.getBaseAmount() + request.getAddedAmount();
    int handlingFee = calculateHandlingFee(subtotal);
    int deliveryFee = calculateDeliveryFee(deliveryType, subtotal);
    int totalAmount = subtotal + handlingFee + deliveryFee;

    material.setStockQuantity(material.getStockQuantity() - request.getQuantity());
    materialRepository.save(material);

    request.setMaterial(material);
    request.setDeliveryType(deliveryType);
    request.setHandlingFee(handlingFee);
    request.setDeliveryFee(deliveryFee);
    request.setTotalAmount(totalAmount);
    request.setStatus(RequestStatus.ISSUED);
    request.setIssuedDate(getToday());
    return issueRequestRepository.save(request);
  }

  public Map<String, Object> getMonthlyReport(String rawMonth) {
    YearMonth targetMonth = parseStrictMonth(rawMonth, "month");
    List<IssueRequest> issuedInMonth = issueRequestRepository.findAllByOrderByIdAsc().stream()
        .filter(r -> r.getStatus() == RequestStatus.ISSUED
            && r.getIssuedDate() != null
            && YearMonth.from(r.getIssuedDate()).equals(targetMonth))
        .toList();

    List<Map<String, Object>> byCategory = new ArrayList<>();
    int totalRequests = 0;
    int totalQuantity = 0;
    int totalAmount = 0;

    for (MaterialCategory category : MaterialCategory.values()) {
      int catCount = 0;
      int catQuantity = 0;
      int catAmount = 0;
      for (IssueRequest r : issuedInMonth) {
        if (r.getMaterial().getCategory() == category) {
          catCount++;
          catQuantity += r.getQuantity();
          catAmount += r.getTotalAmount();
        }
      }
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("category", category.name());
      row.put("requestCount", catCount);
      row.put("totalQuantity", catQuantity);
      row.put("totalAmount", catAmount);
      byCategory.add(row);

      totalRequests += catCount;
      totalQuantity += catQuantity;
      totalAmount += catAmount;
    }

    Map<String, Object> report = new LinkedHashMap<>();
    report.put("month", targetMonth.toString());
    report.put("totalRequests", totalRequests);
    report.put("totalQuantity", totalQuantity);
    report.put("totalAmount", totalAmount);
    report.put("byCategory", byCategory);
    return report;
  }
}
