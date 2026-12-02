-- Đánh dấu phiên bản công thức cho điểm gợi ý nền (1 = công thức cũ gắn sẵn khoảng cách TP.HCM, 2 = điểm nền độc lập GPS).
-- Khi nâng cấp, các tài khoản đang có điểm công thức cũ được đưa vào hàng đợi tính lại.
ALTER TABLE se214.diem_goi_y
    ADD COLUMN IF NOT EXISTS phien_ban_cong_thuc integer NOT NULL DEFAULT 1;

INSERT INTO se214.goi_y_tai_khoan_can_tinh (tai_khoan_id, phien_ban, cap_nhat_luc)
SELECT DISTINCT tai_khoan_id, 1, CURRENT_TIMESTAMP
FROM se214.diem_goi_y
WHERE phien_ban_cong_thuc < 2
ON CONFLICT (tai_khoan_id) DO UPDATE
    SET phien_ban = se214.goi_y_tai_khoan_can_tinh.phien_ban + 1,
        cap_nhat_luc = EXCLUDED.cap_nhat_luc;
