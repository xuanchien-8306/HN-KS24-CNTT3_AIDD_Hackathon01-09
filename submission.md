# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 09
- **Họ và tên:** Tạ Xuân Chiến
- **Lớp:** K24CNTT3
- **Link repository GitHub:** https://github.com/xuanchien-8306/HN-KS24-CNTT3_AIDD_Hackathon01-09
- **Hệ điều hành:** Windows
- **Phiên bản Java, Node.js:** OpenJDK 17.0.21.1, Node.js v22.18.0 (npm 11.6.0)

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp xuất kho khi không đủ tồn kho (mục 4.3):

```text
- Quy ước dự án cho agent: AGENTS.md
- Đặc tả nghiệp vụ (Spec): SPEC.md
- Kế hoạch thực hiện (Plan): PLAN.md
- Quyết định nghiệp vụ xuất kho khi không đủ tồn kho (mục 4.3): SPEC.md — Mục 5 ("5. Quyết định nghiệp vụ: Xuất kho khi không đủ tồn kho (Mục 4.3)"), chọn phương án từ chối xuất toàn bộ yêu cầu (HTTP 409 Conflict), không xuất một phần, giữ nguyên trạng thái APPROVED, số lượng, tồn kho và các khoản tiền.
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Tạo yêu cầu, lọc theo tháng, duyệt)

Ghi đầu vào và kết quả chạy thật: ca thành công và ca lỗi (VD: tạo yêu cầu sai quy cách, lọc tháng `2026-12`, tháng sai, duyệt yêu cầu đã qua ngày cần, duyệt yêu cầu không tồn tại).

```shell
# Kiểm tra hệ thống
GET http://localhost:8080/api/health
# Tạo yêu cầu đúng quy cách (materialId=2, packSize=10, quantity=30)
POST http://localhost:8080/api/requests {"materialId":2,"departmentName":"Nhan su","neededDate":"2026-12-24","quantity":30}
# Tạo yêu cầu sai quy cách (quantity=25 không chia hết 10)
POST http://localhost:8080/api/requests {"materialId":2,"departmentName":"Nhan su","neededDate":"2026-12-24","quantity":25}
# Tạo yêu cầu vượt tồn kho (materialId=8, stock=12, quantity=20)
POST http://localhost:8080/api/requests {"materialId":8,"departmentName":"Ke toan","neededDate":"2026-12-24","quantity":20}
# Lọc tháng 2026-12 và kết hợp status=APPROVED; lọc tháng sai 2026-13
GET http://localhost:8080/api/requests?month=2026-12
GET http://localhost:8080/api/requests?month=2026-12&status=APPROVED
GET http://localhost:8080/api/requests?month=2026-13
# Duyệt: #1 (PENDING, neededDate=TODAY), #3 (quá ngày 2026-12-17), #4 (đã APPROVED), #999 (không tồn tại)
POST http://localhost:8080/api/requests/1/approve
POST http://localhost:8080/api/requests/3/approve
POST http://localhost:8080/api/requests/4/approve
POST http://localhost:8080/api/requests/999/approve
```

```text
HEALTH: 200 {"ok":true,"today":"2026-12-18"}
CREATE_OK: 201 {"request":{"id":23,"material":{"id":2,"name":"But bi Thien Long","packSize":10,"unitPrice":4000,"stockQuantity":300},"departmentName":"Nhan su","neededDate":"2026-12-24","quantity":30,"unitPrice":4000,"baseAmount":120000,"status":"PENDING"}}
CREATE_BAD_PACK: 400 {"error":"quantity must be a multiple of the pack size (10)"}
CREATE_OVER_STOCK: 409 {"error":"Not enough stock for this material"}
FILTER_2026-12: 200 count=18 ids=[1,2,3,4,5,6,7,8,11,12,13,14,15,16,17,18,22,23] (không lẫn #20, #21 của năm 2025)
FILTER_2026-12_APPROVED: 200 count=3 ids=[4,5,8] (không lẫn #9 của 2027-01)
FILTER_BAD_MONTH: 400 {"error":"month is not a valid month"}
APPROVE_OK_#1: 200 {"request":{"id":1,"status":"APPROVED","neededDate":"2026-12-18","quantity":20,"material":{"id":1,"stockQuantity":150}}} (tồn kho giữ nguyên 150)
APPROVE_PAST_#3: 409 {"error":"The needed date has passed"}
APPROVE_WRONG_STATUS_#4: 409 {"error":"Only PENDING requests can be approved"}
APPROVE_404_#999: 404 {"error":"Request not found"}
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Tăng số lượng và lịch sử)

Ghi các ca: thêm 1–20 đơn vị, thêm từ 21 đơn vị, tăng vượt tồn kho, tăng bằng đúng tồn kho, tăng lần thứ 4, số lượng mới sai, yêu cầu đã qua ngày cần, xem lịch sử.

```shell
# Tăng 1–20 đơn vị (#1: 20->30, +10, giá 72.000)
POST http://localhost:8080/api/requests/1/increase {"newQuantity":30}
# Tăng 21–40 đơn vị (#2: 50->80, +30, giá 4.000)
POST http://localhost:8080/api/requests/2/increase {"newQuantity":80}
# Tăng >40 đơn vị (#5: 100->150, +50, giá 6.000)
POST http://localhost:8080/api/requests/5/increase {"newQuantity":150}
# Tăng bằng đúng tồn kho (#4: 10->25, stock=25)
POST http://localhost:8080/api/requests/4/increase {"newQuantity":25}
# Tăng vượt tồn kho (#6: 6->13, stock=12)
POST http://localhost:8080/api/requests/6/increase {"newQuantity":13}
# Tăng lần thứ 4 (#7: modify_count=3)
POST http://localhost:8080/api/requests/7/increase {"newQuantity":70}
# Số lượng mới <= cũ và số thực (không phải số nguyên)
POST http://localhost:8080/api/requests/1/increase {"newQuantity":25}
POST http://localhost:8080/api/requests/1/increase {"newQuantity":35.5}
# Yêu cầu đã qua ngày cần (#3)
POST http://localhost:8080/api/requests/3/increase {"newQuantity":12}
# Xem chi tiết & lịch sử đã lưu trong DB
GET http://localhost:8080/api/requests/5
```

```text
INC_1_20_#1: 200 fee=720000 (10*72000), qty=30, modifyCount=1, addedAmount=720000, status=APPROVED, history=[{id:1,oldQuantity:20,newQuantity:30,addedQuantity:10,fee:720000,createdAt:"2026-12-18"}]
INC_21_40_#2: 200 fee=116000 (20*4000+10*3600), qty=80, modifyCount=1, addedAmount=116000, status=PENDING
INC_OVER_40_#5: 200 fee=276000 (20*6000+20*5400+10*4800), qty=150, modifyCount=1, addedAmount=276000, status=APPROVED
INC_EXACT_STOCK_#4: 200 fee=3750000 (15*250000), qty=25, stockQuantity=25 (không giảm tồn kho)
INC_OVER_STOCK_#6: 409 {"error":"Not enough stock for the new quantity"}
INC_4TH_#7: 409 {"error":"Maximum increase limit (3) reached"}
INC_BAD_QTY_#1: 400 {"error":"newQuantity must be greater than the current quantity"}
INC_FLOAT_#1: 400 {"error":"Invalid JSON payload"}
INC_PAST_#3: 409 {"error":"The needed date has passed"}
DETAIL_HISTORY_#5: 200 {"request":{"id":5,"quantity":150,"modifyCount":1,"addedAmount":276000,"material":{"id":5,"stockQuantity":400}},"history":[{"id":3,"requestId":5,"oldQuantity":100,"newQuantity":150,"addedQuantity":50,"fee":276000,"createdAt":"2026-12-18"}]}
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Xuất kho và báo cáo)

Ghi các ca: phí quản lý làm tròn xuống, phí quản lý tối thiểu, giao tận nơi có phí và được miễn phí, tồn kho giảm sau khi xuất, cách giao sai, xuất yêu cầu chưa duyệt, xuất khi không đủ tồn kho (theo quyết định của bạn), báo cáo một tháng, báo cáo sai tham số.

```shell
# Báo cáo tháng trên dữ liệu init.sql (2026-12, tháng rỗng 2026-01, năm khác 2025-12, sai/thiếu tham số)
GET http://localhost:8080/api/reports/monthly?month=2026-12
GET http://localhost:8080/api/reports/monthly?month=2026-01
GET http://localhost:8080/api/reports/monthly?month=2025-12
GET http://localhost:8080/api/reports/monthly?month=2026-13
GET http://localhost:8080/api/reports/monthly
# Xuất #9 PICKUP (tạm tính 2.160.000 -> 2%=43.200 làm tròn xuống 43.000, tồn kho 150->120)
POST http://localhost:8080/api/requests/9/issue {"deliveryType":"PICKUP"}
# Xuất #5 DOOR có phí (tạm tính 876.000 < 1.500.000 -> QL 17.000, giao 30.000, tồn kho 400->250)
POST http://localhost:8080/api/requests/5/issue {"deliveryType":"DOOR"}
# Xuất #1 DOOR miễn phí (tạm tính 2.160.000 >= 1.500.000 -> QL 43.000, giao 0, tồn kho 120->90)
POST http://localhost:8080/api/requests/1/issue {"deliveryType":"DOOR"}
# Xuất #23 không truyền body -> mặc định PICKUP, phí quản lý tối thiểu 10.000 (tạm tính 120.000)
curl.exe -s -X POST http://localhost:8080/api/requests/23/issue
# Các ca lỗi: cách giao sai, chưa duyệt (#2), không đủ tồn kho (#8: qty=40 > stock=30)
POST http://localhost:8080/api/requests/4/issue {"deliveryType":"EXPRESS"}
POST http://localhost:8080/api/requests/2/issue {"deliveryType":"PICKUP"}
POST http://localhost:8080/api/requests/8/issue {"deliveryType":"PICKUP"}
GET http://localhost:8080/api/requests/8
# Báo cáo 2026-12 sau khi xuất thêm 4 yêu cầu
GET http://localhost:8080/api/reports/monthly?month=2026-12
```

```text
REPORT_BEFORE_2026-12: 200 {"month":"2026-12","totalRequests":6,"totalQuantity":326,"totalAmount":8182000,"byCategory":[{"category":"OFFICE","requestCount":2,"totalQuantity":100,"totalAmount":3187000},{"category":"CLEANING","requestCount":2,"totalQuantity":220,"totalAmount":1599000},{"category":"IT","requestCount":2,"totalQuantity":6,"totalAmount":3396000}]}
REPORT_EMPTY_2026-01: 200 {"month":"2026-01","totalRequests":0,"totalQuantity":0,"totalAmount":0,"byCategory":[{"category":"OFFICE","requestCount":0,"totalQuantity":0,"totalAmount":0},{"category":"CLEANING","requestCount":0,"totalQuantity":0,"totalAmount":0},{"category":"IT","requestCount":0,"totalQuantity":0,"totalAmount":0}]}
REPORT_2025-12: 200 {"month":"2025-12","totalRequests":2,"totalQuantity":66,"totalAmount":4550000,"byCategory":[{"category":"OFFICE","requestCount":1,"totalQuantity":50,"totalAmount":3672000},{"category":"CLEANING","requestCount":1,"totalQuantity":16,"totalAmount":878000},{"category":"IT","requestCount":0,"totalQuantity":0,"totalAmount":0}]}
REPORT_BAD_MONTH: 400 {"error":"month is not a valid month"}
REPORT_MISSING_MONTH: 400 {"error":"month must be a valid YYYY-MM month"}
ISSUE_FLOOR_PICKUP_#9: 200 status=ISSUED, deliveryType=PICKUP, handlingFee=43000, deliveryFee=0, totalAmount=2203000, issuedDate="2026-12-18", stockQuantity=120
ISSUE_DOOR_FEE_#5: 200 status=ISSUED, deliveryType=DOOR, handlingFee=17000, deliveryFee=30000, totalAmount=923000, issuedDate="2026-12-18", stockQuantity=250
ISSUE_DOOR_FREE_#1: 200 status=ISSUED, deliveryType=DOOR, handlingFee=43000, deliveryFee=0, totalAmount=2203000, issuedDate="2026-12-18", stockQuantity=90
ISSUE_MIN_DEFAULT_#23: 200 status=ISSUED, deliveryType=PICKUP, handlingFee=10000, deliveryFee=0, totalAmount=130000, issuedDate="2026-12-18", stockQuantity=270
ISSUE_BAD_DELIVERY_#4: 400 {"error":"deliveryType must be PICKUP or DOOR"}
ISSUE_NOT_APPROVED_#2: 409 {"error":"Only APPROVED requests can be issued"}
ISSUE_NO_STOCK_#8: 409 {"error":"Not enough stock to issue this request"}
VERIFY_#8_UNCHANGED: 200 status=APPROVED, quantity=40, handlingFee=0, deliveryFee=0, totalAmount=0, issuedDate=null, stockQuantity=30
REPORT_AFTER_2026-12: 200 {"month":"2026-12","totalRequests":10,"totalQuantity":566,"totalAmount":13641000,"byCategory":[{"category":"OFFICE","requestCount":5,"totalQuantity":190,"totalAmount":7723000},{"category":"CLEANING","requestCount":3,"totalQuantity":370,"totalAmount":2522000},{"category":"IT","requestCount":2,"totalQuantity":6,"totalAmount":3396000}]}
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `IssueRequestService.listRequests` (`sample-agent.diff` dòng 231–233):<br>`.filter(r -> r.getNeededDate().getMonthValue() == targetMonth.getMonthValue())` | Lọc theo `month=YYYY-MM` chỉ so sánh số tháng (1–12), bỏ qua năm. Khi gọi `GET /api/requests?month=2026-12`, kết quả trả nhầm cả yêu cầu **#20** (`needed_date = 2025-12-10`, Ke toan) và **#21** (`needed_date = 2025-12-19`, Hanh chinh) của năm 2025. | So sánh cả năm và tháng:<br>`.filter(r -> YearMonth.from(r.getNeededDate()).equals(targetMonth))` |
| 2 | `IssueRequestService.increaseQuantity` (`sample-agent.diff` dòng 285):<br>`IssueRequest request = issueRequestRepository.findById(requestId).get();` | Gọi thẳng `Optional.get()` không kiểm tra tồn tại. Dữ liệu mẫu chỉ có ID 1–22; khi gọi `POST /api/requests/999/increase` với `{"newQuantity": 30}`, Java ném `NoSuchElementException` làm API trả **HTTP 500 Internal Server Error** thay vì **404 Not Found**. | Dùng helper có sẵn:<br>`IssueRequest request = findRequest(requestId);` (ném `ApiException(HttpStatus.NOT_FOUND, "Request not found")`). |
| 3 | `IssueRequestService.increaseQuantity` (`sample-agent.diff` dòng 306–308):<br>`if (request.getModifyCount() > MAX_INCREASE_COUNT)` (`MAX_INCREASE_COUNT = 3`) | Lỗi biên off-by-one (`>` thay vì `>=`), cho phép tăng thêm **lần thứ 4**. Trên dữ liệu mẫu, yêu cầu **#7** (`Giay ve sinh cuon`, `quantity = 60`, `status = PENDING`, `modify_count = 3`, `needed_date = 2026-12-29`) gọi tăng lên `70` vẫn thành công (`modify_count` lên `4`, cộng thêm `60.000 VND`) thay vì bị từ chối **409 Conflict**. | Đổi điều kiện thành:<br>`if (request.getModifyCount() >= MAX_INCREASE_COUNT)` |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
--- git log --oneline ---
988b6ec feat: upgrade frontend UI/UX with modals and Vietnamese error handling
a53a83d feat: implement quantity increase, issue supply, and monthly report backend
8952d53 docs: add AGENTS.md, SPEC.md, and PLAN.md
957859b feat: implement request approval and month filtering
22cfe0a chore: initialize original starter-kit
(Sau đó là commit cuối hoàn thiện submission.md.)

--- git diff --stat 22cfe0a HEAD (trước commit submission.md) ---
 AGENTS.md                                          |  120 ++
 PLAN.md                                            |  144 +++
 SPEC.md                                            |  220 ++++
 .../controller/IssueRequestController.java         |   34 +-
 .../com/stockroom/controller/ReportController.java |   23 +
 .../com/stockroom/dto/IncreaseQuantityRequest.java |   13 +
 .../java/com/stockroom/dto/IssueSupplyRequest.java |   13 +
 .../com/stockroom/model/QuantityIncreaseLog.java   |   61 +
 .../stockroom/repository/MaterialRepository.java   |    9 +
 .../repository/QuantityIncreaseLogRepository.java  |    9 +
 .../com/stockroom/service/IssueRequestService.java |  236 +++-
 .../src/main/resources/application.properties      |    1 +
 .../controller/IssueRequestControllerTest.java     |  140 +++
 .../stockroom/service/IssueRequestServiceTest.java |  456 ++++++++
 stockroom-supply/frontend/index.html               |    2 +-
 stockroom-supply/frontend/src/App.jsx              | 1197 ++++++++++++++++++--
 stockroom-supply/frontend/src/api/requestsApi.js   |   69 +-
 stockroom-supply/frontend/src/components/Modal.jsx |   69 ++
 stockroom-supply/frontend/src/styles.css           |  798 ++++++++++++-
 .../frontend/src/utils/errorTranslator.js          |   67 ++
 20 files changed, 3531 insertions(+), 150 deletions(-)

--- git status ---
On branch main
nothing to commit, working tree clean

--- .\gradlew.bat test --rerun-tasks (backend/) ---
BUILD SUCCESSFUL in 23s
IssueRequestControllerTest: tests="8" failures="0" errors="0" skipped="0"
IssueRequestServiceTest:    tests="21" failures="0" errors="0" skipped="0"
Tổng: 29/29 tests PASS.

--- npm run build (frontend/) ---
vite v5.4.21 building for production...
✓ 34 modules transformed.
dist/index.html                   0.43 kB │ gzip:  0.32 kB
dist/assets/index-CCwyGl3Z.css   10.37 kB │ gzip:  2.72 kB
dist/assets/index-D7eVbYnk.js   175.27 kB │ gzip: 54.11 kB
✓ built in 762ms

Nhận xét: Toàn bộ tệp sửa đổi và thêm mới đều nằm trong phạm vi yêu cầu 4.1–4.5 (Backend, Frontend, tài liệu chuẩn bị và phiếu nộp bài); không chỉnh sửa `sample-agent.diff`, không sửa `.env`, giữ nguyên cả 2 file `.gitignore` và không đưa `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/` vào Git.
```
