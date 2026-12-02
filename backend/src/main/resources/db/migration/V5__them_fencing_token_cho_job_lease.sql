-- Mỗi lần giành lease phát hành một fencing token mới để chặn worker cũ ghi trễ và lưu mốc lỗi dùng chung.
ALTER TABLE se214.job_lease
    ADD COLUMN IF NOT EXISTS lease_token text NOT NULL DEFAULT gen_random_uuid()::text;

ALTER TABLE se214.job_lease
    ADD COLUMN IF NOT EXISTS last_failed_at timestamptz;
