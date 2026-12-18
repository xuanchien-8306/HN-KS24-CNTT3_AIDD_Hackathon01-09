# AGENTS.md — Quy ước dự án StockRoom Supply (AIDD Hackathon 01 — Đề 09)

Tài liệu này quy định các nguyên tắc kỹ thuật bắt buộc cho mọi agent và lập trình viên khi làm việc trên repository **StockRoom Supply**.

---

## 1. Công nghệ và kiến trúc hiện tại

- **Cấu trúc repository (thư mục gốc `starter-kit/`):**
  - `submission.md` — Phiếu nộp bài (chỉ cập nhật kết quả đã kiểm chứng ở bước cuối).
  - `sample-agent.diff` — Diff mẫu dùng để phản biện ở mục 4.4 (**tuyệt đối không sửa**).
  - `AGENTS.md`, `SPEC.md`, `PLAN.md` — Tài liệu chuẩn bị ở gốc repository.
  - `stockroom-supply/` — Mã nguồn ứng dụng:
    - `database/init.sql` — Script khởi tạo lại database `stockroom_db` và dữ liệu mẫu.
    - `backend/` — **Java 17**, **Spring Boot 3.3.5**, **Gradle**, **Spring Web**, **Spring Data JPA**, **MySQL (`mysql-connector-j`)**.
    - `frontend/` — **React 18**, **Vite 5** (port `5173`, proxy `/api` → `http://localhost:8080`).
- **Kiến trúc Backend (Layered Architecture):**
  - `com.stockroom.controller`: REST controllers mỏng, chỉ nhận request, trích tham số và gọi service.
  - `com.stockroom.service`: Chứa toàn bộ nghiệp vụ, kiểm tra hợp lệ, tính phí và quản lý `@Transactional`.
  - `com.stockroom.repository`: Spring Data JPA repositories (`JpaRepository`).
  - `com.stockroom.model`: JPA entities và enums (`Material`, `IssueRequest`, `MaterialCategory`, `RequestStatus`, `DeliveryType`, và entity bổ sung `QuantityIncreaseLog`).
  - `com.stockroom.dto`: Request/Response DTOs đơn giản (POJO có getter/setter, không dùng Lombok vì dự án không cài Lombok).
  - `com.stockroom.exception`: `ApiException` và `GlobalExceptionHandler`.
  - `com.stockroom.config`: `CorsConfig`.

---

## 2. Quy tắc đặt tên

- **Java:**
  - Package: viết thường (`com.stockroom.<layer>`).
  - Class / Enum: `PascalCase` (VD: `IssueRequestService`, `QuantityIncreaseLog`, `IssueSupplyRequest`).
  - Method / Field: `camelCase` (VD: `calculateIncreaseFee`, `stockQuantity`).
  - Constant: `UPPER_SNAKE_CASE` (VD: `MAX_INCREASE_COUNT`, `MIN_HANDLING_FEE`).
- **Database (MySQL):**
  - Tên bảng: `snake_case` số nhiều (`materials`, `issue_requests`, `quantity_increase_logs`).
  - Tên cột: `snake_case` (`pack_size`, `unit_price`, `needed_date`, `modify_count`, `added_amount`, `handling_fee`, `delivery_fee`, `total_amount`, `issued_date`).
- **API & JSON:**
  - URL path: chữ thường, số nhiều, phân tách bằng `-` nếu nhiều từ (`/api/materials`, `/api/requests`, `/api/requests/{id}/approve`, `/api/requests/{id}/increase`, `/api/requests/{id}/issue`, `/api/reports/monthly`).
  - Trường JSON và query parameter: `camelCase` (`materialId`, `departmentName`, `neededDate`, `newQuantity`, `deliveryType`).
- **Frontend (React):**
  - Component: `PascalCase`; hàm API và biến: `camelCase`; giữ nhất quán với `frontend/src/api/requestsApi.js` và `frontend/src/App.jsx`.

---

## 3. Quy tắc xử lý lỗi HTTP

- Mọi lỗi nghiệp vụ hoặc lỗi dữ liệu đầu vào phải ném `ApiException(HttpStatus, message)` để `GlobalExceptionHandler` trả thống nhất dạng JSON:
  ```json
  { "error": "<thong bao loi ro rang>" }
  ```
- Quy ước mã HTTP bắt buộc:
  - `200 OK`: GET thành công, thao tác cập nhật/chuyển trạng thái thành công (`approve`, `increase`, `issue`).
  - `201 Created`: Tạo mới yêu cầu thành công (`POST /api/requests`).
  - `400 Bad Request`: Thiếu trường bắt buộc, JSON sai cú pháp, sai kiểu dữ liệu, ngày/tháng sai định dạng hoặc không hợp lệ, `neededDate` ở quá khứ khi tạo mới, `quantity < 1`, không phải bội số `packSize`, `newQuantity <= oldQuantity`, tăng quá 60 đơn vị/lần, `deliveryType` không hợp lệ, tham số `status`/`month` không hợp lệ.
  - `404 Not Found`: Không tìm thấy `materialId` hoặc `requestId` trong database. **Không bao giờ gọi `Optional.get()` trực tiếp.**
  - `409 Conflict`: Xung đột trạng thái hoặc ràng buộc nghiệp vụ hiện hành — vượt tồn kho khi tạo/tăng/xuất, duyệt/tăng yêu cầu đã qua `neededDate`, duyệt yêu cầu không ở `PENDING`, tăng yêu cầu không ở `PENDING`/`APPROVED`, đã đạt giới hạn 3 lần tăng (`modifyCount >= 3`), xuất yêu cầu không ở `APPROVED`.
