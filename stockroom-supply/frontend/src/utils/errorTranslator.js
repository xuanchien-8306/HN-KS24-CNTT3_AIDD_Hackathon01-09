export function translateApiError(status, rawMessage) {
  const msg = (rawMessage || "").trim();

  // Dynamic pack size messages
  const createPackMatch = msg.match(/quantity must be a multiple of the pack size \((\d+)\)/i);
  if (createPackMatch) {
    return `Số lượng phải là bội số của quy cách đóng gói (${createPackMatch[1]}).`;
  }
  const incPackMatch = msg.match(/newQuantity must be a multiple of the pack size \((\d+)\)/i);
  if (incPackMatch) {
    return `Số lượng mới phải là bội số của quy cách đóng gói (${incPackMatch[1]}).`;
  }

  const exactMap = {
    "Invalid JSON payload": "Dữ liệu nhập không hợp lệ. Vui lòng kiểm tra lại (số lượng phải là số nguyên).",
    "departmentName is required": "Vui lòng nhập tên phòng ban.",
    "materialId is required": "Vui lòng chọn vật tư.",
    "Material not found": "Không tìm thấy vật tư trong kho.",
    "neededDate must be a valid YYYY-MM-DD date": "Ngày cần vật tư không đúng định dạng.",
    "neededDate is not a valid calendar date": "Ngày cần vật tư không tồn tại trên lịch.",
    "neededDate cannot be in the past": "Ngày cần vật tư không được ở trong quá khứ.",
    "quantity must be a whole number >= 1": "Số lượng phải là số nguyên lớn hơn hoặc bằng 1.",
    "Not enough stock for this material": "Số lượng tồn kho không đủ cho yêu cầu này.",
    "Invalid status filter": "Trạng thái lọc không hợp lệ.",
    "month must be a valid YYYY-MM month": "Tháng không hợp lệ. Vui lòng chọn đúng định dạng tháng.",
    "month is not a valid month": "Tháng không hợp lệ. Vui lòng chọn lại.",
    "Request not found": "Không tìm thấy yêu cầu vật tư.",
    "Only PENDING requests can be approved": "Chỉ có thể duyệt yêu cầu đang ở trạng thái Chờ duyệt.",
    "The needed date has passed": "Ngày cần vật tư đã qua, không thể thực hiện thao tác.",
    "newQuantity is required": "Vui lòng nhập số lượng mới.",
    "Only PENDING or APPROVED requests can be increased":
      "Chỉ có thể tăng số lượng cho yêu cầu đang Chờ duyệt hoặc Đã duyệt.",
    "newQuantity must be greater than the current quantity": "Số lượng mới phải lớn hơn số lượng hiện tại.",
    "One increase adds at most 60 units": "Mỗi lần tăng chỉ được thêm tối đa 60 đơn vị.",
    "Maximum increase limit (3) reached": "Yêu cầu này đã đạt giới hạn tối đa 3 lần tăng số lượng.",
    "Not enough stock for the new quantity": "Số lượng tồn kho không đủ cho số lượng mới.",
    "deliveryType must be PICKUP or DOOR":
      "Phương thức giao hàng không hợp lệ. Chỉ chấp nhận Nhận tại kho hoặc Giao tận nơi.",
    "Only APPROVED requests can be issued": "Chỉ có thể xuất kho cho yêu cầu đã được duyệt.",
    "Not enough stock to issue this request": "Số lượng tồn kho không đủ để xuất kho.",
  };

  if (exactMap[msg]) {
    return exactMap[msg];
  }

  // Substring fallbacks for generic English errors
  const lower = msg.toLowerCase();
  if (lower.includes("not found")) return "Không tìm thấy dữ liệu yêu cầu.";
  if (lower.includes("insufficient stock") || lower.includes("not enough stock")) {
    return "Số lượng tồn kho không đủ để thực hiện thao tác.";
  }
  if (lower.includes("invalid month")) return "Tháng không hợp lệ. Vui lòng chọn lại.";
  if (lower.includes("invalid quantity")) return "Số lượng không hợp lệ. Vui lòng kiểm tra lại.";
  if (lower.includes("internal server error")) return "Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau.";

  // Status-code fallbacks (never leak English technical text)
  if (status >= 500) return "Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau.";
  if (status === 404) return "Không tìm thấy dữ liệu yêu cầu.";
  if (status === 409) return "Không thể thực hiện thao tác do xung đột trạng thái hoặc tồn kho.";
  if (status === 400) return "Dữ liệu không hợp lệ. Vui lòng kiểm tra lại thông tin đã nhập.";
  return "Đã xảy ra lỗi khi xử lý yêu cầu. Vui lòng thử lại.";
}

export function translateNetworkError() {
  return "Không thể kết nối đến máy chủ. Vui lòng kiểm tra kết nối và thử lại.";
}
