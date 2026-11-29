# Báo cáo kết quả kiểm thử tích hợp & thực nghiệm Sprint 2 — Gói Ví/Đẩy tin (`S2-17`) và Gói Báo cáo vi phạm & Cạnh tranh (`S2-12`)

- **Người thực hiện:** Trần Quốc Khánh
- **Ngày thực hiện:** `29/11/2026`
- **Nhánh tích hợp:** `sprint2/Khanh-task-29-11-2026` (gộp nền `main` / `S2-02` `#24`, `S2-05` `#25`, `S2-11` `#26` và `S2-06` `#28`)
- **Mã lần chạy (Run-ID):** `RUN-S2-20261129-KHANH-01`
- **Phạm vi Backlog Sprint 2:**
  1. **Task 1 (`S2-17` — Dòng 89 CSV, Gói Tích hợp, 1 giờ):** *"Rà đường dẫn và chạy smoke ví trên bản tích hợp, tự động hóa bước ổn định"*
  2. **Task 2 (`S2-12` — Dòng 80 CSV, Gói Kiểm thử, 3 giờ):** *"Chạy ca 4/5/6 báo cáo, đồng thời, ảnh, tin chuyển chờ và replay"*

---

## 1. Kết quả Task 1 (`S2-17`): Rà soát đồng bộ đường dẫn & Tự động hóa Smoke Ví trên bản tích hợp

### 1.1. Bảng đối chiếu rà soát đường dẫn (Frontend SPA $\leftrightarrow$ Reverse Proxy $\leftrightarrow$ Backend Spring MVC)

| Tầng | Đường dẫn / Endpoint | File định nghĩa / Sử dụng | Bảo vệ & Quyền | Kết quả rà soát |
| :--- | :--- | :--- | :--- | :--- |
| **Frontend SPA Route** | `/vi-tien` | `frontend/src/routes/index.tsx` $\rightarrow$ `WalletPage.tsx` | `ProtectedRoute` | **ĐẠT** — Đồng bộ từ menu Avatar (`Header.tsx`), trang Hồ sơ (`ProfilePage.tsx`: *"Ví điện tử và Gói đẩy tin"*) và trang Quản lý tin (`MyPropertiesPage.tsx`). |
| **Frontend SPA Route** | `/quan-ly-tin` | `frontend/src/routes/index.tsx` $\rightarrow$ `MyPropertiesPage.tsx` | `ProtectedRoute` | **ĐẠT** — Đồng bộ hai chiều với nút *"Quản lý tin của tôi"* / *"Đến trang Quản lý tin đăng"* trên `WalletPage.tsx`. |
| **Reverse Proxy** | `/api`, `/api/*` | `proxy/Caddyfile`, `proxy/nginx.conf`, `frontend/vite.config.ts` | Same-Origin HTTPS, `Cache-Control: no-store`, `Vary: Cookie` | **ĐẠT** — Định tuyến nguyên vẹn `/api/*` về Backend `:8080`, không fallback nhầm sang `index.html`. |
| **Backend API** | `GET /api/me/wallet` (alias `/api/wallet/me`) | `ViDienTuController.java` + `WebConfig.java` + `walletService.ts` | Phiên đăng nhập hợp lệ (`NGUOI_DUNG`) | **ĐẠT** — Không bị nhân đôi `/api/api/...`, trả đúng số dư và sổ giao dịch gần đây. |
| **Backend API** | `POST /api/me/wallet/seed-test-balance` (alias `/api/wallet/seed-test-balance`) | `ViDienTuController.java` + `walletService.ts` | Origin + CSRF (`X-CSRF-Token`) + cờ cấu hình thử nghiệm | **ĐẠT** — Tự động chặn `403 KHONG_CHO_PHEP_KHOI_TAO_SO_DU_THU` khi tắt cờ, và ghi sổ nguyên tử khi bật trong môi trường kiểm thử. |
| **Backend API** | `GET /api/listings/{listingId}/boost-quote` (alias `/packages/current`) | `QuanLyGoiDayTinController.java` + `walletService.ts` | Chủ tin đăng nhập hợp lệ | **ĐẠT** — Trả đúng trạng thái tin, số dư ví, danh mục 2 gói (`GOI_7_NGAY: 49.000đ`, `GOI_30_NGAY: 179.000đ`) và cờ `canXacNhanCongDon`. |
| **Backend API** | `POST /api/listings/{listingId}/boost-purchases` (alias `/packages/purchase`) | `QuanLyGoiDayTinController.java` + `walletService.ts` | Origin + CSRF + `Idempotency-Key` + Khóa dòng tuần tự `[1] -> [2] -> [4] -> [6] -> [8]` | **ĐẠT** — Thực thi nguyên tử trừ ví, ghi sổ giao dịch, tạo/cộng dồn gói đẩy tin theo `Q16` và phát lại Replay từ `ket_qua_json`. |

