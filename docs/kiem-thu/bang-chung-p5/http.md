# N03 — Phản hồi HTTP từ MockMvc

P5-20261215-SE347 · 132 phản hồi trên 10 cặp phương thức và đường dẫn, gồm cả replay. Dấu gạch ngang biểu thị không ghi nhận mã lỗi. Mỗi UUID được thay bằng {id}. Chưa có OpenAPI Sprint 1/2 để xác nhận từng schema.

| Phương thức và đường dẫn | HTTP | Mã lỗi | Lần gọi |
|---|---:|---|---:|
| `GET /api/me/notifications` | 200 | `-` | 4 |
| `GET /api/me/notifications` | 400 | `DU_LIEU_KHONG_HOP_LE` | 1 |
| `GET /api/me/notifications` | 401 | `CHUA_DANG_NHAP` | 1 |
| `GET /api/me/notifications` | 403 | `EMAIL_CHUA_XAC_MINH` | 1 |
| `GET /api/me/notifications` | 403 | `KHONG_DU_QUYEN` | 2 |
| `GET /api/me/notifications` | 403 | `TAI_KHOAN_BI_KHOA` | 1 |
| `GET /api/moderation/reports` | 401 | `CHUA_DANG_NHAP` | 1 |
| `GET /api/moderation/reports/sai-uuid/images/{id}/content` | 404 | `KHONG_TIM_THAY` | 1 |
| `GET /api/moderation/reports/{id}` | 200 | `-` | 4 |
| `GET /api/moderation/reports/{id}/images/1-2-3-4-5/content` | 404 | `KHONG_TIM_THAY` | 1 |
| `GET /api/moderation/reports/{id}/images/{id}/content` | 200 | `-` | 2 |
| `GET /api/moderation/reports/{id}/images/{id}/content` | 404 | `KHONG_TIM_THAY` | 6 |
| `GET /api/moderation/reports/{id}/images/{id}/content` | 503 | `TAM_GIAN_DOAN` | 1 |
| `GET /api/report-images/{id}/content` | 200 | `-` | 3 |
| `GET /api/report-images/{id}/content` | 404 | `KHONG_TIM_THAY` | 9 |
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
