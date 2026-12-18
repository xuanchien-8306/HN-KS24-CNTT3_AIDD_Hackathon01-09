import { translateApiError, translateNetworkError } from "../utils/errorTranslator";

async function safeFetch(url, options) {
  try {
    return await fetch(url, options);
  } catch {
    const err = new Error(translateNetworkError());
    err.status = 0;
    err.category = "system";
    throw err;
  }
}

async function parseResponse(res) {
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const message = translateApiError(res.status, data.error || data.message);
    const err = new Error(message);
    err.status = res.status;
    err.category = res.status >= 500 ? "system" : res.status === 400 ? "validation" : "business";
    throw err;
  }
  return data;
}

export async function fetchHealth() {
  return parseResponse(await safeFetch("/api/health"));
}

export async function fetchMaterials() {
  return parseResponse(await safeFetch("/api/materials"));
}

export async function fetchRequests({ status = "", month = "" } = {}) {
  const params = new URLSearchParams();
  if (status) params.set("status", status);
  if (month) params.set("month", month);
  const query = params.toString();
  return parseResponse(await safeFetch(`/api/requests${query ? `?${query}` : ""}`));
}

export async function createRequest(payload) {
  return parseResponse(
    await safeFetch("/api/requests", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    })
  );
}

export async function fetchRequestDetail(id) {
  return parseResponse(await safeFetch(`/api/requests/${id}`));
}

export async function approveRequest(id) {
  return parseResponse(
    await safeFetch(`/api/requests/${id}/approve`, {
      method: "POST",
    })
  );
}

export async function increaseQuantity(id, newQuantity) {
  return parseResponse(
    await safeFetch(`/api/requests/${id}/increase`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ newQuantity }),
    })
  );
}

export async function issueRequest(id, deliveryType) {
  return parseResponse(
    await safeFetch(`/api/requests/${id}/issue`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ deliveryType }),
    })
  );
}

export async function fetchMonthlyReport(month) {
  const params = new URLSearchParams();
  if (month) params.set("month", month);
  const query = params.toString();
  return parseResponse(await safeFetch(`/api/reports/monthly${query ? `?${query}` : ""}`));
}
