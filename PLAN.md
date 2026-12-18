# PLAN.md — Kế hoạch triển khai StockRoom Supply (AIDD Hackathon 01 — Đề 09)

Kế hoạch chia thành 4 bước tuần tự. Sau mỗi bước phải chạy kiểm thử đạt yêu cầu rồi mới chuyển sang bước tiếp theo.

---

## Bước 1: Triển khai mục 4.1 (Tạo yêu cầu theo quy cách, lọc theo tháng, duyệt yêu cầu)

### File dự kiến chỉnh sửa
- **Backend:**
  - `stockroom-supply/backend/src/main/java/com/stockroom/controller/IssueRequestController.java`
  - `stockroom-supply/backend/src/main/java/com/stockroom/service/IssueRequestService.java`
  - `stockroom-supply/backend/src/test/java/com/stockroom/service/IssueRequestServiceTest.java` (tạo mới)
- **Frontend:**
  - `stockroom-supply/frontend/src/api/requestsApi.js`
  - `stockroom-supply/frontend/src/App.jsx`
  - `stockroom-supply/frontend/src/styles.css` (nếu cần căn chỉnh nút/bộ lọc)

### Công việc cụ thể
1. Bổ sung kiểm tra `quantity % material.getPackSize() != 0` → `400` trong `IssueRequestService.createRequest`.
2. Thêm `parseStrictMonth(rawMonth, fieldName)` và mở rộng `GET /api/requests` nhận thêm `month` (`YYYY-MM`), lọc đúng **cả năm và tháng** (`YearMonth.from(r.getNeededDate()).equals(targetMonth)`).
3. Thêm helper `findRequest(Long requestId)` (ném `404` nếu không tồn tại) và triển khai `POST /api/requests/{id}/approve` kiểm tra `status == PENDING` (`409`) và `!neededDate.isBefore(today)` (`409`).
4. Cập nhật Frontend: thêm ô lọc tháng (`month`), gửi `month` khi gọi `fetchRequests`, hiển thị nút **Duyệt** cho các yêu cầu `PENDING` và gọi `POST /api/requests/{id}/approve`.

