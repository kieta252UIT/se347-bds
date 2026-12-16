CREATE TABLE se214.yeu_cau_nap_vi (
    id uuid PRIMARY KEY,
    vi_id uuid NOT NULL REFERENCES se214.vi_dien_tu(id) ON DELETE RESTRICT,
    tai_khoan_id uuid NOT NULL REFERENCES se214.tai_khoan(id) ON DELETE RESTRICT,
    ma_yeu_cau_nap text NOT NULL UNIQUE,
    ma_y_dinh text NOT NULL CHECK (char_length(ma_y_dinh) BETWEEN 8 AND 128),
    du_lieu_bam text NOT NULL,
    url_quay_lai_hien_thi text CHECK (char_length(url_quay_lai_hien_thi) <= 500),
    ma_phien_cong text,
    ma_nha_cung_cap text NOT NULL,
    so_tien_vnd bigint NOT NULL CHECK (so_tien_vnd BETWEEN 10000 AND 10000000 AND so_tien_vnd % 10000 = 0),
    don_vi_tien_te text NOT NULL CHECK (don_vi_tien_te = 'VND'),
    trang_thai text NOT NULL CHECK (trang_thai IN ('cho_thanh_toan', 'thanh_cong', 'that_bai', 'da_huy')),
    url_thanh_toan text,
    ma_thu_tien_cong text UNIQUE,
    tao_luc timestamptz NOT NULL,
    han_thanh_toan timestamptz NOT NULL CHECK (han_thanh_toan = tao_luc + interval '5 minutes'),
    thoi_diem_thanh_toan_tai_cong timestamptz,
    thoi_diem_ghi_nhan timestamptz,
    thanh_toan_qua_han boolean NOT NULL DEFAULT false,
    ly_do_dong_phien text,
    la_mo_phong boolean NOT NULL,
    nhan_hien_thi text NOT NULL,
    lease_id uuid,
    lease_den_luc timestamptz,
    UNIQUE (tai_khoan_id, ma_y_dinh),
    CHECK ((lease_id IS NULL) = (lease_den_luc IS NULL)),
    CHECK ((trang_thai = 'thanh_cong' AND ma_thu_tien_cong IS NOT NULL
            AND thoi_diem_thanh_toan_tai_cong IS NOT NULL AND thoi_diem_ghi_nhan IS NOT NULL
            AND ly_do_dong_phien IS NULL)
        OR (trang_thai <> 'thanh_cong' AND ma_thu_tien_cong IS NULL
            AND thoi_diem_thanh_toan_tai_cong IS NULL AND thoi_diem_ghi_nhan IS NULL
            AND NOT thanh_toan_qua_han)),
    CHECK (NOT la_mo_phong OR position('[MÔ PHỎNG]' IN nhan_hien_thi) > 0)
);

CREATE INDEX ix_yeu_cau_nap_vi_cua_toi
    ON se214.yeu_cau_nap_vi (tai_khoan_id, tao_luc DESC, id DESC);

CREATE INDEX ix_yeu_cau_nap_vi_het_han
    ON se214.yeu_cau_nap_vi (han_thanh_toan, id) WHERE trang_thai = 'cho_thanh_toan';

CREATE TABLE se214.su_kien_thanh_toan (
    id uuid PRIMARY KEY,
    yeu_cau_nap_vi_id uuid NOT NULL REFERENCES se214.yeu_cau_nap_vi(id) ON DELETE RESTRICT,
    ma_nha_cung_cap text NOT NULL,
    ma_su_kien_webhook text,
    ma_thu_tien_cong text,
    trang_thai_tai_cong text NOT NULL,
    hanh_dong text NOT NULL,
    tiep_nhan_luc timestamptz NOT NULL
);

CREATE INDEX ix_su_kien_thanh_toan_webhook
    ON se214.su_kien_thanh_toan (ma_nha_cung_cap, ma_su_kien_webhook) WHERE ma_su_kien_webhook IS NOT NULL;

CREATE INDEX ix_su_kien_thanh_toan_yeu_cau
    ON se214.su_kien_thanh_toan (yeu_cau_nap_vi_id, tiep_nhan_luc);