### 1.2. Kết quả tự động hóa 6 bước ổn định Smoke Ví (`WalletIntegrationSmokeTest.java`)

Bộ kiểm thử tự động [WalletIntegrationSmokeTest.java](file:///d:/DoAnCongNgheWeb/se347-bds/backend/src/test/java/com/realestates/backend/wallet/WalletIntegrationSmokeTest.java) và [WalletPackageControllerMockMvcTest.java](file:///d:/DoAnCongNgheWeb/se347-bds/backend/src/test/java/com/realestates/backend/wallet/controller/WalletPackageControllerMockMvcTest.java) chạy qua toàn bộ tầng Spring MVC (`WebConfig` + `CsrfAndOriginProtectionFilter` + `CurrentPermissionAndCsrfService` + các Controller thật):

| Bước | Nội dung bước ổn định được tự động hóa | Kỳ vọng (Oracle) | Kết quả thực tế (`RUN-S2-20261129-KHANH-01`) | Trạng thái |
| :--- | :--- | :--- | :--- | :--- |
| **Bước 1** | Xin CSRF (`GET /api/csrf`) $\rightarrow$ Đăng tin mới (`POST /api/listings`) $\rightarrow$ Duyệt tin sang `da_duyet` $\rightarrow$ Kiểm tra `GET /api/me/listings` | Tin chuyển từ `cho_kiem_duyet` (báo giá `duDieuKienMua = false`) sang `da_duyet` | `201 Created` $\rightarrow$ `GET /api/me/listings` trả `trangThai = "da_duyet"` | **PASS** |
| **Bước 2** | Mở ví (`GET /api/me/wallet` & `/api/wallet/me`) $\rightarrow$ Nạp số dư thử nghiệm `500.000 VNĐ` (`POST /api/me/wallet/seed-test-balance`) | Số dư từ `0 VNĐ` lên `500.000 VNĐ`, ghi 1 bút toán `khoi_tao_thu_nghiem` (`chieuBienDong = "cong"`, `soDuSau = 500000`) | `200 OK`, `soDuVnd = 500000`, `giaoDichGanDay.length = 1` | **PASS** |
| **Bước 3** | Xem báo giá gói đẩy tin (`GET /api/listings/{id}/boost-quote` & alias `/packages/current`) | `duDieuKienMua = true`, `canXacNhanCongDon = false`, `cacGoiHoTro` trả 2 gói `49.000 VNĐ` và `179.000 VNĐ` | `200 OK`, khớp toàn bộ trường báo giá | **PASS** |
| **Bước 4** | Mua mới gói 7 ngày (`POST /api/listings/{id}/boost-purchases`, `maGoi = GOI_7_NGAY`, `Idempotency-Key = SMOKE_BUY_7D`) | Trừ `49.000 VNĐ`, số dư còn `451.000 VNĐ`, `goi.trangThai = "dang_hoat_dong"`, hạn còn lại `604.800` giây (+7 ngày) | `200 OK`, `thanhCong = true`, `soDuConLaiVnd = 451000`, `goi.thoiLuongConLaiGiay = 604800` | **PASS** |
| **Bước 5** | Gửi lại đúng `Idempotency-Key = SMOKE_BUY_7D` (Replay) & thử gửi cùng key nhưng khác `maGoi` | Cùng payload phát lại nguyên `maGiaoDich`, `goi.id` và `soDuConLaiVnd = 451000`; khác payload trả `409 XUNG_DOT_MA_Y_DINH` | Phát lại chuẩn snapshot `ket_qua_json`, không trừ tiền lần 2; khác payload trả `409` | **PASS** |
| **Bước 6** | Mua cộng dồn gói 30 ngày (`GOI_30_NGAY`, `179.000 VNĐ`) theo luật `Q16` & Kiểm toán sổ giao dịch trên `GET /api/me/wallet` | Chưa bật `dongYCongDon` trả `409 CAN_XAC_NHAN_CONG_DON`; bật `dongYCongDon = true` nối tiếp hạn lên `3.196.800` giây (+37 ngày), số dư còn `272.000 VNĐ`, sổ giao dịch có đúng 3 bút toán (`mua_goi: -179.000`, `mua_goi: -49.000`, `khoi_tao_thu_nghiem: +500.000`) khớp tuyệt đối | `200 OK`, `thanhCong = true`, `soDuConLaiVnd = 272000`, 3 bút toán khớp chuỗi số dư | **PASS** |

---

## 2. Kết quả Task 2 (`S2-12`): Chạy ca 4/5/6 báo cáo, đồng thời, ảnh, tin chuyển chờ và replay

Đối chiếu với tài liệu dữ liệu & kỳ vọng chuẩn [du-lieu-ky-vong-bao-cao-vi-pham-canh-tranh-s2.md](file:///d:/DoAnCongNgheWeb/se347-bds/docs/kiem-thu/du-lieu-ky-vong-bao-cao-vi-pham-canh-tranh-s2.md) (`S2-05`) và hợp đồng `S2-02` ([ma-tran-quyen-replay-va-thu-tu-khoa-sprint-2.md](file:///d:/DoAnCongNgheWeb/se347-bds/docs/ma-tran-quyen-replay-va-thu-tu-khoa-sprint-2.md)):

### 2.1. Bảng kết quả chi tiết từng biến thể Ca gửi báo cáo (`KV-BC-01` $\rightarrow$ `KV-BC-10`)

| Mã KV | Biến thể | Truy vết | Dữ liệu & Thao tác | Kỳ vọng (Oracle) | Kết quả API / Unit & PostgreSQL | Trạng thái |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`KV-BC-01`** | **(a) 4 báo cáo gửi lần 5** | `AC-06.1`, `BR-04` | `L-PUB`; `R1` đã có `B(4)` trong 24h; gửi báo cáo thứ 5 với ý định mới | `201 Created`, `trangThai = cho_xu_ly`, tổng báo cáo của `(R1, L-PUB)` = `5` | `GuiBaoCaoViPhamUnitTest`, `GuiBaoCaoViPhamApiTests`: `201 Created`, tổng = `5` | **PASS** |
| **`KV-BC-01`** | **(b) 5 báo cáo gửi lần 6** | `AC-06.1`, `BR-04` | `L-PUB`; `R1` đã có `B(5)` trong 24h; gửi báo cáo thứ 6 kèm ảnh tạm | `429 VUOT_HAN_MUC_BAO_CAO`, tổng giữ nguyên `5`, ảnh tạm chuyển sang `cho_don` | `GuiBaoCaoViPhamApiTests`: `429 Too Many Requests`, tổng = `5`, ảnh tạm = `cho_don` | **PASS** |
| **`KV-BC-02`** | **(a) Cũ nhất ở `t0 - 23h59m59s`** | `AC-06.1`, `BR-04` | `R1` có 5 báo cáo trong `[t0 - 24h, t0]`, cũ nhất tại `t0 - 23h59m59s`; gửi mới tại `t0` | Bị chặn `429 VUOT_HAN_MUC_BAO_CAO` do cả 5 báo cáo còn trong cửa sổ 24h | `GuiBaoCaoViPhamUnitTest`, `GuiBaoCaoViPhamApiTests`: `namTrongCuaSo24Gio = true`, chặn `429` | **PASS** |
| **`KV-BC-02`** | **(b) Cũ nhất ở `t0 - 24h00m01s`** | `AC-06.1`, `BR-04` | Báo cáo cũ nhất trượt ra ngoài cửa sổ tại `t0 - 24h00m01s` (trong cửa sổ còn 4); gửi mới tại `t0` | Được nhận `201 Created` (tổng trong cửa sổ 24h = `5`) | `GuiBaoCaoViPhamUnitTest`, `GuiBaoCaoViPhamApiTests`, `PostgreSqlGuiBaoCaoTests#demLaiBien24GioSauKhiChoKhoaTin`: `201 Created` | **PASS** |
| **`KV-BC-02`** | **(c) Biên đóng `t0 - 24h00m00s`** | `AC-06.1`, `S2-02 Bảng 4.3` | Báo cáo cũ nhất đúng tại mốc `t0 - 24h00m00s` (đoạn đóng `[t0 - 24h, t0]`) | Theo hợp đồng `S2-02` Bảng 4.3 (`gui_luc >= mocBatDau24Gio`): tính trong cửa sổ, chặn lần 6; khi trượt qua `t0 + 1s` thì được nhận | `GuiBaoCaoViPhamUnitTest`, `PostgreSqlGuiBaoCaoTests#demLaiBien24GioSauKhiChoKhoaTin`: khớp tuyệt đối | **PASS** |
| **`KV-BC-03`** | **(a) `R1` gửi cho `L-PUB-2`<br>(b) `R2` gửi cho `L-PUB`** | `BR-04` | `R1` đã chạm trần `B(5)` trên `L-PUB`; `R1` gửi cho `L-PUB-2` và `R2` gửi cho `L-PUB` | Cả hai đều được nhận `201 Created`; bộ đếm cô lập theo cặp `(nguoi_gui_id, tin_id)` | `GuiBaoCaoViPhamApiTests#kiemTraBien5BaoCaoVaCuaSo24Gio`: cả 2 trả `201 Created` | **PASS** |
| **`KV-BC-04`** | **(a) Thiếu `lyDo`<br>(b) `lyDo = ""`<br>(c) `lyDo = "   "`** | `FR-06`, `UC-09` | Gửi báo cáo thiếu `lyDo`, chuỗi rỗng hoặc toàn khoảng trắng (kèm ảnh tạm) | Chặn `400 DU_LIEU_KHONG_HOP_LE`, không tạo báo cáo, không tăng bộ đếm, ảnh tạm chuyển `cho_don` | `GuiBaoCaoViPhamUnitTest#kiemTraDauVaoBaoCao`, `GuiBaoCaoViPhamApiTests`: `400 Bad Request` | **PASS** |
| **`KV-BC-05`** | **(a) 0 ảnh<br>(b) 1 ảnh<br>(c) 5 ảnh** | `AC-06.2`, `Q26` | Gửi báo cáo với `[]`, `[E1]`, `[E1..E5]` thuộc `R1` ở trạng thái `tam` | `201 Created`, gắn đúng số ảnh với `trang_thai = da_gan` và `thu_tu = 1..k` | `GuiBaoCaoViPhamApiTests#kiemTraBienSoLuongVaQuyenAnhBangChung`: `201 Created`, `da_gan`, `thu_tu 1..5` | **PASS** |
| **`KV-BC-05`** | **(d) 6 ảnh / trùng UUID / ảnh người khác** | `AC-06.2`, `Q26` | Gửi báo cáo với 6 ảnh, trùng UUID, hoặc trộn ảnh của `R2` | Chặn `400 DU_LIEU_KHONG_HOP_LE`, không lưu báo cáo, dọn các ảnh `tam` hợp lệ của `R1` sang `cho_don` (ảnh của `R2` giữ nguyên `tam`) | `GuiBaoCaoViPhamApiTests#kiemTraBienSoLuongVaQuyenAnhBangChung`, `FlywayMigrationTests`: `400` / SQLState `23514`, dọn đúng `cho_don` | **PASS** |
| **`KV-BC-06`** | **(a) `E-JPG-1`<br>(b) `E-PNG`<br>(c) `E-WEBP`<br>(f) `E-10M-OK` (`10.000.000` byte)** | `AC-06.2`, `Q26` | Kiểm tra magic bytes thật JPEG, PNG, WebP và biên dung lượng đúng `10.000.000` byte | Được nhận hợp lệ ở cả `KiemTraAnh` và constraint `ck_anh_bc_mime` / `ck_anh_bc_kich_thuoc` của bảng `se214.anh_bang_chung` | `GuiBaoCaoViPhamUnitTest#kiemTraDinhDangVaKichThuocAnhBangChung`, `FlywayMigrationTests`: HỢP LỆ | **PASS** |
| **`KV-BC-06`** | **(d) `E-PDF`<br>(e) `E-GIA` (giả `.jpg`)<br>(g) `E-10M-OVER` (`10.000.001` byte)** | `AC-06.2`, `Q26` | Tệp PDF `%PDF-1.7`, tệp đuôi `.jpg` nhưng byte không phải ảnh thật, và ảnh vượt 1 byte (`10.000.001` byte) | Bị từ chối bởi `KiemTraAnh.nhanDang` / `kichThuocHopLe` và bị PostgreSQL chặn bằng SQLState `23514` (`CHECK violation`) | `GuiBaoCaoViPhamUnitTest#kiemTraDinhDangVaKichThuocAnhBangChung`, `FlywayMigrationTests`: BỊ CHẶN ĐÚNG | **PASS** |
| **`KV-BC-07`** | **Mục tiêu `L-PUB`, `L-SUA-CHO`, `L-SUA-TUCHOI`, `L-XOA`, `L-GO`, `L-PUB-K`** | `AC-06.3`, `BR-01`, `QD-S2-01` | Gửi báo cáo mới vào từng trạng thái tin mục tiêu (và chủ tự báo cáo tin mình) | `L-PUB` $\rightarrow$ `201`; `L-SUA-CHO` $\rightarrow$ `409 TRANG_THAI_KHONG_HOP_LE`; `L-SUA-TUCHOI` / `L-XOA` / `L-GO` / `L-PUB-K` $\rightarrow$ `404 KHONG_TIM_THAY` (không lộ tiêu đề/nội dung); chủ tự báo cáo $\rightarrow$ `403 KHONG_DU_QUYEN` | `GuiBaoCaoViPhamUnitTest`, `GuiBaoCaoViPhamApiTests#kiemTraTrangThaiTinMucTieu`: khớp 100% mã HTTP & chống lộ dữ liệu | **PASS** |
| **`KV-BC-08`** | **(a) Tin chuyển `cho_kiem_duyet` trước lúc gửi<br>(b) KDV duyệt `V2` rồi gửi lại** | `AC-06.3`, `UC-09` | (a) Chủ sửa tin sang `L-SUA-CHO (V2)` trước lúc `R1` bấm gửi; (b) KDV duyệt `V2` sang `da_duyet`, `R1` gửi lại bằng ý định mới | (a) Chặn `409 TRANG_THAI_KHONG_HOP_LE`, không lộ nội dung `V2`, bộ đếm vẫn = `0`; (b) Nhận `201 Created`, neo đúng `phienBanThamChieuId = V2` | `GuiBaoCaoViPhamApiTests#kiemTraBaoToanKhiSuaTinVaDongBaoCaoKhiXoaTin`: (a) `409`, (b) `201` với `phienBanThamChieuId = V2` | **PASS** |
| **`KV-BC-09`** | **Báo cáo `B1` đã nhận trước khi chủ sửa tin** | `AC-06.4`, `Q37` | `B1` gửi khi tin ở `V1 (da_duyet)`, sau đó chủ tin sửa tin tạo bản `V2 (cho_kiem_duyet)` | `B1` giữ nguyên `trang_thai = cho_xu_ly` và `phien_ban_tham_chieu_id = V1` (không bị đóng hay đổi sang `V2`) | `GuiBaoCaoViPhamApiTests#kiemTraBaoToanKhiSuaTinVaDongBaoCaoKhiXoaTin`, `PostgreSqlGuiBaoCaoTests`: bảo toàn `V1` & `cho_xu_ly` | **PASS** |
| **`KV-BC-10`** | **Biến thể `(a)`, `(b)`, `(c)`, `(d)`, `(e)` & xung đột payload** | `AC-06.4`, `BR-04` | Retry cùng `(R1, I1)` khi: (a) tin công khai, (b) tin chuyển `cho_kiem_duyet`, (c) tin `da_xoa`, (d) `R1` đã đủ 5 báo cáo; (e) `R2` gửi cùng `I1`; `R1` gửi `I1` khác payload | `(a..d)` trả `201 Created` với đúng `baoCaoId` của `B1`, không tạo bản ghi mới; `(e)` `R2` tạo báo cáo riêng, không thấy `B1`; khác payload trả `409 XUNG_DOT_MA_Y_DINH` | `GuiBaoCaoViPhamApiTests#kiemTraReplayBaoCaoDaNhan`, `PostgreSqlGuiBaoCaoTests#cungIdempotencyKeyDongThoiVaReplaySauKhiXoaTin`: PASS đủ 6 nhánh | **PASS** |

### 2.2. Bảng kết quả chi tiết các Ca cạnh tranh / Đồng thời (`KV-CT-01` $\rightarrow$ `KV-CT-05`)

| Mã KV | Truy vết | Kịch bản đồng thời (Barrier `CountDownLatch`) | Kỳ vọng (Oracle) | Lớp kiểm thử thực thi (In-Memory & PostgreSQL 17) | Trạng thái |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`KV-CT-01`** | `AC-06.1`, `BR-04` | Đã có `B(4)` trên `L-PUB`; `R1` bắn **2 yêu cầu đồng thời** với 2 mã ý định mới khác nhau qua `CountDownLatch` | Khóa dòng tuần tự hóa: đúng **1 yêu cầu `201 Created`**, **1 yêu cầu `429 VUOT_HAN_MUC_BAO_CAO`**, tổng báo cáo của `(R1, L-PUB)` = **`5`** | `GuiBaoCaoViPhamApiTests#dua2BaoCaoDongThoiOBien5KhiDaCo4BaoCao` & `PostgreSqlGuiBaoCaoTests#gui2BaoCaoDongThoiOBien5KhiDaCo4BaoCao` | **PASS** |
| **`KV-CT-02`** | `BR-04` | Chưa có báo cáo nào (`B(0)`); `R1` bắn **6 yêu cầu đồng thời** với 6 mã ý định khác nhau qua `CountDownLatch` | Khóa dòng cha trên `tai_khoan` + `tin_bat_dong_san` có hiệu lực cả khi bảng con rỗng: đúng **5 yêu cầu `201`**, **1 yêu cầu `429`**, tổng trong DB = **`5`** | `PostgreSqlGuiBaoCaoTests#gui6BaoCaoDongThoiKhiChuaCoBaoCaoNao` | **PASS** |
| **`KV-CT-03`** | `AC-06.4`, `NFR-04` | `R1` bắn **2 yêu cầu đồng thời cùng một `Idempotency-Key` `I1`** qua `CountDownLatch` | Chỉ tạo đúng **1 bản ghi báo cáo duy nhất**, cả 2 luồng đều nhận cùng `baoCaoId`, ảnh bằng chứng gắn đúng 1 lần (`da_gan`) | `PostgreSqlGuiBaoCaoTests#cungIdempotencyKeyDongThoiVaReplaySauKhiXoaTin` | **PASS** |
| **`KV-CT-04`** | `AC-06.3`, `AC-06.4` | `R1` gửi báo cáo **đồng thời** với `U1` sửa tin (`Lịch A`: sửa trước; `Lịch B`: báo cáo trước) | Không deadlock (nhờ khóa `tai_khoan` theo `ORDER BY id ASC` ở Bậc `[1]`); `Lịch A` chặn `409 TRANG_THAI_KHONG_HOP_LE` (0 báo cáo); `Lịch B` giữ `cho_xu_ly` neo vào `V1` | `PostgreSqlGuiBaoCaoTests#guiBaoCaoDongThoiVoiChuSuaTin` & `GuiBaoCaoViPhamApiTests#kiemTraBaoToanKhiSuaTinVaDongBaoCaoKhiXoaTin` | **PASS** |
| **`KV-CT-05`** | `AC-05.4`, `AC-06.3` | `R1` gửi báo cáo **đồng thời** với `U1` xóa tin (`Lịch A`: xóa trước; `Lịch B`: báo cáo trước rồi xóa) | Không deadlock; `Lịch A` chặn `404 KHONG_TIM_THAY` (0 báo cáo); `Lịch B` báo cáo tự động chuyển sang `da_dong` với `ly_do_dong = 'tin_da_xoa'`, không phát sinh sự kiện vi phạm hay thông báo kết luận | `PostgreSqlGuiBaoCaoTests#guiBaoCaoDongThoiVoiChuXoaTin` & `GuiBaoCaoViPhamApiTests#kiemTraBaoToanKhiSuaTinVaDongBaoCaoKhiXoaTin` | **PASS** |

---

## 3. Lệnh tái lập kiểm thử (Reproducibility Commands)

### 3.1. Chạy toàn bộ bộ kiểm thử Unit & MockMvc API cho `S2-17` và `S2-12` (51/51 tests PASS)
```powershell
cd backend
.\mvnw.cmd test "-Dtest=WalletIntegrationSmokeTest,WalletPackageControllerMockMvcTest,ViDienTuApplicationServiceTest,QuanLyGoiDayTinApplicationServiceTest,GuiBaoCaoViPhamUnitTest,GuiBaoCaoViPhamApiTests,MaTranQuyenSprint2UnitTest,QuyenDocAnhUnitTest"
```

### 3.2. Chạy bộ kiểm thử tích hợp & đồng thời trên PostgreSQL 17 `_test` (Chuỗi migration `V1 -> V3 -> V4`)
```powershell
cd backend
$env:ALLOW_TEST_SCHEMA_RESET = "true"
$env:DB_TEST_URL = "jdbc:postgresql://localhost:5432/se214_test"
$env:DB_TEST_USERNAME = "se214_test"
$env:DB_TEST_PASSWORD = "local-ci-only"
.\mvnw.cmd test "-Dtest=FlywayMigrationTests,PostgresDatabaseIntegrationTest,PostgreSqlGuiBaoCaoTests"
```

### 3.3. Kiểm tra Lint & Build Frontend sau khi đồng bộ đường dẫn Ví (`/vi-tien`, `/quan-ly-tin`)
```powershell
cd frontend
npm run lint
npm run build
```
