# N03 — Phản hồi HTTP từ MockMvc

P5-20261215-SE347-R2 · 170 phản hồi trên 17 cặp phương thức và đường dẫn, gồm cả replay. Chỉ tính request có gắn bộ ghi ở nhóm báo cáo, kiểm duyệt, xác thực và gợi ý. Chưa bao phủ toàn bộ API S1/S2. UUID được thay bằng {id}. Dấu gạch ngang biểu thị không đọc được mã lỗi hoặc không có mã lỗi.

| Phương thức và đường dẫn | HTTP | Mã lỗi | Lần gọi |
|---|---:|---|---:|
| `GET /api/me/listings` | 200 | `-` | 2 |
| `GET /api/me/listings/{id}` | 200 | `-` | 2 |
| `GET /api/me/listings/{id}` | 401 | `CHUA_DANG_NHAP` | 1 |
| `GET /api/me/listings/{id}` | 403 | `KHONG_DU_QUYEN` | 1 |
| `GET /api/me/listings/{id}` | 404 | `KHONG_TIM_THAY` | 2 |
| `GET /api/me/notifications` | 200 | `-` | 4 |
| `GET /api/me/notifications` | 400 | `DU_LIEU_KHONG_HOP_LE` | 1 |
| `GET /api/me/notifications` | 401 | `CHUA_DANG_NHAP` | 1 |
| `GET /api/me/notifications` | 403 | `EMAIL_CHUA_XAC_MINH` | 1 |
| `GET /api/me/notifications` | 403 | `KHONG_DU_QUYEN` | 2 |
| `GET /api/me/notifications` | 403 | `TAI_KHOAN_BI_KHOA` | 1 |
| `GET /api/moderation/reports` | 200 | `-` | 4 |
| `GET /api/moderation/reports` | 400 | `DU_LIEU_KHONG_HOP_LE` | 1 |
| `GET /api/moderation/reports` | 401 | `CHUA_DANG_NHAP` | 1 |
| `GET /api/moderation/reports` | 403 | `KHONG_DU_QUYEN` | 1 |
| `GET /api/moderation/reports/sai-uuid/images/{id}/content` | 404 | `KHONG_TIM_THAY` | 1 |
| `GET /api/moderation/reports/{id}` | 200 | `-` | 11 |
| `GET /api/moderation/reports/{id}` | 401 | `CHUA_DANG_NHAP` | 1 |
| `GET /api/moderation/reports/{id}` | 403 | `KHONG_DU_QUYEN` | 1 |
| `GET /api/moderation/reports/{id}` | 404 | `KHONG_TIM_THAY` | 1 |
| `GET /api/moderation/reports/{id}/images/1-2-3-4-5/content` | 404 | `KHONG_TIM_THAY` | 1 |
| `GET /api/moderation/reports/{id}/images/{id}/content` | 200 | `-` | 2 |
| `GET /api/moderation/reports/{id}/images/{id}/content` | 404 | `KHONG_TIM_THAY` | 7 |
| `GET /api/moderation/reports/{id}/images/{id}/content` | 503 | `TAM_GIAN_DOAN` | 1 |
| `GET /api/recommendations` | 200 | `-` | 2 |
| `GET /api/report-images/{id}/content` | 200 | `-` | 3 |
| `GET /api/report-images/{id}/content` | 404 | `KHONG_TIM_THAY` | 9 |
| `POST /api/auth/email/verification-requests` | 202 | `-` | 1 |
| `POST /api/auth/password/reset` | 200 | `-` | 1 |
| `POST /api/auth/password/reset` | 400 | `LIEN_KET_KHONG_HOP_LE` | 2 |
| `POST /api/auth/password/reset-requests` | 202 | `-` | 1 |
| `POST /api/auth/password/reset-requests` | 429 | `QUA_NHIEU_YEU_CAU` | 1 |
| `POST /api/auth/password/reset-requests` | 503 | `TAM_GIAN_DOAN` | 1 |
| `POST /api/auth/register` | 409 | `EMAIL_DA_TON_TAI` | 1 |
| `POST /api/auth/register` | 503 | `TAM_GIAN_DOAN` | 1 |
| `POST /api/listings/{id}/reports` | 201 | `-` | 24 |
| `POST /api/listings/{id}/reports` | 400 | `DU_LIEU_KHONG_HOP_LE` | 5 |
| `POST /api/listings/{id}/reports` | 401 | `CHUA_DANG_NHAP` | 3 |
| `POST /api/listings/{id}/reports` | 403 | `EMAIL_CHUA_XAC_MINH` | 1 |
| `POST /api/listings/{id}/reports` | 403 | `KHONG_DU_QUYEN` | 5 |
| `POST /api/listings/{id}/reports` | 403 | `TAI_KHOAN_BI_KHOA` | 1 |
| `POST /api/listings/{id}/reports` | 404 | `KHONG_TIM_THAY` | 6 |
| `POST /api/listings/{id}/reports` | 409 | `TRANG_THAI_KHONG_HOP_LE` | 2 |
| `POST /api/listings/{id}/reports` | 409 | `XUNG_DOT_MA_Y_DINH` | 1 |
| `POST /api/listings/{id}/reports` | 429 | `VUOT_HAN_MUC_BAO_CAO` | 1 |
| `POST /api/moderation/reports/{id}/decision` | 200 | `-` | 19 |
| `POST /api/moderation/reports/{id}/decision` | 400 | `DU_LIEU_KHONG_HOP_LE` | 1 |
| `POST /api/moderation/reports/{id}/decision` | 401 | `CHUA_DANG_NHAP` | 1 |
| `POST /api/moderation/reports/{id}/decision` | 403 | `KHONG_DU_QUYEN` | 1 |
| `POST /api/moderation/reports/{id}/decision` | 404 | `KHONG_TIM_THAY` | 1 |
| `POST /api/moderation/reports/{id}/decision` | 409 | `BAO_CAO_DA_XU_LY` | 1 |
| `POST /api/moderation/reports/{id}/decision` | 409 | `XUNG_DOT_MA_Y_DINH` | 3 |
| `POST /api/moderation/reports/{id}/decision` | 412 | `PHIEN_BAN_CU` | 4 |
| `POST /api/moderation/reports/{id}/decision` | 428 | `THIEU_IF_MATCH` | 1 |
| `POST /api/report-images` | 201 | `-` | 4 |
| `POST /api/report-images` | 400 | `DU_LIEU_KHONG_HOP_LE` | 5 |
| `POST /api/report-images` | 401 | `CHUA_DANG_NHAP` | 1 |
| `POST /api/report-images` | 403 | `CSRF_KHONG_HOP_LE` | 1 |
| `POST /api/report-images` | 403 | `EMAIL_CHUA_XAC_MINH` | 1 |
| `POST /api/report-images` | 403 | `KHONG_DU_QUYEN` | 2 |
| `POST /api/report-images` | 403 | `TAI_KHOAN_BI_KHOA` | 1 |
