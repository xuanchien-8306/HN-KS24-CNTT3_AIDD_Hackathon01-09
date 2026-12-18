# SPEC.md — Đặc tả nghiệp vụ StockRoom Supply (AIDD Hackathon 01 — Đề 09)

## 1. Tổng quan và chức năng hiện có trong starter-kit

Hệ thống **StockRoom Supply** quản lý việc yêu cầu, phê duyệt, điều chỉnh tăng số lượng, xuất kho vật tư nội bộ và báo cáo xuất kho theo tháng.

- **Ngày hệ thống (`TODAY`):** Đọc từ biến môi trường `STOCKROOM_TODAY`, mặc định `2026-12-18`.
- **Dữ liệu gốc (`database/init.sql`):**
  - Bảng `materials`: 8 vật tư thuộc 3 nhóm `OFFICE`, `CLEANING`, `IT`, có `pack_size`, `unit_price`, `stock_quantity`.
  - Bảng `issue_requests`: 22 yêu cầu mẫu với các trạng thái `PENDING`, `APPROVED`, `ISSUED`, `REJECTED`.
- **Chức năng hiện có trong starter-kit:**
  - `GET /api/health`: trả `{ "ok": true, "today": "2026-12-18" }`.
  - `GET /api/materials`: trả danh sách vật tư sắp xếp theo `id ASC`.
  - `GET /api/requests?status=...`: trả danh sách yêu cầu, mới hỗ trợ lọc theo `status`.
  - `POST /api/requests`: tạo yêu cầu `PENDING`, kiểm tra `departmentName`, `materialId`, `neededDate >= TODAY`, `quantity >= 1`, `quantity <= stockQuantity`. **Còn thiếu** kiểm tra bội số `packSize`.
  - Frontend (`App.jsx`): hiển thị bảng vật tư, form tạo yêu cầu, danh sách yêu cầu và bộ lọc `status`.

---

## 2. Yêu cầu 4.1 — Tạo yêu cầu, lọc theo tháng và duyệt yêu cầu

### 2.1. Tạo yêu cầu xuất kho (`POST /api/requests`)
- **Request JSON:**
  ```json
  {
    "materialId": 1,
    "departmentName": "Ke toan",
    "neededDate": "2026-12-24",
    "quantity": 10
  }
  ```
- **Quy tắc dữ liệu:**
  - `departmentName`: bắt buộc, không rỗng sau khi `trim()` → sai trả `400`.
  - `materialId`: bắt buộc (`400`), phải tồn tại trong `materials` → không tồn tại trả `404`.
  - `neededDate`: đúng định dạng `YYYY-MM-DD` và là ngày lịch hợp lệ (`400`); không nhỏ hơn `TODAY` (`neededDate.isBefore(today)` → `400`).
  - `quantity`: số nguyên `>= 1` (`400`), **phải là bội số của `material.packSize`** (`quantity % packSize == 0` → sai trả `400`).
  - Tồn kho: `quantity <= material.stockQuantity` → vượt tồn kho trả `409`.
- **Kết quả thành công (`201 Created`):**
  - Tạo bản ghi `status = PENDING`, `unitPrice = material.unitPrice`, `baseAmount = quantity * unitPrice`, `modifyCount = 0`, `addedAmount = 0`.
  - Trả `{ "request": { ... } }`.

### 2.2. Danh sách yêu cầu & lọc theo tháng (`GET /api/requests`)
- **Query params (tùy chọn):**
  - `status`: `PENDING | APPROVED | ISSUED | REJECTED` (nếu truyền giá trị khác → `400`).
  - `month`: `YYYY-MM` hợp lệ (nếu sai định dạng hoặc tháng ngoài 01–12 → `400`).
