-- Bổ sung ràng buộc CHECK (phien_ban_cong_thuc >= 1) cho bảng diem_goi_y
-- đối với các database nâng cấp từ bản V8 cũ của task 14 (7e4468e).
UPDATE se214.diem_goi_y
SET phien_ban_cong_thuc = 1
WHERE phien_ban_cong_thuc < 1;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = 'se214'
          AND t.relname = 'diem_goi_y'
          AND c.contype = 'c'
          AND pg_get_constraintdef(c.oid) LIKE '%phien_ban_cong_thuc >= 1%'
    ) THEN
        ALTER TABLE se214.diem_goi_y
            ADD CONSTRAINT chk_diem_goi_y_phien_ban_cong_thuc CHECK (phien_ban_cong_thuc >= 1);
    END IF;
END $$;
