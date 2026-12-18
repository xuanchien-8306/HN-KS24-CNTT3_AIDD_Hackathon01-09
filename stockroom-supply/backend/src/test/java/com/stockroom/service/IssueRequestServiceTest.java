package com.stockroom.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class IssueRequestServiceTest {

  private static final String TODAY = "2026-12-18";

  @Mock private IssueRequestRepository issueRequestRepository;
  @Mock private MaterialRepository materialRepository;
  @Mock private QuantityIncreaseLogRepository quantityIncreaseLogRepository;

  private IssueRequestService service;

  @BeforeEach
  void setUp() {
    service =
        new IssueRequestService(
            issueRequestRepository, materialRepository, quantityIncreaseLogRepository, TODAY);
  }

  private Material buildMaterial(Long id, int packSize, int unitPrice, int stockQuantity) {
    Material m = new Material();
    m.setId(id);
    m.setName("Test Material " + id);
    m.setCategory(MaterialCategory.OFFICE);
    m.setUnit("cai");
    m.setPackSize(packSize);
    m.setUnitPrice(unitPrice);
    m.setStockQuantity(stockQuantity);
    return m;
  }

  private IssueRequest buildRequest(
      Long id, Material material, LocalDate neededDate, int quantity, RequestStatus status) {
    IssueRequest r = new IssueRequest();
    r.setId(id);
    r.setMaterial(material);
    r.setDepartmentName("Ke toan");
    r.setNeededDate(neededDate);
    r.setQuantity(quantity);
    r.setUnitPrice(material.getUnitPrice());
    r.setBaseAmount(quantity * material.getUnitPrice());
    r.setStatus(status);
    return r;
  }

  @Test
  void createRequest_validPackSize_succeeds() {
    Material pen = buildMaterial(2L, 10, 4000, 300);
    when(materialRepository.findById(2L)).thenReturn(Optional.of(pen));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    CreateIssueRequest payload = new CreateIssueRequest();
    payload.setMaterialId(2L);
    payload.setDepartmentName("Nhan su");
    payload.setNeededDate("2026-12-24");
    payload.setQuantity(30);

    IssueRequest created = service.createRequest(payload);
    assertEquals(30, created.getQuantity());
    assertEquals(120000, created.getBaseAmount());
    assertEquals(RequestStatus.PENDING, created.getStatus());
  }

  @Test
  void createRequest_invalidPackSize_throws400() {
    Material pen = buildMaterial(2L, 10, 4000, 300);
    when(materialRepository.findById(2L)).thenReturn(Optional.of(pen));

    CreateIssueRequest payload = new CreateIssueRequest();
    payload.setMaterialId(2L);
    payload.setDepartmentName("Nhan su");
    payload.setNeededDate("2026-12-24");
    payload.setQuantity(25);

    ApiException ex = assertThrows(ApiException.class, () -> service.createRequest(payload));
    assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void listRequests_filterByMonth_matchesYearAndMonthOnly() {
    Material m = buildMaterial(1L, 5, 72000, 150);
    IssueRequest dec2026Pending = buildRequest(1L, m, LocalDate.of(2026, 12, 18), 20, RequestStatus.PENDING);
    IssueRequest dec2026Approved = buildRequest(4L, m, LocalDate.of(2026, 12, 21), 10, RequestStatus.APPROVED);
    IssueRequest jan2027 = buildRequest(9L, m, LocalDate.of(2027, 1, 5), 30, RequestStatus.APPROVED);
    IssueRequest dec2025 = buildRequest(20L, m, LocalDate.of(2025, 12, 10), 50, RequestStatus.ISSUED);

    when(issueRequestRepository.findAllByOrderByIdAsc())
        .thenReturn(List.of(dec2026Pending, dec2026Approved, jan2027, dec2025));

    List<IssueRequest> dec2026Only = service.listRequests(null, "2026-12");
    assertEquals(2, dec2026Only.size());
    assertEquals(List.of(1L, 4L), dec2026Only.stream().map(IssueRequest::getId).toList());
  }

  @Test
  void listRequests_filterByMonthAndStatus_combinesBoth() {
    Material m = buildMaterial(1L, 5, 72000, 150);
    IssueRequest dec2026Pending = buildRequest(1L, m, LocalDate.of(2026, 12, 18), 20, RequestStatus.PENDING);
    IssueRequest dec2026Approved = buildRequest(4L, m, LocalDate.of(2026, 12, 21), 10, RequestStatus.APPROVED);
    IssueRequest jan2027Approved = buildRequest(9L, m, LocalDate.of(2027, 1, 5), 30, RequestStatus.APPROVED);

    when(issueRequestRepository.findAllByOrderByIdAsc())
        .thenReturn(List.of(dec2026Pending, dec2026Approved, jan2027Approved));

    List<IssueRequest> result = service.listRequests("APPROVED", "2026-12");
    assertEquals(1, result.size());
    assertEquals(4L, result.get(0).getId());
  }

  @Test
  void listRequests_invalidMonth_throws400() {
    for (String badMonth : List.of("2026-13", "2026-00", "2026-2", "2026/12", "invalid")) {
      ApiException ex = assertThrows(ApiException.class, () -> service.listRequests(null, badMonth));
      assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus(), "Expected 400 for month=" + badMonth);
    }
  }

  @Test
  void approveRequest_pendingWithNeededDateToday_succeedsAndDoesNotReduceStock() {
    Material m = buildMaterial(1L, 5, 72000, 10);
    // quantity (20) > stockQuantity (10) to verify approve neither checks nor deducts stock
    IssueRequest req = buildRequest(1L, m, LocalDate.of(2026, 12, 18), 20, RequestStatus.PENDING);
    when(issueRequestRepository.findById(1L)).thenReturn(Optional.of(req));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    IssueRequest approved = service.approveRequest(1L);
    assertEquals(RequestStatus.APPROVED, approved.getStatus());
    assertEquals(10, m.getStockQuantity());
    verify(materialRepository, never()).save(any());
  }

  @Test
  void approveRequest_pastNeededDate_throws409() {
    Material m = buildMaterial(4L, 4, 52000, 60);
    IssueRequest req = buildRequest(3L, m, LocalDate.of(2026, 12, 17), 8, RequestStatus.PENDING);
    when(issueRequestRepository.findById(3L)).thenReturn(Optional.of(req));

    ApiException ex = assertThrows(ApiException.class, () -> service.approveRequest(3L));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void approveRequest_nonPendingStatus_throws409() {
    Material m = buildMaterial(7L, 1, 250000, 25);
    for (RequestStatus status : List.of(RequestStatus.APPROVED, RequestStatus.ISSUED, RequestStatus.REJECTED)) {
      IssueRequest req = buildRequest(4L, m, LocalDate.of(2026, 12, 21), 10, status);
      when(issueRequestRepository.findById(4L)).thenReturn(Optional.of(req));

      ApiException ex = assertThrows(ApiException.class, () -> service.approveRequest(4L));
      assertEquals(HttpStatus.CONFLICT, ex.getStatus(), "Expected 409 for status=" + status);
    }
  }

  @Test
  void approveRequest_notFound_throws404() {
    when(issueRequestRepository.findById(999L)).thenReturn(Optional.empty());

    ApiException ex = assertThrows(ApiException.class, () -> service.approveRequest(999L));
    assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
  }

  @Test
  void calculateIncreaseFee_allThreeTiers_correct() {
    assertEquals(10 * 72000, IssueRequestService.calculateIncreaseFee(72000, 10));
    assertEquals(20 * 4000 + 10 * 3600, IssueRequestService.calculateIncreaseFee(4000, 30));
    assertEquals(276000, IssueRequestService.calculateIncreaseFee(6000, 50));
    assertEquals(20 * 6000 + 20 * 5400 + 20 * 4800, IssueRequestService.calculateIncreaseFee(6000, 60));
  }

  @Test
  void increaseQuantity_usesRequestUnitPriceNotMaterialUnitPrice_andKeepsStockAndStatus() {
    Material m = buildMaterial(5L, 10, 99999, 400); // material price changed to 99999
    IssueRequest req = buildRequest(5L, m, LocalDate.of(2026, 12, 18), 100, RequestStatus.APPROVED);
    req.setUnitPrice(6000); // original request snapshot price

    when(issueRequestRepository.findById(5L)).thenReturn(Optional.of(req));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.save(any(QuantityIncreaseLog.class)))
        .thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(5L)).thenReturn(List.of());

    Map<String, Object> result = service.increaseQuantity(5L, 150);
    assertEquals(276000, result.get("fee"));
    assertEquals(150, req.getQuantity());
    assertEquals(1, req.getModifyCount());
    assertEquals(276000, req.getAddedAmount());
    assertEquals(RequestStatus.APPROVED, req.getStatus());
    assertEquals(400, m.getStockQuantity());
    verify(materialRepository, never()).save(any());
    verify(quantityIncreaseLogRepository, times(1)).save(any(QuantityIncreaseLog.class));
  }

  @Test
  void increaseQuantity_equalToStock_succeeds() {
    Material m = buildMaterial(7L, 1, 250000, 25);
    IssueRequest req = buildRequest(4L, m, LocalDate.of(2026, 12, 21), 10, RequestStatus.APPROVED);

    when(issueRequestRepository.findById(4L)).thenReturn(Optional.of(req));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(4L)).thenReturn(List.of());

    Map<String, Object> result = service.increaseQuantity(4L, 25);
    assertEquals(15 * 250000, result.get("fee"));
    assertEquals(25, req.getQuantity());
  }

  @Test
  void increaseQuantity_overStock_throws409_andDoesNotMutate() {
    Material m = buildMaterial(7L, 1, 250000, 25);
    IssueRequest req = buildRequest(4L, m, LocalDate.of(2026, 12, 21), 10, RequestStatus.APPROVED);
    when(issueRequestRepository.findById(4L)).thenReturn(Optional.of(req));

    ApiException ex = assertThrows(ApiException.class, () -> service.increaseQuantity(4L, 26));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    assertEquals(10, req.getQuantity());
    assertEquals(0, req.getModifyCount());
    assertEquals(0, req.getAddedAmount());
    verify(issueRequestRepository, never()).save(any());
    verify(quantityIncreaseLogRepository, never()).save(any());
  }

  @Test
  void increaseQuantity_fourthAttempt_throws409() {
    Material m = buildMaterial(5L, 10, 6000, 400);
    IssueRequest req = buildRequest(7L, m, LocalDate.of(2026, 12, 29), 60, RequestStatus.PENDING);
    req.setModifyCount(3);
    when(issueRequestRepository.findById(7L)).thenReturn(Optional.of(req));

    ApiException ex = assertThrows(ApiException.class, () -> service.increaseQuantity(7L, 70));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void increaseQuantity_validationErrors_throwExpectedStatuses() {
    Material m = buildMaterial(2L, 10, 4000, 300);
    IssueRequest pending = buildRequest(2L, m, LocalDate.of(2026, 12, 22), 50, RequestStatus.PENDING);
    when(issueRequestRepository.findById(2L)).thenReturn(Optional.of(pending));

    // null newQuantity -> 400
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.increaseQuantity(2L, null)).getStatus());
    // <= current -> 400
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.increaseQuantity(2L, 50)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.increaseQuantity(2L, 40)).getStatus());
    // > 60 added -> 400
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.increaseQuantity(2L, 120)).getStatus());
    // bad packSize -> 400
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.increaseQuantity(2L, 55)).getStatus());

    // not found -> 404
    when(issueRequestRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND,
        assertThrows(ApiException.class, () -> service.increaseQuantity(999L, 60)).getStatus());

    // past neededDate -> 409
    IssueRequest past = buildRequest(3L, m, LocalDate.of(2026, 12, 17), 50, RequestStatus.PENDING);
    when(issueRequestRepository.findById(3L)).thenReturn(Optional.of(past));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.increaseQuantity(3L, 60)).getStatus());

    // ISSUED / REJECTED -> 409
    for (RequestStatus status : List.of(RequestStatus.ISSUED, RequestStatus.REJECTED)) {
      IssueRequest closed = buildRequest(11L, m, LocalDate.of(2026, 12, 22), 50, status);
      when(issueRequestRepository.findById(11L)).thenReturn(Optional.of(closed));
      assertEquals(HttpStatus.CONFLICT,
          assertThrows(ApiException.class, () -> service.increaseQuantity(11L, 60)).getStatus());
    }
  }

  @Test
  void calculateHandlingAndDeliveryFee_matchesExactRules() {
    assertEquals(24_000, IssueRequestService.calculateHandlingFee(1_234_000));
    assertEquals(10_000, IssueRequestService.calculateHandlingFee(420_000));
    assertEquals(30_000, IssueRequestService.calculateHandlingFee(1_500_000));

    assertEquals(0, IssueRequestService.calculateDeliveryFee(DeliveryType.PICKUP, 500_000));
    assertEquals(30_000, IssueRequestService.calculateDeliveryFee(DeliveryType.DOOR, 1_499_999));
    assertEquals(0, IssueRequestService.calculateDeliveryFee(DeliveryType.DOOR, 1_500_000));
  }

  @Test
  void issueRequest_defaultPickupAndDoorThreshold_deductsStockAndSetsFields() {
    Material m = buildMaterial(7L, 1, 250_000, 25);
    IssueRequest req = buildRequest(4L, m, LocalDate.of(2026, 12, 21), 6, RequestStatus.APPROVED);
    // subtotal = 6 * 250,000 = 1,500,000 -> DOOR free, handlingFee = 30,000, total = 1,530,000
    when(issueRequestRepository.findById(4L)).thenReturn(Optional.of(req));
    when(materialRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(m));
    when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    IssueRequest issued = service.issueRequest(4L, "DOOR");
    assertEquals(RequestStatus.ISSUED, issued.getStatus());
    assertEquals(DeliveryType.DOOR, issued.getDeliveryType());
    assertEquals(30_000, issued.getHandlingFee());
    assertEquals(0, issued.getDeliveryFee());
    assertEquals(1_530_000, issued.getTotalAmount());
    assertEquals(LocalDate.of(2026, 12, 18), issued.getIssuedDate());
    assertEquals(19, m.getStockQuantity());

    // Null deliveryType defaults to PICKUP
    Material m2 = buildMaterial(5L, 10, 6_000, 400);
    IssueRequest req2 = buildRequest(5L, m2, LocalDate.of(2026, 12, 23), 70, RequestStatus.APPROVED);
    // subtotal = 420,000 -> min handlingFee = 10,000, PICKUP deliveryFee = 0, total = 430,000
    when(issueRequestRepository.findById(5L)).thenReturn(Optional.of(req2));
    when(materialRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(m2));

    IssueRequest issued2 = service.issueRequest(5L, null);
    assertEquals(DeliveryType.PICKUP, issued2.getDeliveryType());
    assertEquals(10_000, issued2.getHandlingFee());
    assertEquals(0, issued2.getDeliveryFee());
    assertEquals(430_000, issued2.getTotalAmount());
    assertEquals(330, m2.getStockQuantity());
  }

  @Test
  void issueRequest_insufficientStock_throws409_andKeepsEverythingUnchanged() {
    Material m = buildMaterial(6L, 2, 18_000, 30);
    IssueRequest req = buildRequest(8L, m, LocalDate.of(2026, 12, 24), 40, RequestStatus.APPROVED);
    when(issueRequestRepository.findById(8L)).thenReturn(Optional.of(req));
    when(materialRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(m));

    ApiException ex = assertThrows(ApiException.class, () -> service.issueRequest(8L, "PICKUP"));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    assertEquals(RequestStatus.APPROVED, req.getStatus());
    assertEquals(40, req.getQuantity());
    assertEquals(0, req.getHandlingFee());
    assertEquals(0, req.getDeliveryFee());
    assertEquals(0, req.getTotalAmount());
    assertNull(req.getIssuedDate());
    assertEquals(30, m.getStockQuantity());
    verify(materialRepository, never()).save(any());
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void issueRequest_invalidDeliveryTypeAndStatusAndNotFound() {
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.issueRequest(4L, "EXPRESS")).getStatus());

    when(issueRequestRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND,
        assertThrows(ApiException.class, () -> service.issueRequest(999L, "PICKUP")).getStatus());

    Material m = buildMaterial(1L, 5, 72_000, 150);
    for (RequestStatus status : List.of(RequestStatus.PENDING, RequestStatus.ISSUED, RequestStatus.REJECTED)) {
      IssueRequest r = buildRequest(1L, m, LocalDate.of(2026, 12, 18), 20, status);
      when(issueRequestRepository.findById(1L)).thenReturn(Optional.of(r));
      assertEquals(HttpStatus.CONFLICT,
          assertThrows(ApiException.class, () -> service.issueRequest(1L, "PICKUP")).getStatus());
    }
  }

  @Test
  @SuppressWarnings("unchecked")
  void getMonthlyReport_alwaysReturnsThreeCategories_andFiltersByIssuedDateYearAndMonth() {
    Material office = buildMaterial(1L, 5, 72_000, 150);
    office.setCategory(MaterialCategory.OFFICE);
    Material it = buildMaterial(7L, 1, 250_000, 25);
    it.setCategory(MaterialCategory.IT);

    // ISSUED in 2026-12 (neededDate in 2026-11, issuedDate in 2026-12 -> MUST be included)
    IssueRequest included = buildRequest(13L, office, LocalDate.of(2026, 11, 30), 40, RequestStatus.ISSUED);
    included.setIssuedDate(LocalDate.of(2026, 12, 2));
    included.setTotalAmount(2_937_000);

    // ISSUED in 2025-12 -> MUST NOT be included
    IssueRequest prevYear = buildRequest(20L, office, LocalDate.of(2025, 12, 10), 50, RequestStatus.ISSUED);
    prevYear.setIssuedDate(LocalDate.of(2025, 12, 10));
    prevYear.setTotalAmount(3_672_000);

    // APPROVED in 2026-12 -> MUST NOT be included
    IssueRequest notIssued = buildRequest(4L, it, LocalDate.of(2026, 12, 21), 10, RequestStatus.APPROVED);

    when(issueRequestRepository.findAllByOrderByIdAsc()).thenReturn(List.of(included, prevYear, notIssued));

    Map<String, Object> report = service.getMonthlyReport("2026-12");
    assertEquals("2026-12", report.get("month"));
    assertEquals(1, report.get("totalRequests"));
    assertEquals(40, report.get("totalQuantity"));
    assertEquals(2_937_000, report.get("totalAmount"));
    List<Map<String, Object>> cats = (List<Map<String, Object>>) report.get("byCategory");
    assertEquals(3, cats.size());
    assertEquals("OFFICE", cats.get(0).get("category"));
    assertEquals(1, cats.get(0).get("requestCount"));
    assertEquals("CLEANING", cats.get(1).get("category"));
    assertEquals(0, cats.get(1).get("requestCount"));
    assertEquals("IT", cats.get(2).get("category"));
    assertEquals(0, cats.get(2).get("requestCount"));

    // Empty month still returns 3 categories with 0s
    Map<String, Object> empty = service.getMonthlyReport("2026-01");
    assertEquals(0, empty.get("totalRequests"));
    assertEquals(3, ((List<?>) empty.get("byCategory")).size());

    // Missing or invalid month -> 400
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.getMonthlyReport(null)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.getMonthlyReport("2026-13")).getStatus());
  }

  @Test
  void afterIssued_cannotApproveIncreaseOrReissue() {
    Material m = buildMaterial(1L, 5, 72_000, 150);
    IssueRequest req = buildRequest(10L, m, LocalDate.of(2026, 12, 24), 20, RequestStatus.APPROVED);
    when(issueRequestRepository.findById(10L)).thenReturn(Optional.of(req));
    when(materialRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(m));
    when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    IssueRequest issued = service.issueRequest(10L, "PICKUP");
    assertEquals(RequestStatus.ISSUED, issued.getStatus());
    assertEquals(130, m.getStockQuantity());

    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.approveRequest(10L)).getStatus());
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.increaseQuantity(10L, 25)).getStatus());
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.issueRequest(10L, "PICKUP")).getStatus());
  }
}
