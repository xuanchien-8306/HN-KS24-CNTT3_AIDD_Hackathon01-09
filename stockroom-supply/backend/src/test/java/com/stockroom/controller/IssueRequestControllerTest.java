package com.stockroom.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.stockroom.exception.ApiException;
import com.stockroom.exception.GlobalExceptionHandler;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
import com.stockroom.model.RequestStatus;
import com.stockroom.service.IssueRequestService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(IssueRequestController.class)
@Import(GlobalExceptionHandler.class)
class IssueRequestControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockBean private IssueRequestService issueRequestService;

  private IssueRequest sampleRequest(Long id, RequestStatus status) {
    Material m = new Material();
    m.setId(1L);
    m.setName("Giay A4 Double A");
    m.setCategory(MaterialCategory.OFFICE);
    m.setUnit("ram");
    m.setPackSize(5);
    m.setUnitPrice(72000);
    m.setStockQuantity(150);

    IssueRequest r = new IssueRequest();
    r.setId(id);
    r.setMaterial(m);
    r.setDepartmentName("Ke toan");
    r.setNeededDate(LocalDate.of(2026, 12, 18));
    r.setQuantity(20);
    r.setUnitPrice(72000);
    r.setBaseAmount(1440000);
    r.setStatus(status);
    return r;
  }

  @Test
  void listRequests_withMonthAndStatus_returns200() throws Exception {
    when(issueRequestService.listRequests("APPROVED", "2026-12"))
        .thenReturn(List.of(sampleRequest(4L, RequestStatus.APPROVED)));

    mockMvc.perform(get("/api/requests").param("month", "2026-12").param("status", "APPROVED"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.requests.length()").value(1))
        .andExpect(jsonPath("$.requests[0].id").value(4));
  }

  @Test
  void listRequests_invalidMonth_returns400() throws Exception {
    when(issueRequestService.listRequests(null, "2026-13"))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "month is not a valid month"));

    mockMvc.perform(get("/api/requests").param("month", "2026-13"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("month is not a valid month"));
  }

  @Test
  void createRequest_invalidPackSize_returns400() throws Exception {
    when(issueRequestService.createRequest(any()))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "quantity must be a multiple of the pack size (5)"));

    mockMvc.perform(post("/api/requests")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"materialId\":1,\"departmentName\":\"Ke toan\",\"neededDate\":\"2026-12-24\",\"quantity\":7}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("quantity must be a multiple of the pack size (5)"));
  }

  @Test
  void approveRequest_success_returns200() throws Exception {
    when(issueRequestService.approveRequest(1L)).thenReturn(sampleRequest(1L, RequestStatus.APPROVED));

    mockMvc.perform(post("/api/requests/1/approve"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.request.id").value(1))
        .andExpect(jsonPath("$.request.status").value("APPROVED"));
  }

  @Test
  void approveRequest_notFound_returns404() throws Exception {
    when(issueRequestService.approveRequest(999L))
        .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Request not found"));

    mockMvc.perform(post("/api/requests/999/approve"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("Request not found"));
  }

  @Test
  void approveRequest_conflict_returns409() throws Exception {
    when(issueRequestService.approveRequest(3L))
        .thenThrow(new ApiException(HttpStatus.CONFLICT, "The needed date has passed"));

    mockMvc.perform(post("/api/requests/3/approve"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("The needed date has passed"));
  }

  @Test
  void increaseQuantity_floatPayload_returns400() throws Exception {
    mockMvc.perform(post("/api/requests/1/increase")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"newQuantity\":25.5}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Invalid JSON payload"));
  }

  @Test
  void increaseQuantity_missingPayload_returns400() throws Exception {
    when(issueRequestService.increaseQuantity(1L, null))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "newQuantity is required"));

    mockMvc.perform(post("/api/requests/1/increase")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("newQuantity is required"));
  }
}
