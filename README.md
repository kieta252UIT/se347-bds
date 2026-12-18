# SE347 · Tìm kiếm và gợi ý bất động sản

Ứng dụng giúp người dùng tìm tin bán hoặc cho thuê, xem gợi ý và đăng tin bất động sản.
Đồ án dừng ở **Sprint 2** và được nộp dưới dạng demo chạy trên máy cá nhân bằng Docker.
Backend dùng cấu hình `demo-inmemory`, lưu dữ liệu trong RAM, không dùng Supabase và không cần PostgreSQL.

## Phạm vi Sprint 2

- **Khách** có thể tìm kiếm, lọc tin, xem chi tiết và xem gợi ý trên trang chủ.
- **Người dùng** có thể lưu tin yêu thích, đăng và quản lý tin, báo cáo vi phạm, xem ví và mua gói đẩy tin.
- **Kiểm duyệt viên** có thể duyệt hoặc từ chối tin, xử lý báo cáo và đề xuất khóa tài khoản.
- **Quản trị viên** có thể tra cứu tài khoản, quản lý vai trò và xử lý đề xuất khóa.

## Chạy demo trên Windows

Máy chỉ cần cài **Git** và **Docker Desktop**. Mở Docker Desktop và đợi Docker Engine chạy.
Đảm bảo hai cổng TCP **80** và **443** còn trống.
Bản demo chỉ cho phép truy cập từ máy này.
Lần build đầu cần kết nối Internet để tải các image và thư viện.

### 1. Lấy mã nguồn