### Điều kiện hoàn thành
- Tất cả luật của 4.1 hoạt động đúng mã HTTP (`200`, `201`, `400`, `404`, `409`).
- Lọc `month=2026-12` không trả lẫn yêu cầu năm 2025 (#20, #21).
- Giao diện lọc được theo tháng và duyệt được yêu cầu trực tiếp.

### Cách kiểm thử & Kết quả mong đợi
- Chạy `.\gradlew.bat test` cho các unit test 4.1.
- Gọi API thật trên DB sau khi nạp `init.sql`:
  - `POST /api/requests` với `materialId=1, quantity=7` → `400`; `quantity=10, neededDate=2026-12-24` → `201`.
  - `GET /api/requests?month=2026-12` → `200`, không chứa #20, #21; `month=2026-13` → `400`.
  - `POST /api/requests/1/approve` → `200`, `status=APPROVED`.
  - `POST /api/requests/3/approve` (quá ngày `2026-12-17`) → `409`.
  - `POST /api/requests/999/approve` → `404`.

---

## Bước 2: Triển khai mục 4.2 (Tăng số lượng theo bậc thang và lịch sử điều chỉnh)

### File dự kiến chỉnh sửa / tạo mới
- **Backend:**
  - `stockroom-supply/backend/src/main/java/com/stockroom/model/QuantityIncreaseLog.java` (tạo mới)
  - `stockroom-supply/backend/src/main/java/com/stockroom/repository/QuantityIncreaseLogRepository.java` (tạo mới)
  - `stockroom-supply/backend/src/main/java/com/stockroom/dto/IncreaseQuantityRequest.java` (tạo mới)
  - `stockroom-supply/backend/src/main/java/com/stockroom/controller/IssueRequestController.java`
  - `stockroom-supply/backend/src/main/java/com/stockroom/service/IssueRequestService.java`
  - `stockroom-supply/backend/src/test/java/com/stockroom/service/IssueRequestServiceTest.java`
- **Frontend:**
  - `stockroom-supply/frontend/src/api/requestsApi.js`
  - `stockroom-supply/frontend/src/App.jsx`
  - `stockroom-supply/frontend/src/styles.css`

### Công việc cụ thể
1. Tạo Entity `QuantityIncreaseLog` ánh xạ bảng `quantity_increase_logs` và `QuantityIncreaseLogRepository` (`findByRequestIdOrderByIdAsc`).
2. Triển khai `GET /api/requests/{id}` trả `{ "request", "history" }` (404 nếu không tồn tại).
3. Triển khai `calculateIncreaseFee(unitPrice, addedUnits)` (1–20: 100%, 21–40: 90%, 41–60: 80%).
4. Triển khai `@Transactional increaseQuantity(id, newQuantity)` cho `POST /api/requests/{id}/increase`:
   - Kiểm tra đầy đủ `newQuantity != null` (`400`), `findRequest(id)` (`404`), trạng thái `PENDING`/`APPROVED` (`409`), `newQuantity > oldQuantity` (`400`), `addedUnits <= 60` (`400`), bội số `packSize` (`400`), `!neededDate.isBefore(today)` (`409`), `modifyCount < 3` (`409` khi `>= 3`), `newQuantity <= stockQuantity` (`409`).
   - Cập nhật `quantity`, `modifyCount`, `addedAmount`, lưu `QuantityIncreaseLog` với `createdAt = today`.
5. Cập nhật Frontend: thêm thao tác **Tăng số lượng** cho `PENDING`/`APPROVED` và khu vực xem **Chi tiết & Lịch sử tăng số lượng**.

### Điều kiện hoàn thành
- Không dính 3 lỗi của `sample-agent.diff` (tìm ID chuẩn 404, kiểm tra `modifyCount >= 3`, lọc tháng đúng năm).
- Phí bậc thang tính đúng mọi ngưỡng (1–20, 21–40, 41–60).
- Lịch sử tăng được lưu và hiển thị chính xác theo thứ tự thời gian/ID.

### Cách kiểm thử & Kết quả mong đợi
- Chạy `.\gradlew.bat test` kiểm thử tất cả ca biên của `calculateIncreaseFee` và `increaseQuantity`.
- Gọi API thật trên DB mẫu:
  - Tăng 1–20 đơn vị (VD #1 từ 20 → 30) → `200`, phí = `10 * 72.000 = 720.000`.
  - Tăng từ 21 đơn vị trở lên (VD #2 từ 50 → 80, +30) → `200`, phí = `20*4000 + 10*3600 = 116.000`.
  - Tăng bằng đúng tồn kho (VD #8 hoặc phiếu có `newQuantity == stockQuantity`) → `200`; vượt tồn kho → `409`.
  - Tăng lần thứ 4 trên #7 (`modify_count = 3`) → `409`.
  - `newQuantity <= oldQuantity` hoặc `+70` đơn vị hoặc sai `packSize` → `400`.
  - Yêu cầu quá ngày cần (#3) → `409`; ID #999 → `404`.
  - `GET /api/requests/{id}` trả đúng danh sách `history`.

---

## Bước 3: Triển khai mục 4.3 (Xuất kho, quyết định thiếu tồn kho và báo cáo tháng)

### File dự kiến chỉnh sửa / tạo mới
- **Backend:**
  - `stockroom-supply/backend/src/main/java/com/stockroom/dto/IssueSupplyRequest.java` (tạo mới)
  - `stockroom-supply/backend/src/main/java/com/stockroom/controller/IssueRequestController.java`
  - `stockroom-supply/backend/src/main/java/com/stockroom/controller/ReportController.java` (tạo mới)
  - `stockroom-supply/backend/src/main/java/com/stockroom/service/IssueRequestService.java`
  - `stockroom-supply/backend/src/test/java/com/stockroom/service/IssueRequestServiceTest.java`
- **Frontend:**
  - `stockroom-supply/frontend/src/api/requestsApi.js`
  - `stockroom-supply/frontend/src/App.jsx`
  - `stockroom-supply/frontend/src/styles.css`

### Công việc cụ thể
1. Triển khai `calculateHandlingFee(subtotal)` (`max(10_000, ((subtotal * 2) / 100_000) * 1000)`) và `calculateDeliveryFee(deliveryType, subtotal)` (`PICKUP → 0`; `DOOR → subtotal >= 1_500_000 ? 0 : 30_000`; `deliveryType` trống/không truyền mặc định `PICKUP`).
2. Triển khai `@Transactional issueRequest(id, deliveryType)` cho `POST /api/requests/{id}/issue`:
   - Kiểm tra `deliveryType` hợp lệ (`400`), `findRequest(id)` (`404`), `status == APPROVED` (`409`).
   - Nếu `request.quantity > material.stockQuantity` → ném `409` (từ chối toàn bộ, không xuất một phần, rollback hoàn toàn).
   - Trừ `material.stockQuantity`, cập nhật `deliveryType`, `handlingFee`, `deliveryFee`, `totalAmount`, `status = ISSUED`, `issuedDate = today`.
3. Triển khai `GET /api/reports/monthly?month=YYYY-MM` trong `ReportController` + `IssueRequestService.getMonthlyReport(month)`:
   - Validate `month` bằng `parseStrictMonth` (`400` nếu thiếu/sai).
   - Tổng hợp các yêu cầu `ISSUED` có `issuedDate` thuộc đúng năm-tháng `month`: số phiếu, tổng số lượng, tổng tiền hàng, tổng phí quản lý, tổng phí giao hàng, tổng cộng, nhóm theo `category`, nhóm theo `departmentName`, và danh sách phiếu.
4. Cập nhật Frontend:
   - Thêm thao tác **Xuất kho** (chọn `PICKUP`/`DOOR`) cho yêu cầu `APPROVED`, cập nhật lại bảng tồn kho ngay sau khi xuất.
   - Thêm khu vực **Báo cáo xuất kho theo tháng** (chọn `YYYY-MM`, hiển thị các chỉ số tổng hợp và bảng chi tiết).

### Điều kiện hoàn thành
- Các công thức tính phí khớp 100% với dữ liệu mẫu #13–#21 trong `init.sql`.
- Ca xuất thiếu tồn kho (#8) trả `409` và không làm thay đổi bất kỳ dữ liệu nào.
- Báo cáo tháng `2026-12` trước khi xuất thêm phiếu mới trả đúng 6 phiếu (#13–#18), tổng `8.182.000 VND`.

### Cách kiểm thử & Kết quả mong đợi
- Chạy `.\gradlew.bat test` kiểm thử mọi công thức phí, transaction và báo cáo.
- Gọi API thật trên DB mẫu:
  - Xuất #4 (`APPROVED`, `subtotal=2.500.000`, `DOOR`) → `200`, `handlingFee=50.000`, `deliveryFee=0`, `totalAmount=2.550.000`, tồn kho vật tư #7 giảm từ 25 → 15.
  - Xuất #5 (`APPROVED`, `subtotal=600.000`, `DOOR`) → `200`, `handlingFee=12.000`, `deliveryFee=30.000`, `totalAmount=642.000`, tồn kho vật tư #5 giảm từ 400 → 300.
  - Xuất phiếu có phí quản lý làm tròn xuống và phiếu có phí tối thiểu `10.000`.
  - Xuất #8 (`APPROVED`, `quantity=40 > stock=30`) → `409`, #8 vẫn `APPROVED`, tồn kho vật tư #6 vẫn 30.
  - Xuất với `deliveryType="INVALID"` → `400`; xuất #1 (`PENDING`) → `409`.
  - `GET /api/reports/monthly?month=2026-12` → `200`, số liệu khớp; `month=abc` hoặc thiếu `month` → `400`.

---

## Bước 4: Tích hợp, kiểm thử toàn diện và hoàn thiện `submission.md`

### File dự kiến chỉnh sửa
- `submission.md`
- Kiểm tra lại `AGENTS.md`, `SPEC.md`, `PLAN.md` (cập nhật nếu có điều chỉnh nhỏ phát sinh).

### Công việc cụ thể
1. Nạp lại `database/init.sql` sạch để chạy kịch bản kiểm thử end-to-end cho toàn bộ 4.1, 4.2, 4.3 và lưu bằng chứng chạy thật (lệnh + output).
2. Chạy `.\gradlew.bat test` trong `stockroom-supply/backend/`.
3. Chạy `npm run build` trong `stockroom-supply/frontend/`.
4. Kiểm thử giao diện trực tiếp trên trình duyệt (tạo yêu cầu, lọc tháng, duyệt, tăng số lượng, xem lịch sử, xuất kho, xem báo cáo tháng).
5. Điền đầy đủ các mục 1–6 trong `submission.md` (gồm đường dẫn tài liệu, bằng chứng 4.1–4.3, bảng 3 lỗi `sample-agent.diff`, kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status`, `npm run build`).
6. Rà soát phạm vi sửa: đảm bảo `sample-agent.diff` và `.env` không bị chỉnh sửa hoặc đưa vào Git.

### Điều kiện hoàn thành
- Backend test pass 100%, Frontend `npm run build` thành công, không còn lỗi runtime/console.
- `submission.md` có đủ bằng chứng chạy thật cho mọi ca được liệt kê trong phiếu nộp bài.
- `git diff --stat` sạch, chỉ chứa các file trong phạm vi đề bài.
