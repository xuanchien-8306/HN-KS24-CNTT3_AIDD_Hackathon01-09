package com.stockroom.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.stockroom.dto.CreateIssueRequest;
import com.stockroom.exception.ApiException;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
import com.stockroom.model.RequestStatus;
import com.stockroom.repository.IssueRequestRepository;
import com.stockroom.repository.MaterialRepository;
import java.time.LocalDate;
import java.util.List;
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

  private IssueRequestService service;

  @BeforeEach
  void setUp() {
    service = new IssueRequestService(issueRequestRepository, materialRepository, TODAY);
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
}
