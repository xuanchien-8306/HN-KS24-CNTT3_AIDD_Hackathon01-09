import { useEffect, useState } from "react";
import Modal from "./components/Modal";
import {
  approveRequest,
  createRequest,
  fetchHealth,
  fetchMaterials,
  fetchMonthlyReport,
  fetchRequestDetail,
  fetchRequests,
  increaseQuantity,
  issueRequest,
} from "./api/requestsApi";

const STATUS_LABELS = {
  PENDING: "Chờ duyệt",
  APPROVED: "Đã duyệt",
  ISSUED: "Đã xuất",
  REJECTED: "Từ chối",
};

const CATEGORY_LABELS = {
  OFFICE: "Văn phòng phẩm",
  CLEANING: "Vệ sinh",
  IT: "Thiết bị tin học",
};

const DELIVERY_LABELS = {
  PICKUP: "Nhận tại kho",
  DOOR: "Giao tận nơi",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} ₫`;

function previewHandlingFee(subtotal) {
  const twoPercentFloored = Math.floor((subtotal * 2) / 100000) * 1000;
  return Math.max(10000, twoPercentFloored);
}

function previewDeliveryFee(deliveryType, subtotal) {
  if (deliveryType === "DOOR" && subtotal < 1500000) return 30000;
  return 0;
}

export default function App() {
  const [today, setToday] = useState("...");
  const [materials, setMaterials] = useState([]);
  const [requests, setRequests] = useState([]);
  const [filters, setFilters] = useState({ status: "", month: "" });
  const [loadingList, setLoadingList] = useState(false);
  const [listError, setListError] = useState(null);
  const [banner, setBanner] = useState(null);

  // Modal 1: Tạo yêu cầu
  const [createOpen, setCreateOpen] = useState(false);
  const [createForm, setCreateForm] = useState({
    materialId: "",
    departmentName: "",
    neededDate: "",
    quantity: "",
  });
  const [createFieldErrors, setCreateFieldErrors] = useState({});
  const [createError, setCreateError] = useState(null);
  const [creating, setCreating] = useState(false);

  // Modal 2: Duyệt yêu cầu
  const [approveTarget, setApproveTarget] = useState(null);
  const [approveError, setApproveError] = useState(null);
  const [approving, setApproving] = useState(false);

  // Modal 3: Tăng số lượng
  const [increaseTarget, setIncreaseTarget] = useState(null);
  const [newQuantityInput, setNewQuantityInput] = useState("");
  const [increaseFieldError, setIncreaseFieldError] = useState(null);
  const [increaseError, setIncreaseError] = useState(null);
  const [increasing, setIncreasing] = useState(false);

  // Modal 4: Lịch sử tăng số lượng
  const [historyOpen, setHistoryOpen] = useState(false);
  const [historyTarget, setHistoryTarget] = useState(null);
  const [historyData, setHistoryData] = useState(null);
  const [loadingHistory, setLoadingHistory] = useState(false);
  const [historyError, setHistoryError] = useState(null);

  // Modal 5: Xuất kho
  const [issueTarget, setIssueTarget] = useState(null);
  const [deliveryType, setDeliveryType] = useState("PICKUP");
  const [issueError, setIssueError] = useState(null);
  const [issuing, setIssuing] = useState(false);

  // Báo cáo theo tháng
  const [reportMonth, setReportMonth] = useState("2026-12");
  const [reportData, setReportData] = useState(null);
  const [loadingReport, setLoadingReport] = useState(false);
  const [reportError, setReportError] = useState(null);

  async function refreshAll(nextFilters = filters) {
    setLoadingList(true);
    setListError(null);
    try {
      const [healthData, requestsData, materialsData] = await Promise.all([
        fetchHealth(),
        fetchRequests(nextFilters),
        fetchMaterials(),
      ]);
      setToday(healthData.today);
      setRequests(requestsData.requests);
      setMaterials(materialsData.materials);
      if (healthData.today && !reportData) {
        setReportMonth((prev) => prev || healthData.today.slice(0, 7));
      }
    } catch (err) {
      setListError(err.message);
    } finally {
      setLoadingList(false);
    }
  }

  useEffect(() => {
    refreshAll();
  }, []);

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshAll(next);
  }

  function clearFilters() {
    const empty = { status: "", month: "" };
    setFilters(empty);
    refreshAll(empty);
  }

  // --- Modal 1: Tạo yêu cầu ---
  function openCreateModal() {
    const defaultMaterialId = materials[0] ? String(materials[0].id) : "1";
    const defaultPack = materials[0] ? String(materials[0].packSize) : "1";
    const defaultDate = today && today !== "..." ? today : "2026-12-24";
    setCreateForm({
      materialId: defaultMaterialId,
      departmentName: "",
      neededDate: defaultDate,
      quantity: defaultPack,
    });
    setCreateFieldErrors({});
    setCreateError(null);
    setCreateOpen(true);
  }

  function closeCreateModal() {
    if (creating) return;
    setCreateOpen(false);
    setCreateFieldErrors({});
    setCreateError(null);
  }

  function validateCreateForm() {
    const errors = {};
    const selectedMaterial = materials.find((m) => String(m.id) === String(createForm.materialId));
    if (!createForm.materialId) {
      errors.materialId = "Vui lòng chọn vật tư.";
    }
    if (!createForm.departmentName.trim()) {
      errors.departmentName = "Vui lòng nhập tên phòng ban.";
    }
    if (!createForm.neededDate) {
      errors.neededDate = "Vui lòng chọn ngày cần vật tư.";
    } else if (today !== "..." && createForm.neededDate < today) {
      errors.neededDate = "Ngày cần vật tư không được nhỏ hơn ngày hệ thống.";
    }
    const rawQty = createForm.quantity.trim();
    const parsedQty = Number(rawQty);
    if (!rawQty || !Number.isInteger(parsedQty) || parsedQty < 1) {
      errors.quantity = "Số lượng phải là số nguyên dương (≥ 1).";
    } else if (selectedMaterial && parsedQty % selectedMaterial.packSize !== 0) {
      errors.quantity = `Số lượng phải là bội số của quy cách đóng gói (${selectedMaterial.packSize}).`;
    }
    setCreateFieldErrors(errors);
    return Object.keys(errors).length === 0;
  }

  async function handleCreateSubmit(event) {
    event.preventDefault();
    if (creating) return;
    setCreateError(null);
    if (!validateCreateForm()) return;

    setCreating(true);
    try {
      const data = await createRequest({
        materialId: Number(createForm.materialId),
        departmentName: createForm.departmentName.trim(),
        neededDate: createForm.neededDate,
        quantity: Number(createForm.quantity),
      });
      setCreateOpen(false);
      setBanner({ type: "ok", text: `Đã tạo thành công yêu cầu vật tư #${data.request.id}.` });
      await refreshAll();
    } catch (err) {
      // Giữ nguyên dữ liệu đã nhập khi API thất bại
      setCreateError(err.message);
    } finally {
      setCreating(false);
    }
  }

  // --- Modal 2: Duyệt yêu cầu ---
  function openApproveModal(request) {
    setApproveTarget(request);
    setApproveError(null);
  }

  function closeApproveModal() {
    if (approving) return;
    setApproveTarget(null);
    setApproveError(null);
  }

  async function handleApproveConfirm() {
    if (!approveTarget || approving) return;
    setApproving(true);
    setApproveError(null);
    try {
      const data = await approveRequest(approveTarget.id);
      setApproveTarget(null);
      setBanner({ type: "ok", text: `Đã duyệt thành công yêu cầu #${data.request.id}.` });
      await refreshAll();
    } catch (err) {
      setApproveError(err.message);
    } finally {
      setApproving(false);
    }
  }

  // --- Modal 3: Tăng số lượng ---
  function openIncreaseModal(request) {
    setIncreaseTarget(request);
    setNewQuantityInput(String(request.quantity + (request.material?.packSize || 1)));
    setIncreaseFieldError(null);
    setIncreaseError(null);
  }

  function closeIncreaseModal() {
    if (increasing) return;
    setIncreaseTarget(null);
    setNewQuantityInput("");
    setIncreaseFieldError(null);
    setIncreaseError(null);
  }

  function validateIncreaseInput() {
    if (!increaseTarget) return false;
    const raw = newQuantityInput.trim();
    if (!raw) {
      setIncreaseFieldError("Vui lòng nhập số lượng mới.");
      return false;
    }
    const parsed = Number(raw);
    if (!Number.isInteger(parsed)) {
      setIncreaseFieldError("Số lượng mới phải là số nguyên.");
      return false;
    }
    if (parsed <= increaseTarget.quantity) {
      setIncreaseFieldError("Số lượng mới phải lớn hơn số lượng hiện tại.");
      return false;
    }
    if (parsed - increaseTarget.quantity > 60) {
      setIncreaseFieldError("Mỗi lần tăng chỉ được thêm tối đa 60 đơn vị.");
      return false;
    }
    const packSize = increaseTarget.material?.packSize || 1;
    if (parsed % packSize !== 0) {
      setIncreaseFieldError(`Số lượng mới phải là bội số của quy cách đóng gói (${packSize}).`);
      return false;
    }
    setIncreaseFieldError(null);
    return true;
  }

  async function handleIncreaseSubmit(event) {
    event.preventDefault();
    if (!increaseTarget || increasing) return;
    setIncreaseError(null);
    if (!validateIncreaseInput()) return;

    setIncreasing(true);
    try {
      const data = await increaseQuantity(increaseTarget.id, Number(newQuantityInput.trim()));
      setIncreaseTarget(null);
      setBanner({
        type: "ok",
        text: `Đã tăng yêu cầu #${data.request.id} lên ${data.request.quantity} ${data.request.material?.unit || ""} (phí tăng thêm: ${money(data.fee)}).`,
      });
      await refreshAll();
    } catch (err) {
      // Giữ nguyên số lượng người dùng đã nhập khi lỗi
      setIncreaseError(err.message);
    } finally {
      setIncreasing(false);
    }
  }

  // --- Modal 4: Xem lịch sử ---
  async function openHistoryModal(request) {
    setHistoryTarget(request);
    setHistoryData(null);
    setHistoryError(null);
    setHistoryOpen(true);
    setLoadingHistory(true);
    try {
      const data = await fetchRequestDetail(request.id);
      setHistoryData(data);
    } catch (err) {
      setHistoryError(err.message);
    } finally {
      setLoadingHistory(false);
    }
  }

  function closeHistoryModal() {
    if (loadingHistory) return;
    setHistoryOpen(false);
    setHistoryTarget(null);
    setHistoryData(null);
    setHistoryError(null);
  }

  // --- Modal 5: Xuất kho ---
  function openIssueModal(request) {
    setIssueTarget(request);
    setDeliveryType("PICKUP");
    setIssueError(null);
  }

  function closeIssueModal() {
    if (issuing) return;
    setIssueTarget(null);
    setIssueError(null);
  }

  async function handleIssueSubmit(event) {
    event.preventDefault();
    if (!issueTarget || issuing) return;
    setIssuing(true);
    setIssueError(null);
    try {
      const data = await issueRequest(issueTarget.id, deliveryType);
      const req = data.request;
      setIssueTarget(null);
      setBanner({
        type: "ok",
        text: `Đã xuất kho thành công yêu cầu #${req.id} (${DELIVERY_LABELS[req.deliveryType] || req.deliveryType}) — Tổng cộng: ${money(req.totalAmount)}.`,
      });
      await refreshAll();
      if (reportData && reportMonth) {
        await handleLoadReport(reportMonth);
      }
    } catch (err) {
      setIssueError(err.message);
    } finally {
      setIssuing(false);
    }
  }

  // --- Báo cáo tháng ---
  async function handleLoadReport(targetMonth = reportMonth) {
    if (!targetMonth) {
      setReportError("Vui lòng chọn tháng để xem báo cáo.");
      setReportData(null);
      return;
    }
    setLoadingReport(true);
    setReportError(null);
    try {
      const data = await fetchMonthlyReport(targetMonth);
      setReportData(data);
    } catch (err) {
      setReportData(null);
      setReportError(err.message);
    } finally {
      setLoadingReport(false);
    }
  }

  // Derived summaries
  const pendingCount = requests.filter((r) => r.status === "PENDING").length;
  const approvedCount = requests.filter((r) => r.status === "APPROVED").length;
  const issuedCount = requests.filter((r) => r.status === "ISSUED").length;
  const hasActiveFilter = Boolean(filters.status || filters.month);

  const selectedCreateMaterial = materials.find((m) => String(m.id) === String(createForm.materialId));
  const issueSubtotal = issueTarget ? issueTarget.baseAmount + issueTarget.addedAmount : 0;
  const issueHandlingPreview = previewHandlingFee(issueSubtotal);
  const issueDeliveryPreview = previewDeliveryFee(deliveryType, issueSubtotal);
  const issueTotalPreview = issueSubtotal + issueHandlingPreview + issueDeliveryPreview;

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-inner">
          <div>
            <h1 className="brand-title">StockRoom Supply</h1>
            <p className="brand-subtitle">
              Hệ thống quản lý yêu cầu, phê duyệt, điều chỉnh và xuất kho vật tư nội bộ
            </p>
          </div>
          <div className="topbar-actions">
            <span className="date-pill">Ngày hệ thống: <strong>{today}</strong></span>
            <button type="button" className="btn btn-primary" onClick={openCreateModal}>
              + Tạo yêu cầu mới
            </button>
          </div>
        </div>
      </header>

      <main className="container">
        {banner && (
          <div className={`alert alert-${banner.type}`} role="status">
            <span>{banner.text}</span>
            <button type="button" className="alert-close" aria-label="Đóng thông báo" onClick={() => setBanner(null)}>
              ×
            </button>
          </div>
        )}

        {listError && (
          <div className="alert alert-err" role="alert">
            <span>{listError}</span>
            <button type="button" className="btn btn-sm btn-outline" onClick={() => refreshAll()}>
              Thử lại
            </button>
          </div>
        )}

        {/* Tổng quan nhanh */}
        <section className="kpi-grid" aria-label="Tổng quan nhanh">
          <div className="kpi-card">
            <span className="kpi-label">Danh mục vật tư</span>
            <strong className="kpi-value">{materials.length}</strong>
          </div>
          <div className="kpi-card kpi-pending">
            <span className="kpi-label">Đang chờ duyệt</span>
            <strong className="kpi-value">{pendingCount}</strong>
          </div>
          <div className="kpi-card kpi-approved">
            <span className="kpi-label">Đã duyệt chờ xuất</span>
            <strong className="kpi-value">{approvedCount}</strong>
          </div>
          <div className="kpi-card kpi-issued">
            <span className="kpi-label">Đã xuất kho</span>
            <strong className="kpi-value">{issuedCount}</strong>
          </div>
        </section>

        {/* Khu vực 1: Danh sách yêu cầu xuất kho */}
        <section className="card">
          <div className="card-header">
            <div>
              <h2 className="section-title">Danh sách yêu cầu xuất kho</h2>
              <p className="section-desc">Theo dõi trạng thái, duyệt yêu cầu, tăng số lượng và thực hiện xuất kho</p>
            </div>
            <button type="button" className="btn btn-primary" onClick={openCreateModal}>
              + Tạo yêu cầu
            </button>
          </div>

          <div className="filter-bar">
            <div className="filter-group">
              <label htmlFor="filter-status">Trạng thái</label>
              <select
                id="filter-status"
                className="input"
                value={filters.status}
                onChange={(e) => changeFilter("status", e.target.value)}
              >
                <option value="">Tất cả trạng thái</option>
                {Object.entries(STATUS_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>{label}</option>
                ))}
              </select>
            </div>

            <div className="filter-group">
              <label htmlFor="filter-month">Tháng cần vật tư</label>
              <input
                id="filter-month"
                type="month"
                className="input"
                value={filters.month}
                onChange={(e) => changeFilter("month", e.target.value)}
              />
            </div>

            {hasActiveFilter && (
              <button type="button" className="btn btn-ghost filter-clear" onClick={clearFilters}>
                Xóa bộ lọc
              </button>
            )}

            {loadingList && <span className="loading-badge">Đang tải dữ liệu...</span>}
          </div>

          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th className="col-id">Mã</th>
                  <th>Vật tư</th>
                  <th>Phòng ban</th>
                  <th>Ngày cần</th>
                  <th className="num">Số lượng</th>
                  <th className="num">Tiền hàng</th>
                  <th className="num">Tổng xuất</th>
                  <th>Trạng thái</th>
                  <th className="col-actions">Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {loadingList && requests.length === 0 ? (
                  <tr>
                    <td colSpan="9" className="empty-cell">Đang tải danh sách yêu cầu...</td>
                  </tr>
                ) : requests.length === 0 ? (
                  <tr>
                    <td colSpan="9" className="empty-cell">Không có yêu cầu xuất kho nào phù hợp bộ lọc.</td>
                  </tr>
                ) : (
                  requests.map((request) => (
                    <tr key={request.id}>
                      <td className="col-id">#{request.id}</td>
                      <td>
                        <div className="cell-main">{request.material?.name}</div>
                        <div className="cell-sub">
                          Quy cách: {request.material?.packSize} {request.material?.unit}
                          {request.modifyCount > 0 && ` · Đã tăng ${request.modifyCount}/3 lần`}
                        </div>
                      </td>
                      <td>{request.departmentName}</td>
                      <td className="nowrap">{request.neededDate}</td>
                      <td className="num nowrap">
                        <strong>{request.quantity.toLocaleString("vi-VN")}</strong> {request.material?.unit}
                      </td>
                      <td className="num nowrap">{money(request.baseAmount + request.addedAmount)}</td>
                      <td className="num">
                        {request.status === "ISSUED" ? (
                          <div>
                            <div className="cell-main nowrap">{money(request.totalAmount)}</div>
                            <div className="cell-sub nowrap">
                              {DELIVERY_LABELS[request.deliveryType] || request.deliveryType} · QL {money(request.handlingFee)} · Giao {money(request.deliveryFee)}
                            </div>
                          </div>
                        ) : (
                          <span className="muted">—</span>
                        )}
                      </td>
                      <td>
                        <span className={`badge badge-${request.status.toLowerCase()}`}>
                          {STATUS_LABELS[request.status] || request.status}
                        </span>
                      </td>
                      <td className="col-actions">
                        <div className="action-group">
                          {request.status === "PENDING" && (
                            <button
                              type="button"
                              className="btn btn-sm btn-primary"
                              onClick={() => openApproveModal(request)}
                            >
                              Duyệt
                            </button>
                          )}
                          {(request.status === "PENDING" || request.status === "APPROVED") && (
                            <button
                              type="button"
                              className="btn btn-sm btn-secondary"
                              onClick={() => openIncreaseModal(request)}
                            >
                              Tăng SL
                            </button>
                          )}
                          {request.status === "APPROVED" && (
                            <button
                              type="button"
                              className="btn btn-sm btn-success"
                              onClick={() => openIssueModal(request)}
                            >
                              Xuất kho
                            </button>
                          )}
                          <button
                            type="button"
                            className="btn btn-sm btn-outline"
                            onClick={() => openHistoryModal(request)}
                          >
                            Lịch sử
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </section>

        {/* Khu vực 2: Báo cáo xuất kho theo tháng */}
        <section className="card">
          <div className="card-header">
            <div>
              <h2 className="section-title">Báo cáo xuất kho theo tháng</h2>
              <p className="section-desc">Thống kê các phiếu đã xuất kho theo ngày xuất thực tế và phân loại vật tư</p>
            </div>
          </div>

          <div className="filter-bar">
            <div className="filter-group">
              <label htmlFor="report-month">Chọn tháng báo cáo</label>
              <input
                id="report-month"
                type="month"
                className="input"
                value={reportMonth}
                onChange={(e) => setReportMonth(e.target.value)}
              />
            </div>
            <button
              type="button"
              className="btn btn-primary filter-clear"
              disabled={loadingReport}
              onClick={() => handleLoadReport(reportMonth)}
            >
              {loadingReport ? "Đang tải báo cáo..." : "Xem báo cáo"}
            </button>
          </div>

          {reportError && <div className="alert alert-err">{reportError}</div>}

          {reportData ? (
            <>
              <div className="report-summary">
                <div className="summary-item">
                  <span>Tháng báo cáo</span>
                  <strong>{reportData.month}</strong>
                </div>
                <div className="summary-item">
                  <span>Tổng phiếu đã xuất</span>
                  <strong>{reportData.totalRequests.toLocaleString("vi-VN")}</strong>
                </div>
                <div className="summary-item">
                  <span>Tổng số lượng xuất</span>
                  <strong>{reportData.totalQuantity.toLocaleString("vi-VN")}</strong>
                </div>
                <div className="summary-item summary-highlight">
                  <span>Tổng giá trị cả tháng</span>
                  <strong>{money(reportData.totalAmount)}</strong>
                </div>
              </div>

              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Loại vật tư</th>
                      <th className="num">Số yêu cầu đã xuất</th>
                      <th className="num">Tổng số lượng</th>
                      <th className="num">Tổng tiền</th>
                    </tr>
                  </thead>
                  <tbody>
                    {reportData.byCategory.map((row) => (
                      <tr key={row.category}>
                        <td>
                          <span className="cat-pill">{CATEGORY_LABELS[row.category] || row.category}</span>
                        </td>
                        <td className="num">{row.requestCount.toLocaleString("vi-VN")}</td>
                        <td className="num">{row.totalQuantity.toLocaleString("vi-VN")}</td>
                        <td className="num">{money(row.totalAmount)}</td>
                      </tr>
                    ))}
                    <tr className="total-row">
                      <td>Tổng cộng toàn tháng</td>
                      <td className="num">{reportData.totalRequests.toLocaleString("vi-VN")}</td>
                      <td className="num">{reportData.totalQuantity.toLocaleString("vi-VN")}</td>
                      <td className="num">{money(reportData.totalAmount)}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </>
          ) : (
            !reportError && (
              <div className="empty-state">
                Chọn tháng cần thống kê và bấm <strong>Xem báo cáo</strong> để xem chi tiết xuất kho.
              </div>
            )
          )}
        </section>

        {/* Khu vực 3: Vật tư trong kho */}
        <section className="card">
          <div className="card-header">
            <div>
              <h2 className="section-title">Vật tư trong kho</h2>
              <p className="section-desc">Danh mục vật tư hiện có, quy cách đóng gói, đơn giá và tồn kho khả dụng</p>
            </div>
          </div>

          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th className="col-id">Mã</th>
                  <th>Tên vật tư</th>
                  <th>Phân loại</th>
                  <th>Quy cách đóng gói</th>
                  <th className="num">Đơn giá</th>
                  <th className="num">Tồn kho</th>
                </tr>
              </thead>
              <tbody>
                {loadingList && materials.length === 0 ? (
                  <tr>
                    <td colSpan="6" className="empty-cell">Đang tải danh mục vật tư...</td>
                  </tr>
                ) : materials.length === 0 ? (
                  <tr>
                    <td colSpan="6" className="empty-cell">Chưa có vật tư nào trong kho.</td>
                  </tr>
                ) : (
                  materials.map((material) => (
                    <tr key={material.id}>
                      <td className="col-id">#{material.id}</td>
                      <td className="cell-main">{material.name}</td>
                      <td>
                        <span className="cat-pill">{CATEGORY_LABELS[material.category] || material.category}</span>
                      </td>
                      <td>{material.packSize} {material.unit}</td>
                      <td className="num nowrap">{money(material.unitPrice)}</td>
                      <td className="num nowrap">
                        <strong>{material.stockQuantity.toLocaleString("vi-VN")}</strong> {material.unit}
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </section>
      </main>

      {/* MODAL 1: Tạo yêu cầu vật tư */}
      <Modal
        isOpen={createOpen}
        title="Tạo yêu cầu xuất kho mới"
        subtitle="Nhập đầy đủ thông tin phòng ban, ngày cần và số lượng theo đúng quy cách đóng gói"
        onClose={closeCreateModal}
        busy={creating}
        footer={
          <>
            <button type="button" className="btn btn-ghost" disabled={creating} onClick={closeCreateModal}>
              Hủy
            </button>
            <button type="submit" form="create-request-form" className="btn btn-primary" disabled={creating}>
              {creating ? "Đang tạo yêu cầu..." : "Xác nhận tạo"}
            </button>
          </>
        }
      >
        <form id="create-request-form" className="modal-form" onSubmit={handleCreateSubmit} noValidate>
          {createError && <div className="alert alert-err">{createError}</div>}

          <div className="form-field">
            <label htmlFor="create-material">Vật tư <span className="req">*</span></label>
            <select
              id="create-material"
              className={`input ${createFieldErrors.materialId ? "input-error" : ""}`}
              value={createForm.materialId}
              disabled={creating}
              onChange={(e) => {
                setCreateForm({ ...createForm, materialId: e.target.value });
                setCreateFieldErrors({ ...createFieldErrors, materialId: null });
              }}
            >
              {materials.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name} — Quy cách: {m.packSize} {m.unit} · Tồn: {m.stockQuantity} {m.unit}
                </option>
              ))}
            </select>
            {createFieldErrors.materialId && <span className="field-error">{createFieldErrors.materialId}</span>}
          </div>

          <div className="form-field">
            <label htmlFor="create-dept">Phòng ban yêu cầu <span className="req">*</span></label>
            <input
              id="create-dept"
              type="text"
              className={`input ${createFieldErrors.departmentName ? "input-error" : ""}`}
              placeholder="Ví dụ: Kế toán, Hành chính, Phòng IT..."
              value={createForm.departmentName}
              disabled={creating}
              onChange={(e) => {
                setCreateForm({ ...createForm, departmentName: e.target.value });
                setCreateFieldErrors({ ...createFieldErrors, departmentName: null });
              }}
            />
            {createFieldErrors.departmentName && (
              <span className="field-error">{createFieldErrors.departmentName}</span>
            )}
          </div>

          <div className="form-row-2">
            <div className="form-field">
              <label htmlFor="create-date">Ngày cần vật tư <span className="req">*</span></label>
              <input
                id="create-date"
                type="date"
                className={`input ${createFieldErrors.neededDate ? "input-error" : ""}`}
                value={createForm.neededDate}
                disabled={creating}
                onChange={(e) => {
                  setCreateForm({ ...createForm, neededDate: e.target.value });
                  setCreateFieldErrors({ ...createFieldErrors, neededDate: null });
                }}
              />
              {createFieldErrors.neededDate && <span className="field-error">{createFieldErrors.neededDate}</span>}
            </div>

            <div className="form-field">
              <label htmlFor="create-qty">Số lượng <span className="req">*</span></label>
              <input
                id="create-qty"
                type="number"
                min="1"
                step={selectedCreateMaterial?.packSize || 1}
                className={`input ${createFieldErrors.quantity ? "input-error" : ""}`}
                placeholder={selectedCreateMaterial ? `Bội số của ${selectedCreateMaterial.packSize}` : "Nhập số lượng"}
                value={createForm.quantity}
                disabled={creating}
                onChange={(e) => {
                  setCreateForm({ ...createForm, quantity: e.target.value });
                  setCreateFieldErrors({ ...createFieldErrors, quantity: null });
                }}
              />
              {createFieldErrors.quantity ? (
                <span className="field-error">{createFieldErrors.quantity}</span>
              ) : (
                selectedCreateMaterial && (
                  <span className="field-hint">
                    Bội số {selectedCreateMaterial.packSize} · Đơn giá {money(selectedCreateMaterial.unitPrice)}/{selectedCreateMaterial.unit}
                  </span>
                )
              )}
            </div>
          </div>
        </form>
      </Modal>

      {/* MODAL 2: Xác nhận duyệt yêu cầu */}
      <Modal
        isOpen={Boolean(approveTarget)}
        title="Xác nhận duyệt yêu cầu"
        subtitle={approveTarget ? `Yêu cầu #${approveTarget.id} sẽ chuyển sang trạng thái Đã duyệt` : ""}
        onClose={closeApproveModal}
        busy={approving}
        size="sm"
        footer={
          <>
            <button type="button" className="btn btn-ghost" disabled={approving} onClick={closeApproveModal}>
              Hủy
            </button>
            <button type="button" className="btn btn-primary" disabled={approving} onClick={handleApproveConfirm}>
              {approving ? "Đang duyệt..." : "Xác nhận duyệt"}
            </button>
          </>
        }
      >
        {approveTarget && (
          <div className="modal-stack">
            {approveError && <div className="alert alert-err">{approveError}</div>}
            <div className="info-box">
              <div className="info-row"><span>Vật tư</span><strong>{approveTarget.material?.name}</strong></div>
              <div className="info-row"><span>Phòng ban</span><strong>{approveTarget.departmentName}</strong></div>
              <div className="info-row"><span>Ngày cần</span><strong>{approveTarget.neededDate}</strong></div>
              <div className="info-row">
                <span>Số lượng</span>
                <strong>{approveTarget.quantity} {approveTarget.material?.unit}</strong>
              </div>
              <div className="info-row">
                <span>Tiền hàng</span>
                <strong>{money(approveTarget.baseAmount + approveTarget.addedAmount)}</strong>
              </div>
            </div>
            <p className="confirm-note">
              Thao tác duyệt không trừ tồn kho ngay. Tồn kho chỉ được trừ khi thực hiện xuất kho.
            </p>
          </div>
        )}
      </Modal>

      {/* MODAL 3: Tăng số lượng */}
      <Modal
        isOpen={Boolean(increaseTarget)}
        title={increaseTarget ? `Tăng số lượng — Yêu cầu #${increaseTarget.id}` : "Tăng số lượng"}
        subtitle={increaseTarget ? `${increaseTarget.material?.name} (${increaseTarget.departmentName})` : ""}
        onClose={closeIncreaseModal}
        busy={increasing}
        footer={
          <>
            <button type="button" className="btn btn-ghost" disabled={increasing} onClick={closeIncreaseModal}>
              Hủy
            </button>
            <button type="submit" form="increase-qty-form" className="btn btn-primary" disabled={increasing}>
              {increasing ? "Đang xử lý..." : "Xác nhận tăng"}
            </button>
          </>
        }
      >
        {increaseTarget && (
          <form id="increase-qty-form" className="modal-form" onSubmit={handleIncreaseSubmit} noValidate>
            {increaseError && <div className="alert alert-err">{increaseError}</div>}

            <div className="info-box">
              <div className="info-row">
                <span>Số lượng hiện tại</span>
                <strong>{increaseTarget.quantity} {increaseTarget.material?.unit}</strong>
              </div>
              <div className="info-row">
                <span>Quy cách đóng gói</span>
                <strong>{increaseTarget.material?.packSize} {increaseTarget.material?.unit}</strong>
              </div>
              <div className="info-row">
                <span>Tồn kho hiện tại</span>
                <strong>{increaseTarget.material?.stockQuantity} {increaseTarget.material?.unit}</strong>
              </div>
              <div className="info-row">
                <span>Số lần đã điều chỉnh</span>
                <strong>{increaseTarget.modifyCount} / 3 lần</strong>
              </div>
              <div className="info-row">
                <span>Số lượng tối đa hợp lệ lần này</span>
                <strong>
                  {Math.min(
                    increaseTarget.quantity + 60,
                    increaseTarget.material?.stockQuantity ?? increaseTarget.quantity + 60
                  )}{" "}
                  {increaseTarget.material?.unit}
                </strong>
              </div>
            </div>

            <div className="form-field">
              <label htmlFor="increase-new-qty">Số lượng mới <span className="req">*</span></label>
              <input
                id="increase-new-qty"
                type="number"
                className={`input ${increaseFieldError ? "input-error" : ""}`}
                placeholder={`Lớn hơn ${increaseTarget.quantity}, bội số ${increaseTarget.material?.packSize}`}
                value={newQuantityInput}
                disabled={increasing}
                onChange={(e) => {
                  setNewQuantityInput(e.target.value);
                  setIncreaseFieldError(null);
                }}
              />
              {increaseFieldError ? (
                <span className="field-error">{increaseFieldError}</span>
              ) : (
                <span className="field-hint">
                  Mỗi lần tăng tối đa 60 đơn vị (1–20: 100%, 21–40: 90%, từ 41: 80% đơn giá gốc).
                </span>
              )}
            </div>
          </form>
        )}
      </Modal>

      {/* MODAL 4: Xem lịch sử tăng số lượng */}
      <Modal
        isOpen={historyOpen}
        title={historyTarget ? `Lịch sử tăng số lượng — Yêu cầu #${historyTarget.id}` : "Lịch sử tăng số lượng"}
        subtitle={historyTarget ? `${historyTarget.material?.name} · ${historyTarget.departmentName}` : ""}
        onClose={closeHistoryModal}
        busy={loadingHistory}
        size="lg"
        footer={
          <button type="button" className="btn btn-primary" disabled={loadingHistory} onClick={closeHistoryModal}>
            Đóng
          </button>
        }
      >
        {loadingHistory ? (
          <div className="empty-state">Đang tải lịch sử tăng số lượng...</div>
        ) : historyError ? (
          <div className="alert alert-err">{historyError}</div>
        ) : historyData ? (
          <div className="modal-stack">
            <div className="report-summary">
              <div className="summary-item">
                <span>Số lượng hiện tại</span>
                <strong>{historyData.request.quantity} {historyData.request.material?.unit}</strong>
              </div>
              <div className="summary-item">
                <span>Số lần đã tăng</span>
                <strong>{historyData.request.modifyCount} / 3</strong>
              </div>
              <div className="summary-item">
                <span>Tiền ban đầu</span>
                <strong>{money(historyData.request.baseAmount)}</strong>
              </div>
              <div className="summary-item summary-highlight">
                <span>Tổng phí tăng thêm</span>
                <strong>{money(historyData.request.addedAmount)}</strong>
              </div>
            </div>

            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th className="col-id">Lần</th>
                    <th>Ngày thực hiện</th>
                    <th className="num">Số lượng cũ</th>
                    <th className="num">Số lượng mới</th>
                    <th className="num">Tăng thêm</th>
                    <th className="num">Phí lần tăng</th>
                  </tr>
                </thead>
                <tbody>
                  {historyData.history.length === 0 ? (
                    <tr>
                      <td colSpan="6" className="empty-cell">Chưa có lịch sử tăng số lượng.</td>
                    </tr>
                  ) : (
                    historyData.history.map((log, index) => (
                      <tr key={log.id}>
                        <td className="col-id">{index + 1}</td>
                        <td className="nowrap">{log.createdAt}</td>
                        <td className="num">{log.oldQuantity.toLocaleString("vi-VN")}</td>
                        <td className="num">{log.newQuantity.toLocaleString("vi-VN")}</td>
                        <td className="num">+{log.addedQuantity.toLocaleString("vi-VN")}</td>
                        <td className="num">{money(log.fee)}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        ) : null}
      </Modal>

      {/* MODAL 5: Xuất kho */}
      <Modal
        isOpen={Boolean(issueTarget)}
        title={issueTarget ? `Xuất kho — Yêu cầu #${issueTarget.id}` : "Xuất kho"}
        subtitle={issueTarget ? `${issueTarget.material?.name} · ${issueTarget.departmentName}` : ""}
        onClose={closeIssueModal}
        busy={issuing}
        footer={
          <>
            <button type="button" className="btn btn-ghost" disabled={issuing} onClick={closeIssueModal}>
              Hủy
            </button>
            <button type="submit" form="issue-request-form" className="btn btn-success" disabled={issuing}>
              {issuing ? "Đang xuất kho..." : "Xác nhận xuất kho"}
            </button>
          </>
        }
      >
        {issueTarget && (
          <form id="issue-request-form" className="modal-form" onSubmit={handleIssueSubmit} noValidate>
            {issueError && <div className="alert alert-err">{issueError}</div>}

            {issueTarget.quantity > (issueTarget.material?.stockQuantity ?? 0) && (
              <div className="alert alert-warn">
                Cảnh báo: Số lượng yêu cầu ({issueTarget.quantity}) đang vượt quá tồn kho hiện tại ({issueTarget.material?.stockQuantity}). Hệ thống sẽ từ chối xuất kho.
              </div>
            )}

            <div className="info-box">
              <div className="info-row">
                <span>Số lượng xuất</span>
                <strong>{issueTarget.quantity} {issueTarget.material?.unit}</strong>
              </div>
              <div className="info-row">
                <span>Tồn kho hiện tại</span>
                <strong>{issueTarget.material?.stockQuantity} {issueTarget.material?.unit}</strong>
              </div>
            </div>

            <div className="form-field">
              <label>Phương thức giao hàng</label>
              <div className="radio-group">
                <label className={`radio-card ${deliveryType === "PICKUP" ? "radio-active" : ""}`}>
                  <input
                    type="radio"
                    name="deliveryType"
                    value="PICKUP"
                    checked={deliveryType === "PICKUP"}
                    disabled={issuing}
                    onChange={() => setDeliveryType("PICKUP")}
                  />
                  <div>
                    <div className="radio-title">Nhận tại kho (PICKUP)</div>
                    <div className="radio-desc">Miễn phí vận chuyển (0 ₫)</div>
                  </div>
                </label>
                <label className={`radio-card ${deliveryType === "DOOR" ? "radio-active" : ""}`}>
                  <input
                    type="radio"
                    name="deliveryType"
                    value="DOOR"
                    checked={deliveryType === "DOOR"}
                    disabled={issuing}
                    onChange={() => setDeliveryType("DOOR")}
                  />
                  <div>
                    <div className="radio-title">Giao tận nơi (DOOR)</div>
                    <div className="radio-desc">30.000 ₫ (miễn phí cho đơn từ 1.500.000 ₫)</div>
                  </div>
                </label>
              </div>
            </div>

            <div className="info-box fee-preview">
              <div className="info-row"><span>Tiền hàng tạm tính</span><strong>{money(issueSubtotal)}</strong></div>
              <div className="info-row"><span>Phí quản lý kho (2%, tối thiểu 10.000 ₫)</span><strong>{money(issueHandlingPreview)}</strong></div>
              <div className="info-row"><span>Phí giao hàng</span><strong>{money(issueDeliveryPreview)}</strong></div>
              <div className="info-row info-total">
                <span>Tổng tiền thanh toán</span>
                <strong>{money(issueTotalPreview)}</strong>
              </div>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}