- **Quy tắc lọc:**
  - Có thể lọc riêng `status`, riêng `month`, kết hợp cả hai, hoặc không truyền param nào.
  - Lọc `month` so sánh **cả năm và tháng** của `neededDate` (`YearMonth.from(neededDate).equals(targetMonth)`). Ví dụ `month=2026-12` chỉ trả các yêu cầu tháng 12/2026, không trả yêu cầu tháng 12/2025 (#20, #21).
  - Sắp xếp theo `id ASC`.
- **Kết quả thành công (`200 OK`):** `{ "requests": [ ... ] }`.

### 2.3. Duyệt yêu cầu (`POST /api/requests/{id}/approve`)
- **Quy tắc trạng thái & nghiệp vụ:**
  - Không tìm thấy `id` → `404`.
  - Chỉ duyệt khi `status == PENDING` → nếu là `APPROVED`, `ISSUED`, `REJECTED` trả `409`.
  - Không duyệt nếu đã qua ngày cần (`neededDate.isBefore(today)`) → trả `409`. Nếu `neededDate.isEqual(today)` vẫn hợp lệ (VD: yêu cầu #1 có `needed_date = 2026-12-18`).
- **Kết quả thành công (`200 OK`):**
  - Cập nhật `status = APPROVED`, lưu DB và trả `{ "request": { ... } }`.

---

## 3. Yêu cầu 4.2 — Tăng số lượng và lịch sử điều chỉnh

### 3.1. Cấu trúc dữ liệu bổ sung
Bảng `quantity_increase_logs`:
- `id BIGINT AUTO_INCREMENT PRIMARY KEY`
- `request_id BIGINT NOT NULL` (FK tham chiếu `issue_requests(id)`)
- `old_quantity INT NOT NULL`
- `new_quantity INT NOT NULL`
- `added_quantity INT NOT NULL`
- `fee INT NOT NULL`
- `created_at DATE NOT NULL` (lưu `TODAY`)

### 3.2. Xem chi tiết yêu cầu và lịch sử tăng (`GET /api/requests/{id}`)
- Không tìm thấy `id` → `404`.
- Thành công (`200 OK`): trả `{ "request": { ... }, "history": [ ... ] }` với `history` sắp xếp theo `id ASC`.

### 3.3. Tăng số lượng (`POST /api/requests/{id}/increase`)
- **Request JSON:** `{ "newQuantity": 30 }`
- **Quy tắc kiểm tra (theo thứ tự rõ ràng):**
  1. `newQuantity == null` → `400`.
  2. Yêu cầu không tồn tại → `404`.
  3. Trạng thái phải là `PENDING` hoặc `APPROVED` → nếu là `ISSUED` hoặc `REJECTED` trả `409`.
  4. `newQuantity <= request.quantity` → `400`.
  5. `addedUnits = newQuantity - request.quantity`. Nếu `addedUnits > 60` → `400` (mỗi lần tăng tối đa 60 đơn vị).
  6. `newQuantity % material.packSize != 0` → `400`.
  7. `request.neededDate.isBefore(today)` → `409` (yêu cầu đã qua ngày cần).
  8. `request.modifyCount >= 3` → `409` (mỗi yêu cầu chỉ được tăng tối đa 3 lần).
  9. `newQuantity > material.stockQuantity` → `409` (vượt tồn kho hiện tại; **bằng đúng tồn kho `newQuantity == stockQuantity` được phép**).
- **Công thức tính phí tăng số lượng (`fee`):**
  Tính theo đơn giá đã chốt trên yêu cầu (`request.unitPrice`) và số đơn vị tăng thêm trong lần này (`addedUnits`):
  - Đơn vị thêm thứ `1..20`: `100%` đơn giá (`unitPrice`).
  - Đơn vị thêm thứ `21..40`: `90%` đơn giá (`Math.round(unitPrice * 0.9 * tier2Units)`).
  - Đơn vị thêm thứ `41..60`: `80%` đơn giá (`Math.round(unitPrice * 0.8 * tier3Units)`).
  - *Kiểm chứng trên dữ liệu mẫu:* Yêu cầu #14 tăng 50 đơn vị (giá 6.000): `20*6000 + 20*5400 + 10*4800 = 120.000 + 108.000 + 48.000 = 276.000 VND` (khớp `init.sql`).
- **Cập nhật nguyên tử (`@Transactional`):**
  - `request.quantity = newQuantity`
  - `request.modifyCount = request.modifyCount + 1`
  - `request.addedAmount = request.addedAmount + fee`
  - Thêm 1 bản ghi vào `quantity_increase_logs` với `createdAt = today`.
- **Kết quả thành công (`200 OK`):**
  - Trả `{ "request": { ... }, "fee": <int>, "history": [ ... ] }`.

---

## 4. Yêu cầu 4.3 — Xuất kho và báo cáo tháng

### 4.1. Xuất kho (`POST /api/requests/{id}/issue`)
- **Request JSON:** `{ "deliveryType": "PICKUP" }` hoặc `{ "deliveryType": "DOOR" }` (`deliveryType` không bắt buộc; nếu bỏ trống hoặc không truyền → mặc định `PICKUP`).
- **Quy tắc kiểm tra:**
  1. `deliveryType`: nếu có giá trị khác `PICKUP` và `DOOR` → trả `400`.
  2. Không tìm thấy `id` → `404`.
  3. Chỉ xuất khi `status == APPROVED` → nếu `PENDING`, `ISSUED`, `REJECTED` trả `409`.
  4. Kiểm tra tồn kho (có khóa bi quan `PESSIMISTIC_WRITE` trên bản ghi `Material` trong `@Transactional` để tránh tồn kho âm khi xuất đồng thời): nếu `request.quantity > material.stockQuantity` → **từ chối toàn bộ yêu cầu với `409`** (xem Mục 5 bên dưới).
- **Công thức tính phí (đối chiếu khớp toàn bộ bản ghi #13–#21 trong `init.sql`):**
  - Tiền hàng: `subtotal = request.baseAmount + request.addedAmount`.
  - Phí quản lý (`handlingFee`): `2%` của `subtotal`, **làm tròn xuống bội số 1.000 VND**, tối thiểu `10.000 VND`:
    $$\text{handlingFee} = \max\left(10000,\; \left\lfloor \frac{\text{subtotal} \times 2}{100000} \right\rfloor \times 1000\right)$$
  - Phí giao hàng (`deliveryFee`):
    - `PICKUP`: `0 VND`.
    - `DOOR`: `0 VND` nếu `subtotal >= 1.500.000 VND` (miễn phí giao tận nơi), ngược lại `30.000 VND`.
  - Tổng tiền: `totalAmount = subtotal + handlingFee + deliveryFee`.
- **Cập nhật nguyên tử (`@Transactional`):**
  - `material.stockQuantity = material.stockQuantity - request.quantity`
  - `request.deliveryType = deliveryType`
  - `request.handlingFee = handlingFee`
  - `request.deliveryFee = deliveryFee`
  - `request.totalAmount = totalAmount`
  - `request.status = ISSUED`
  - `request.issuedDate = today`
- **Kết quả thành công (`200 OK`):** `{ "request": { ... } }`.

### 4.2. Báo cáo xuất kho theo tháng (`GET /api/reports/monthly?month=YYYY-MM`)
- **Query param:** `month` bắt buộc, đúng định dạng `YYYY-MM` hợp lệ → thiếu hoặc sai trả `400`.
- **Phạm vi dữ liệu:** Chỉ tính các yêu cầu có `status == ISSUED` và `issuedDate` thuộc đúng năm-tháng `month` (`YearMonth.from(issuedDate).equals(targetMonth)`).
- **Cấu trúc phản hồi (`200 OK`):** Luôn trả đủ 3 nhóm `OFFICE`, `CLEANING`, `IT` (kể cả khi giá trị bằng `0`):
  ```json
  {
    "month": "2026-12",
    "totalRequests": 6,
    "totalQuantity": 326,
    "totalAmount": 8182000,
    "byCategory": [
      { "category": "OFFICE", "requestCount": 2, "totalQuantity": 100, "totalAmount": 3187000 },
      { "category": "CLEANING", "requestCount": 2, "totalQuantity": 220, "totalAmount": 1599000 },
      { "category": "IT", "requestCount": 2, "totalQuantity": 6, "totalAmount": 3396000 }
    ]
  }
  ```
- Nếu tháng hợp lệ nhưng không có phiếu xuất nào: trả `200 OK` với các số tổng bằng `0` và các mảng rỗng `[]`.

---

## 5. Quyết định nghiệp vụ: Xuất kho khi không đủ tồn kho (Mục 4.3)

### 5.1. Câu hỏi nghiệp vụ
Một yêu cầu ở trạng thái `APPROVED` có thể có `quantity > material.stockQuantity` tại thời điểm xuất kho (ví dụ do các phiếu khác đã xuất trước làm giảm tồn kho, hoặc dữ liệu mẫu như **yêu cầu #8**: `Gang tay cao su`, `quantity = 40`, nhưng `stock_quantity = 30`). Khi nhấn xuất kho cho yêu cầu này, hệ thống nên **từ chối xuất toàn bộ** hay **xuất một phần theo tồn kho còn lại**?

### 5.2. Quyết định
**Chọn phương án từ chối xuất toàn bộ yêu cầu, không xuất một phần.**
- Trả về **HTTP `409 Conflict`** với body `{ "error": "Not enough stock to issue this request" }`.
- **Giữ nguyên toàn bộ dữ liệu:** `status` vẫn là `APPROVED`, `quantity` không đổi, `material.stockQuantity` không đổi, `deliveryType = null`, `handlingFee = 0`, `deliveryFee = 0`, `totalAmount = 0`, `issuedDate = null`.

### 5.3. Lý do
1. **Toàn vẹn dữ liệu & kế toán:** Schema `issue_requests` chỉ lưu 1 `quantity`, 1 `issued_date`, 1 bộ tiền duy nhất cho mỗi yêu cầu; không có bảng phiếu xuất tách phần hay trạng thái `PARTIALLY_ISSUED`. Xuất một phần sẽ làm sai lệch giữa `quantity` ban đầu, `base_amount`/`added_amount` đã tính theo bậc thang và số lượng thực xuất.
2. **Nhất quán với quy cách đóng gói (`pack_size`):** Xuất một phần có thể không khớp số lượng đã duyệt hoặc quy cách đóng gói mà phòng ban cần.
3. **An toàn vận hành:** Giữ nguyên `APPROVED` cho phép kho chờ nhập thêm hàng rồi mới xuất trọn vẹn yêu cầu mà không mất thông tin.

### 5.4. Ca kiểm thử bắt buộc
- **Đầu vào:** Yêu cầu #8 (`Gang tay cao su`, `status = APPROVED`, `quantity = 40`, `stock_quantity = 30`), gọi `POST /api/requests/8/issue` với `{ "deliveryType": "PICKUP" }`.
- **Kết quả mong đợi:**
  - HTTP `409 Conflict`, body chứa `{"error": ...}`.
  - Kiểm tra lại `GET /api/requests/8`: `status` vẫn là `APPROVED`, `quantity = 40`, `baseAmount = 720000`, `addedAmount = 0`, `handlingFee = 0`, `deliveryFee = 0`, `totalAmount = 0`, `issuedDate = null`.
  - Kiểm tra lại `GET /api/materials`: vật tư #6 (`Gang tay cao su`) vẫn còn `stockQuantity = 30`.

---

## 6. Bảng tổng hợp trạng thái và chuyển đổi hợp lệ

| Trạng thái hiện tại | `approve` | `increase` | `issue` |
|---|---|---|---|
| `PENDING` | → `APPROVED` (nếu `neededDate >= TODAY`) | Được phép (nếu đủ điều kiện) | `409 Conflict` |
| `APPROVED` | `409 Conflict` | Được phép (nếu đủ điều kiện) | → `ISSUED` (nếu đủ tồn kho) |
| `ISSUED` | `409 Conflict` | `409 Conflict` | `409 Conflict` |
| `REJECTED` | `409 Conflict` | `409 Conflict` | `409 Conflict` |

---

## 7. Các trường hợp biên cần kiểm thử

- **4.1:**
  - Tạo yêu cầu `quantity` không chia hết cho `packSize` (VD: vật tư #1 `packSize=5`, `quantity=7`) → `400`.
  - Tạo yêu cầu `neededDate = TODAY` (`2026-12-18`) → `201` (hợp lệ); `2026-12-17` → `400`.
  - Lọc `month=2026-12`: không trả #20 (`2025-12-10`) và #21 (`2025-12-19`).
  - Lọc `month=2026-13` hoặc `month=2026-2` → `400`.
  - Duyệt yêu cầu #1 (`neededDate = TODAY`) → `200`; duyệt #3 (`neededDate = 2026-12-17 < TODAY`) → `409`; duyệt #999 → `404`.
- **4.2:**
  - Tăng 1–20 đơn vị (100% đơn giá); tăng 21–40 đơn vị (bậc 1 + bậc 2); tăng 41–60 đơn vị (đủ 3 bậc); tăng 61 đơn vị → `400`.
  - Tăng bằng đúng tồn kho (`newQuantity == stockQuantity`) → `200`; vượt tồn kho 1 đơn vị → `409`.
  - Tăng lần thứ 4 trên yêu cầu #7 (`modify_count = 3`) → `409`.
  - Tăng yêu cầu `newQuantity <= oldQuantity` → `400`; `newQuantity` không chia hết `packSize` → `400`.
  - Tăng yêu cầu quá ngày cần (#3) → `409`; tăng yêu cầu `ISSUED`/`REJECTED` (#11, #13) → `409`; tăng ID không tồn tại (#999) → `404`.
- **4.3:**
  - Phí quản lý làm tròn xuống bội số 1.000 (VD: #4 hoặc phiếu có 2% lẻ trăm đồng); phí quản lý tối thiểu 10.000 (subtotal < 500.000).
  - Giao `DOOR` có phí 30.000 (subtotal < 2.000.000, VD #5 `subtotal = 600.000`) và miễn phí 0 VND (subtotal >= 2.000.000, VD #4 `subtotal = 2.500.000`).
  - Giao `PICKUP` luôn `deliveryFee = 0`.
  - `deliveryType` sai (VD `"EXPRESS"`, `null`, `""`) → `400`.
  - Xuất yêu cầu chưa duyệt (`PENDING`) → `409`; xuất lại yêu cầu đã `ISSUED` → `409`.
  - Xuất yêu cầu không đủ tồn kho (#8) → `409` và không đổi dữ liệu.
  - Báo cáo tháng `2026-12` (6 phiếu #13–#18, tổng `8.182.000`), tháng không có phiếu (`2026-01` → 0), tham số sai/thiếu → `400`.

---

## 8. Phạm vi KHÔNG làm

- Không làm đăng nhập, phân quyền người dùng (Authentication/Authorization).
- Không làm chức năng từ chối yêu cầu (`reject`), hủy yêu cầu (`cancel`), xóa yêu cầu, hoặc giảm số lượng.
- Không làm nhập kho / thêm-sửa-xóa vật tư (`materials` CRUD).
- Không làm xuất kho một phần (`PARTIALLY_ISSUED`).
- Không thay đổi cấu trúc bảng gốc `materials`, `issue_requests` hay dữ liệu mẫu gốc trong `init.sql`.