- Không để lỗi nghiệp vụ rơi thành `500 Internal Server Error`.

---

## 4. Quy tắc làm việc với Database

- Kết nối MySQL đọc từ `stockroom-supply/.env` qua `spring.config.import=optional:file:../.env[.properties]` (chạy backend từ thư mục `stockroom-supply/backend/`).
- `spring.jpa.hibernate.ddl-auto=update` và `spring.jpa.open-in-view=false`.
- Mọi thao tác ghi nhiều bảng hoặc cập nhật đồng thời `IssueRequest` + `Material` / `QuantityIncreaseLog` (`increaseQuantity`, `issueRequest`) **bắt buộc đánh dấu `@Transactional`** để đảm bảo tính nguyên tử (nếu ném lỗi 400/404/409 thì rollback hoàn toàn, không thay đổi tồn kho hay số liệu).
- Không đổi tên hoặc xóa cột có sẵn trong `materials` và `issue_requests`.
- Bảng mới (`quantity_increase_logs`) dùng `BIGINT AUTO_INCREMENT PRIMARY KEY` và khớp hoàn toàn kiểu dữ liệu với `IssueRequest` (`request_id BIGINT NOT NULL`, `created_at DATE NOT NULL`).
- Tiền tệ lưu bằng số nguyên VND (`INT`), không dùng `float`/`double` để lưu trữ.

---

## 5. Quy tắc xử lý ngày tháng và TODAY

- **Không bao giờ dùng `LocalDate.now()`** trong logic nghiệp vụ. Luôn lấy ngày hệ thống hiện tại qua `issueRequestService.getToday()` (đọc từ biến `STOCKROOM_TODAY`, mặc định `2026-12-18`).
- Ngày (`YYYY-MM-DD`) phải được parse nghiêm ngặt qua `parseStrictDate(...)` (regex `^\d{4}-\d{2}-\d{2}$` + `LocalDate.parse`).
- Tháng (`YYYY-MM`) phải được parse nghiêm ngặt qua `parseStrictMonth(...)` (regex `^\d{4}-\d{2}$` + `YearMonth.parse`).
- Khi lọc theo tháng, **luôn so sánh cả năm và tháng** (`YearMonth.from(date).equals(targetMonth)`), tuyệt đối không chỉ so sánh `getMonthValue()`.

---

## 6. Quy tắc viết API

- Giữ nguyên contract của các API đang hoạt động:
  - `GET /api/health` → `{ "ok": true, "today": "YYYY-MM-DD" }`
  - `GET /api/materials` → `{ "materials": [...] }`
  - `GET /api/requests` → `{ "requests": [...] }` (mở rộng thêm query param tùy chọn `month`)
  - `POST /api/requests` → `201`, `{ "request": {...} }`
- Các API mới tuân theo cùng kiểu bọc JSON object (`request`, `history`, `fee`, ...).
- Danh sách trả về sắp xếp ổn định theo `id ASC`.
- Không tự ý đổi HTTP method, đường dẫn hoặc cấu trúc JSON đã có.

---

## 7. Quy tắc giao tiếp giữa Frontend và Backend

- Frontend gọi Backend qua đường dẫn tương đối `/api/...` (Vite proxy chuyển tiếp tới `http://localhost:8080`), tập trung toàn bộ hàm gọi API trong `frontend/src/api/requestsApi.js`.
- Mọi phản hồi lỗi đọc `data.error` qua `parseResponse(res)` và hiển thị rõ trên banner lỗi của UI.
- Sau mỗi thao tác làm thay đổi dữ liệu (`create`, `approve`, `increase`, `issue`), Frontend phải tải lại danh sách yêu cầu, danh sách vật tư (để cập nhật tồn kho) và báo cáo/chi tiết nếu đang mở.

---

## 8. Những phần agent KHÔNG được tự ý thay đổi

- **Không sửa `sample-agent.diff`** dưới bất kỳ hình thức nào.
- **Không sửa `.env`**, không đọc/in/ghi mật khẩu database vào tài liệu, log hoặc commit.
- **Không đổi stack công nghệ** (không chuyển Maven, không thêm Lombok/TypeScript/Redux/Tailwind, không đổi phiên bản Java/Spring/React).
- **Không refactor ngoài phạm vi** các chức năng 4.1–4.3 hoặc phá vỡ cấu trúc package hiện có.
- **Không sửa dữ liệu mẫu gốc** trong `database/init.sql` (22 yêu cầu và 8 vật tư mẫu dùng cho chấm điểm).
- **Không tự ý `git reset`, `git checkout --`, xóa file hoặc `git push`** khi chưa có yêu cầu.

---

## 9. Yêu cầu kiểm thử trước khi báo hoàn thành

Trước khi xác nhận hoàn thành bất kỳ bước nào, phải thực hiện đủ:
1. **Backend build & unit/integration test:** chạy `./gradlew test` (Windows: `.\gradlew.bat test`) thành công 100%, bao phủ các ca thành công, ca lỗi và trường hợp biên.
2. **Kiểm thử chạy thật (API end-to-end):** nạp lại `database/init.sql`, chạy Backend, gọi thật từng endpoint bằng HTTP request (PowerShell `Invoke-RestMethod` / `curl`) để đối chiếu mã HTTP, JSON trả về và trạng thái DB.
3. **Frontend build:** chạy `npm run build` trong `stockroom-supply/frontend/` không có lỗi.
4. **Kiểm tra phạm vi Git:** xem `git status` và `git diff --stat` để đảm bảo không sửa file ngoài phạm vi và không lộ file nhạy cảm.