Tính đến ngày 18/12/2026, [PR #46](https://github.com/kieta252UIT/se347-bds/pull/46) chưa được gộp vào `main`.
Mở PowerShell tại thư mục muốn lưu dự án rồi chạy hai lệnh sau.

```powershell
git clone --branch deploy/s2-local-docker https://github.com/kieta252UIT/se347-bds.git
Set-Location .\se347-bds
```

Sau khi PR được gộp, dùng `--branch main` trong lệnh clone.
Chạy các lệnh tiếp theo từ thư mục gốc chứa [docker-compose.yml](docker-compose.yml).

### 2. Khởi động và kiểm tra

```powershell
docker compose up -d --build
docker compose ps
```

Trong cột `STATUS`, đợi dòng `backend` có **(healthy)** và dòng `proxy` có **Up**.
Nếu thấy `health: starting`, đợi một lát rồi chạy lại `docker compose ps`.

### 3. Mở ứng dụng

Truy cập **[https://localhost](https://localhost)**. Caddy phục vụ giao diện React (SPA) và chuyển tiếp
các yêu cầu `/api` đến backend Spring Boot trên cùng nguồn HTTPS.

Trình duyệt có thể cảnh báo vì Caddy dùng chứng chỉ do CA nội bộ cấp (`tls internal`).
Nếu trình duyệt cho phép, chọn **Nâng cao** rồi tiếp tục đến `https://localhost` của bản demo.

<details>
<summary>Tùy chọn trên Windows · Tin cậy và gỡ chứng chỉ gốc của Caddy</summary>

Chỉ thực hiện với bản demo do bạn khởi chạy. Lệnh [certutil](https://learn.microsoft.com/en-us/windows-server/administration/windows-commands/certutil#-addstore) thêm chứng chỉ gốc vào kho tin cậy
của tài khoản Windows hiện tại. Phạm vi tin cậy áp dụng cho mọi chứng chỉ do CA này cấp.

```powershell
$crt = Join-Path $env:TEMP "se347-caddy-root.crt"
docker compose cp proxy:/data/caddy/pki/authorities/local/root.crt "$crt"
if ($LASTEXITCODE -eq 0) { certutil -user -addstore Root "$crt" }
```

Mở lại trình duyệt. Giữ tệp vừa sao chép để gỡ đúng chứng chỉ theo dấu vân tay sau khi demo.

```powershell
$crt = Join-Path $env:TEMP "se347-caddy-root.crt"
$thumbprint = [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($crt).Thumbprint
if ($thumbprint) { certutil -user -delstore Root $thumbprint }
```

</details>

## Tài khoản mẫu

Mật khẩu chung là **`Demo@123456`**. Các tài khoản đã được xác minh email.

| Email | Vai trò | Dữ liệu ban đầu |
|---|---|---|
| `user@se347.local` | Người dùng (`nguoi_dung`) | Ví 500.000 đ, 3 tin đã duyệt |
| `user2@se347.local` | Người dùng (`nguoi_dung`) | Ví 300.000 đ, 1 tin phòng trọ chờ duyệt |
| `kdv@se347.local` | Kiểm duyệt viên (`kiem_duyet_vien`) | 1 tin trong hàng chờ |
| `admin@se347.local` | Quản trị viên (`quan_tri_vien`) | 4 tài khoản trong hệ thống |

Người dùng vào [Đăng nhập](https://localhost/dang-nhap).
Kiểm duyệt viên và quản trị viên vào [Cổng nội bộ](https://localhost/staff/login) rồi chọn đúng vai trò.
**Đăng xuất trước khi đổi tài khoản.**

## Kịch bản demo với dữ liệu ban đầu

1. **Khách** — Mở [Tìm kiếm](https://localhost/tim-kiem), nhập `Grand Park`, bấm **Tìm kiếm** và mở tin căn hộ để xem giá, diện tích.
2. **Người dùng** (`user`) — Vào [Ví điện tử](https://localhost/vi-tien), kiểm tra số dư 500.000 đ và chọn một tin đã duyệt để xem giá gói đẩy tin.
3. **Chủ tin** (`user2`) — Mở [Quản lý tin](https://localhost/quan-ly-tin), chọn **Chờ duyệt** và tìm tin phòng trọ có gác lửng.
4. **Kiểm duyệt viên** (`kdv`) — Trong [Thẩm định tin đăng](https://localhost/kdv/tham-dinh), chọn **Xem và thẩm định** ở tin phòng trọ rồi bấm **Phê duyệt hiển thị công khai**.
5. **Chủ tin** (`user2`) — Đăng nhập lại, mở [Quản lý tin](https://localhost/quan-ly-tin) và kiểm tra tin phòng trọ trong mục **Đã duyệt**.
6. **Quản trị viên** (`admin`) — Vào [Quản lý tài khoản](https://localhost/admin/tai-khoan), tìm `user2@se347.local` và xem vai trò, trạng thái tài khoản.

## Dừng và chạy lại

**Mỗi lần backend khởi động lại, dữ liệu trở về mẫu ban đầu.**
Các thay đổi về tin đăng, số dư, tài khoản và ảnh tải lên trong phiên demo sẽ mất.

| Mục đích | Lệnh PowerShell |
|---|---|
| Dừng demo và gỡ các container | `docker compose down` |
| Chạy lại từ các image đã build | `docker compose up -d` |
| Đặt lại dữ liệu mẫu khi demo đang chạy | `docker compose restart backend` |

Sau khi khởi động lại, kiểm tra `docker compose ps` và đăng nhập lại khi backend đã `healthy`.

## Giới hạn của bản demo

- **Email và OTP** — Backend không gửi email thật. Theo mã nguồn, OTP cố định là `123456` cho cả xác minh đăng ký và đặt lại mật khẩu.
- **Thanh toán** — Ví dùng số dư mẫu để mua gói đẩy tin. Cổng thanh toán ở chế độ `unconfigured`, không có giao dịch tiền thật.
- **Bản đồ** — Backend ở chế độ `sandbox` chỉ kiểm tra giới hạn tọa độ và yêu cầu điền địa chỉ, khu vực. Bản đồ và gợi ý địa điểm trên biểu mẫu đăng tin cần Internet.
- **Ảnh** — Tin mẫu dùng ảnh PNG 1 × 1 pixel nên khung ảnh có thể trông trống. Một số ảnh minh họa cần Internet. Ảnh người dùng tải lên khi đăng tin chỉ lưu trong RAM.

## Xử lý lỗi thường gặp

| Hiện tượng | Cách xử lý trong PowerShell |
|---|---|
| Docker không kết nối được với engine | Mở Docker Desktop, đợi engine chạy và kiểm tra bằng `docker info` trước khi thử lại. |
| Cổng 80 hoặc 443 đang bận | Chạy `Get-NetTCPConnection -State Listen -LocalPort 80,443`. Tra `OwningProcess` trong Task Manager, giải phóng cổng rồi chạy lại lệnh khởi động. |
| Backend báo `unhealthy` hoặc mãi chưa sẵn sàng | Chạy `docker compose logs backend` để xem lỗi khởi động. Caddy đợi backend đạt trạng thái `healthy`. |

## Cấu trúc thư mục

- `frontend/src/` — Giao diện React, định tuyến và các hàm gọi API.
- `backend/src/` — Mã Spring Boot, cấu hình demo và kiểm thử.
- `proxy/` — Dockerfile đóng gói giao diện và cấu hình Caddy.
- `docs/` — Tài liệu thiết kế, phân quyền và kết quả kiểm thử.

## Phát triển và kiểm thử

Xem [ma trận quyền Sprint 2](docs/ma-tran-quyen-replay-va-thu-tu-khoa-sprint-2.md) và [kết quả kiểm thử ví, đẩy tin và báo cáo vi phạm](docs/kiem-thu/ket-qua-kiem-thu-s2-12-va-s2-17.md).
Để chạy đầy đủ [bộ kiểm thử backend](backend/TESTING_GUIDE.md), cần cấu hình **PostgreSQL riêng cho kiểm thử** với các biến `DB_TEST_*`. Bản demo Docker không cần bước này.
