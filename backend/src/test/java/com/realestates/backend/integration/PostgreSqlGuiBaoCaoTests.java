package com.realestates.backend.integration;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.realestates.backend.auth.application.AuthBrowserSessionLifecyclePort;
import com.realestates.backend.auth.application.CurrentPermissionAndCsrfService;
import com.realestates.backend.auth.domain.PhienXacThuc;
import com.realestates.backend.auth.domain.PhienXacThucRepository;
import com.realestates.backend.auth.domain.TaiKhoan;
import com.realestates.backend.auth.domain.TaiKhoanRepository;
import com.realestates.backend.auth.domain.TrangThaiTaiKhoan;
import com.realestates.backend.auth.domain.VaiTroTaiKhoan;
import com.realestates.backend.database.TestDatabaseSettings;
import com.realestates.backend.listing.application.BanDoPort;
import com.realestates.backend.listing.application.QuanLyTinService;
import com.realestates.backend.listing.application.TinDangService;
import com.realestates.backend.listing.domain.AnhTinRepository;
import com.realestates.backend.listing.domain.DinhDangAnh;
import com.realestates.backend.listing.domain.TinDangRepository;
import com.realestates.backend.listing.dto.TinGhiKetQua;
import com.realestates.backend.listing.exception.ListingNotFoundException;
import com.realestates.backend.report.application.GuiBaoCaoViPhamService;
import com.realestates.backend.report.domain.BaoCaoViPhamRepository;
import com.realestates.backend.report.dto.BaoCaoGhiKetQua;
import com.realestates.backend.report.exception.ReportConflictException;
import com.realestates.backend.report.exception.ReportRateLimitExceededException;
import com.realestates.backend.report.infrastructure.PostgreSqlBaoCaoViPhamRepository;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

@SpringBootTest(properties = "app.repository.type=postgres")
@ContextConfiguration(initializers = TestDatabaseSettings.SpringInitializer.class)
class PostgreSqlGuiBaoCaoTests {

    private static final Instant T0 = Instant.parse("2026-11-09T03:00:00Z");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TaiKhoanRepository taiKhoanRepository;

    @Autowired
    private PhienXacThucRepository phienXacThucRepository;

    @Autowired
    private AnhTinRepository anhTinRepository;

    @Autowired
    private TinDangRepository tinDangRepository;

    @Autowired
    private TinDangService tinDangService;

    @Autowired
    private CurrentPermissionAndCsrfService permissionAndCsrfService;

    @Autowired
    private AuthBrowserSessionLifecyclePort sessionLifecyclePort;

    @Autowired
    private BanDoPort banDoPort;

    @Autowired
    private BaoCaoViPhamRepository baoCaoViPhamRepository;

    private GuiBaoCaoViPhamService reportService(Instant moc) {
        return new GuiBaoCaoViPhamService(
                permissionAndCsrfService,
                baoCaoViPhamRepository,
                Clock.fixed(moc, ZoneOffset.UTC)
        );
    }

    private QuanLyTinService quanLyTinService(Instant moc) {
        return new QuanLyTinService(
                permissionAndCsrfService,
                tinDangRepository,
                banDoPort,
                Clock.fixed(moc, ZoneOffset.UTC)
        );
    }

    @Test
    @DisplayName("PostgreSQL thật (KV-CT-02): 6 yêu cầu báo cáo đồng thời khi chưa có báo cáo nào -> đúng 5 thành công, 1 bị 429")
    void gui6BaoCaoDongThoiKhiChuaCoBaoCaoNao() throws Exception {
        assertThat(baoCaoViPhamRepository).isInstanceOf(PostgreSqlBaoCaoViPhamRepository.class);
        TaiKhoanSession chu = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TaiKhoanSession kdv = taoTaiKhoanVaPhien(VaiTroTaiKhoan.KIEM_DUYET_VIEN);
        TaiKhoanSession r1 = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TinDaTao tin = taoTinDaDuyet(chu, kdv, "pg-bc-ct02");

        int total = 6;
        ExecutorService pool = Executors.newFixedThreadPool(total);
        CountDownLatch ready = new CountDownLatch(total);
        CountDownLatch start = new CountDownLatch(1);
        List<BaoCaoGhiKetQua> thanhCong = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> loi = Collections.synchronizedList(new ArrayList<>());

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < total; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    try {
                        BaoCaoGhiKetQua kq = reportService(T0).guiBaoCao(
                                r1.rawCookie(),
                                tin.tinId(),
                                "pg-ct02-key-" + idx,
                                Map.of("lyDo", "Báo cáo đồng thời #" + idx)
                        );
                        thanhCong.add(kq);
                    } catch (Throwable ex) {
                        loi.add(ex);
                    }
                    return null;
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> f : futures) {
                f.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(thanhCong).hasSize(5);
        assertThat(loi).hasSize(1);
        assertThat(loi.get(0)).isInstanceOf(ReportRateLimitExceededException.class);
        Integer countDb = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM se214.bao_cao_vi_pham WHERE tin_id = ? AND nguoi_gui_id = ?",
                Integer.class,
                tin.tinId(),
                r1.taiKhoan().getId()
        );
        assertThat(countDb).isEqualTo(5);
    }

    @Test
    void demLaiBien24GioSauKhiChoKhoaTin() throws Exception {
        TaiKhoanSession chu = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TaiKhoanSession kdv = taoTaiKhoanVaPhien(VaiTroTaiKhoan.KIEM_DUYET_VIEN);
        TaiKhoanSession nguoiGui = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TinDaTao tin = taoTinDaDuyet(chu, kdv, "pg-bc-cho-khoa");
        String insert = """
                INSERT INTO se214.bao_cao_vi_pham
                    (id, tin_id, nguoi_gui_id, phien_ban_tham_chieu_id, ly_do, gui_luc)
                VALUES (?, ?, ?, ?, 'Báo cáo đã nhận', ?)
                """;
        for (int i = 0; i < 5; i++) {
            Instant guiLuc = i == 0 ? T0.minus(Duration.ofHours(24)) : T0;
            jdbcTemplate.update(insert, UUID.randomUUID(), tin.tinId(), nguoiGui.taiKhoan().getId(),
                    tin.phienBanId(), Timestamp.from(guiLuc));
        }

        Clock clock = mock(Clock.class);
        AtomicReference<Instant> moc = new AtomicReference<>(T0);
        when(clock.instant()).thenAnswer(invocation -> moc.get());
        GuiBaoCaoViPhamService service = new GuiBaoCaoViPhamService(
                permissionAndCsrfService, baoCaoViPhamRepository, clock);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (var connection = jdbcTemplate.getDataSource().getConnection();
             var lockTin = connection.prepareStatement(
                     "SELECT id FROM se214.tin_bat_dong_san WHERE id = ? FOR UPDATE")) {
            connection.setAutoCommit(false);
            lockTin.setObject(1, tin.tinId());
            try (var row = lockTin.executeQuery()) {
                assertThat(row.next()).isTrue();
            }

            Future<BaoCaoGhiKetQua> request = executor.submit(() -> service.guiBaoCao(
                    nguoiGui.rawCookie(), tin.tinId(), "qua-bien-24h", Map.of("lyDo", "Gửi sau khi nhả khóa")));
            long hanCho = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            Boolean dangChoKhoa;
            do {
                dangChoKhoa = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1 FROM pg_stat_activity
                            WHERE datname = current_database() AND wait_event_type = 'Lock'
                              AND query LIKE '%FROM se214.tin_bat_dong_san%FOR UPDATE%'
                        )
                        """, Boolean.class);
                if (Boolean.TRUE.equals(dangChoKhoa)) {
                    break;
                }
                Thread.sleep(20);
            } while (System.nanoTime() < hanCho);
            assertThat(dangChoKhoa).isTrue();
            verifyNoInteractions(clock);
            Instant sauKhiQuaBien = T0.plusSeconds(1);
            moc.set(sauKhiQuaBien);
            connection.commit();

            BaoCaoGhiKetQua ketQua = request.get(10, TimeUnit.SECONDS);
            assertThat(ketQua.guiLuc()).isEqualTo(sauKhiQuaBien);
            assertThat(jdbcTemplate.queryForObject("SELECT gui_luc FROM se214.bao_cao_vi_pham WHERE id = ?",
                    Timestamp.class, ketQua.baoCaoId()).toInstant()).isEqualTo(sauKhiQuaBien);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("PostgreSQL thật (KV-CT-03 & KV-BC-10): Cùng Idempotency-Key gửi đồng thời chỉ tạo 1 báo cáo và phát lại kể cả sau khi tin xóa")
    void cungIdempotencyKeyDongThoiVaReplaySauKhiXoaTin() throws Exception {
        TaiKhoanSession chu = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TaiKhoanSession kdv = taoTaiKhoanVaPhien(VaiTroTaiKhoan.KIEM_DUYET_VIEN);
        TaiKhoanSession r1 = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TinDaTao tin = taoTinDaDuyet(chu, kdv, "pg-bc-ct03");
        UUID anhTamId = taoAnhBangChungTam(r1.taiKhoan().getId());

        Map<String, Object> body = Map.of(
                "lyDo", "Thông tin sai lệch",
                "moTa", "Ảnh không đúng thực tế",
                "anhIds", List.of(anhTamId.toString())
        );

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<BaoCaoGhiKetQua> results = Collections.synchronizedList(new ArrayList<>());

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    results.add(reportService(T0).guiBaoCao(r1.rawCookie(), tin.tinId(), "pg-same-key", body));
                    return null;
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> f : futures) {
                f.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(results).hasSize(2);
        assertThat(results.get(0).baoCaoId()).isEqualTo(results.get(1).baoCaoId());
        Integer countDb = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM se214.bao_cao_vi_pham WHERE tin_id = ? AND nguoi_gui_id = ?",
                Integer.class,
                tin.tinId(),
                r1.taiKhoan().getId()
        );
        assertThat(countDb).isEqualTo(1);
        String trangThaiAnh = jdbcTemplate.queryForObject(
                "SELECT trang_thai FROM se214.anh_bang_chung WHERE id = ?",
                String.class,
                anhTamId
        );
        assertThat(trangThaiAnh).isEqualTo("da_gan");

        // Chủ xóa tin -> retry cùng Idempotency-Key vẫn trả đúng báo cáo cũ (AC-06.4)
        quanLyTinService(T0.plusSeconds(10)).xoaTin(chu.rawCookie(), tin.tinId(), "xoa-sau-bao-cao", "\"0\"");
        BaoCaoGhiKetQua replayAfterDelete = reportService(T0.plusSeconds(20))
                .guiBaoCao(r1.rawCookie(), tin.tinId(), "pg-same-key", body);
        assertThat(replayAfterDelete.baoCaoId()).isEqualTo(results.get(0).baoCaoId());

        // Ý định mới trên tin đã xóa bị chặn 404 và dọn ảnh tạm
        UUID anhTamBiChan = taoAnhBangChungTam(r1.taiKhoan().getId());
        assertThatThrownBy(() -> reportService(T0.plusSeconds(30)).guiBaoCao(
                r1.rawCookie(),
                tin.tinId(),
                "pg-new-after-delete",
                Map.of("lyDo", "Báo cáo mới", "anhIds", List.of(anhTamBiChan.toString()))
        )).isInstanceOf(ListingNotFoundException.class);
        String trangThaiAnhBiChan = jdbcTemplate.queryForObject(
                "SELECT trang_thai FROM se214.anh_bang_chung WHERE id = ?",
                String.class,
                anhTamBiChan
        );
        assertThat(trangThaiAnhBiChan).isEqualTo("cho_don");
    }

    @Test
    @DisplayName("PostgreSQL thật (KV-CT-04 — Lịch A & Lịch B): Gửi báo cáo đồng thời với chủ sửa tin, kiểm chứng cả 2 thứ tự commit và đọc lại DB sau khi sửa tin")
    void guiBaoCaoDongThoiVoiChuSuaTin() throws Exception {
        // =========================================================================
        // LỊCH A: Chủ sửa tin giữ khóa dòng tin_bat_dong_san và commit trước ->
        //         Luồng gửi báo cáo đang chờ khóa tin trên PostgreSQL sẽ bị chặn 409 TRANG_THAI_KHONG_HOP_LE
        // =========================================================================
        TaiKhoanSession chuA = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TaiKhoanSession kdvA = taoTaiKhoanVaPhien(VaiTroTaiKhoan.KIEM_DUYET_VIEN);
        TaiKhoanSession r1A = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TinDaTao tinA = taoTinDaDuyet(chuA, kdvA, "pg-bc-ct04-lich-a");

        ExecutorService poolA = Executors.newSingleThreadExecutor();
        try (var connection = jdbcTemplate.getDataSource().getConnection();
             var lockTin = connection.prepareStatement(
                     "SELECT id FROM se214.tin_bat_dong_san WHERE id = ? FOR UPDATE")) {
            connection.setAutoCommit(false);
            lockTin.setObject(1, tinA.tinId());
            try (var row = lockTin.executeQuery()) {
                assertThat(row.next()).isTrue();
            }

            // Luồng gửi báo cáo đã khóa tai_khoan và đang chờ khóa dòng tin_bat_dong_san
            Future<Object> baoCaoFutureA = poolA.submit(() -> {
                try {
                    return reportService(T0.plusSeconds(2)).guiBaoCao(
                            r1A.rawCookie(),
                            tinA.tinId(),
                            "pg-bc-ct04-a-key",
                            Map.of("lyDo", "Báo cáo chờ sau sửa tin Lịch A")
                    );
                } catch (Throwable ex) {
                    return ex;
                }
            });
            choLuotChoKhoaTinPostgres();

            // Trong cùng giao dịch đang giữ khóa tin_bat_dong_san, chủ tin cập nhật tin sang cho_kiem_duyet (V2) và commit trước
            UUID phienBanV2Id = UUID.randomUUID();
            try (var insertV2 = connection.prepareStatement("""
                    INSERT INTO se214.phien_ban_tin (
                        id, tin_id, so_phien_ban, tieu_de, mo_ta, loai_giao_dich, loai_bds,
                        gia_goc, don_vi_gia, dien_tich_m2, dia_chi, khu_vuc, vi_do, kinh_do, ket_qua_so_bo
                    ) VALUES (?, ?, 2, 'Tiêu đề sửa mới Lịch A', 'Mô tả sửa mới Lịch A', 'ban', 'can_ho',
                              2600000000, 'vnd_tong', 65, '123 Lê Lợi, Quận 1', 'quan_1', 10.7769, 106.7009, 'dat')
                    """);
                 var updateTin = connection.prepareStatement("""
                    UPDATE se214.tin_bat_dong_san
                    SET trang_thai = 'cho_kiem_duyet',
                        phien_ban_hien_tai_id = ?,
                        phien_ban_cap_nhat = phien_ban_cap_nhat + 1
                    WHERE id = ?
                    """)) {
                insertV2.setObject(1, phienBanV2Id);
                insertV2.setObject(2, tinA.tinId());
                insertV2.executeUpdate();

                updateTin.setObject(1, phienBanV2Id);
                updateTin.setObject(2, tinA.tinId());
                updateTin.executeUpdate();
            }
            connection.commit();

            Object kqBaoCaoA = baoCaoFutureA.get(15, TimeUnit.SECONDS);
            assertThat(kqBaoCaoA).isInstanceOf(ReportConflictException.class);
            assertThat(((ReportConflictException) kqBaoCaoA).getMaLoi())
                    .isEqualTo(ReportConflictException.MA_LOI_TRANG_THAI_KHONG_HOP_LE);
            Integer countDbA = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM se214.bao_cao_vi_pham WHERE tin_id = ? AND nguoi_gui_id = ?",
                    Integer.class,
                    tinA.tinId(),
                    r1A.taiKhoan().getId()
            );
            assertThat(countDbA).isZero();
        } finally {
            poolA.shutdownNow();
        }

        // =========================================================================
        // LỊCH B: Gửi báo cáo giữ khóa dòng tin_bat_dong_san và commit trước ->
        //         Chủ sửa tin chờ khóa rồi commit ngay sau.
        //         Đọc lại DB sau khi sửa tin xác nhận báo cáo vẫn ở cho_xu_ly và tham chiếu V1
        // =========================================================================
        TaiKhoanSession chuB = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TaiKhoanSession kdvB = taoTaiKhoanVaPhien(VaiTroTaiKhoan.KIEM_DUYET_VIEN);
        TaiKhoanSession r1B = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TinDaTao tinB = taoTinDaDuyet(chuB, kdvB, "pg-bc-ct04-lich-b");

        CountDownLatch baoCaoDaGiuKhoaB = new CountDownLatch(1);
        CountDownLatch choPhepBaoCaoCommitB = new CountDownLatch(1);
        Clock clockBaoCaoB = mock(Clock.class);
        when(clockBaoCaoB.instant()).thenAnswer(inv -> {
            baoCaoDaGiuKhoaB.countDown();
            choPhepBaoCaoCommitB.await(5, TimeUnit.SECONDS);
            return T0.plusSeconds(1);
        });
        GuiBaoCaoViPhamService baoCaoServiceB = new GuiBaoCaoViPhamService(
                permissionAndCsrfService,
                baoCaoViPhamRepository,
                clockBaoCaoB
        );

        ExecutorService poolB = Executors.newFixedThreadPool(2);
        try {
            // Tại thời điểm clockBaoCaoB.instant() được gọi, GuiBaoCaoViPhamService đã khóa tai_khoan + tin_bat_dong_san
            Future<BaoCaoGhiKetQua> baoCaoFutureB = poolB.submit(() -> baoCaoServiceB.guiBaoCao(
                    r1B.rawCookie(),
                    tinB.tinId(),
                    "pg-bc-ct04-b-key",
                    Map.of("lyDo", "Báo cáo giữ khóa trước sửa tin Lịch B")
            ));
            assertThat(baoCaoDaGiuKhoaB.await(5, TimeUnit.SECONDS)).isTrue();

            // Chủ tin gọi suaTin đồng thời sẽ chờ khóa tai_khoan(chuB) / tin_bat_dong_san(tinB) trên PostgreSQL
            Future<TinGhiKetQua> suaFutureB = poolB.submit(() -> quanLyTinService(T0.plusSeconds(2)).suaTin(
                    chuB.rawCookie(),
                    tinB.tinId(),
                    "pg-sua-ct04-b",
                    "\"0\"",
                    payloadSua(tinB, "Tiêu đề sửa mới Lịch B")
            ));
            choLuotChoKhoaPostgres();
            choPhepBaoCaoCommitB.countDown();

            BaoCaoGhiKetQua kqBaoCaoB = baoCaoFutureB.get(15, TimeUnit.SECONDS);
            TinGhiKetQua kqSuaB = suaFutureB.get(15, TimeUnit.SECONDS);

            assertThat(kqSuaB.trangThai()).isEqualTo("cho_kiem_duyet");
            assertThat(kqSuaB.phienBanHienTaiId()).isNotEqualTo(tinB.phienBanId());

            // Đọc lại DB sau khi sửa tin đã commit để xác nhận báo cáo B1 vẫn ở cho_xu_ly và tham chiếu đúng V1
            String trangThaiTinDb = jdbcTemplate.queryForObject(
                    "SELECT trang_thai FROM se214.tin_bat_dong_san WHERE id = ?",
                    String.class,
                    tinB.tinId()
            );
            assertThat(trangThaiTinDb).isEqualTo("cho_kiem_duyet");

            Map<String, Object> baoCaoRowB = jdbcTemplate.queryForMap(
                    "SELECT trang_thai, phien_ban_tham_chieu_id, ly_do_dong, dong_luc FROM se214.bao_cao_vi_pham WHERE id = ?",
                    kqBaoCaoB.baoCaoId()
            );
            assertThat(baoCaoRowB.get("trang_thai")).isEqualTo("cho_xu_ly");
            assertThat(baoCaoRowB.get("phien_ban_tham_chieu_id")).isEqualTo(tinB.phienBanId());
            assertThat(baoCaoRowB.get("ly_do_dong")).isNull();
            assertThat(baoCaoRowB.get("dong_luc")).isNull();
        } finally {
            poolB.shutdownNow();
        }
    }

    @Test
    @DisplayName("PostgreSQL thật (KV-CT-01): Đã có 4 báo cáo B(4), 2 yêu cầu gửi đồng thời ở biên 5 -> đúng 1 thành công (201), 1 bị chặn (429), tổng = 5")
    void gui2BaoCaoDongThoiOBien5KhiDaCo4BaoCao() throws Exception {
        assertThat(baoCaoViPhamRepository).isInstanceOf(PostgreSqlBaoCaoViPhamRepository.class);
        TaiKhoanSession chu = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TaiKhoanSession kdv = taoTaiKhoanVaPhien(VaiTroTaiKhoan.KIEM_DUYET_VIEN);
        TaiKhoanSession r1 = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TinDaTao tin = taoTinDaDuyet(chu, kdv, "pg-bc-ct01");

        String insert = """
                INSERT INTO se214.bao_cao_vi_pham
                    (id, tin_id, nguoi_gui_id, phien_ban_tham_chieu_id, ly_do, gui_luc)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        for (int i = 1; i <= 4; i++) {
            jdbcTemplate.update(
                    insert,
                    UUID.randomUUID(),
                    tin.tinId(),
                    r1.taiKhoan().getId(),
                    tin.phienBanId(),
                    "Báo cáo sẵn có #" + i,
                    Timestamp.from(T0.minusSeconds(i * 600L))
            );
        }

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<BaoCaoGhiKetQua> thanhCong = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> loi = Collections.synchronizedList(new ArrayList<>());

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    try {
                        BaoCaoGhiKetQua kq = reportService(T0).guiBaoCao(
                                r1.rawCookie(),
                                tin.tinId(),
                                "pg-ct01-key-" + idx,
                                Map.of("lyDo", "Báo cáo đua biên 5 #" + idx)
                        );
                        thanhCong.add(kq);
                    } catch (Throwable ex) {
                        loi.add(ex);
                    }
                    return null;
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> f : futures) {
                f.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(thanhCong).hasSize(1);
        assertThat(loi).hasSize(1);
        assertThat(loi.get(0)).isInstanceOf(ReportRateLimitExceededException.class);
        Integer countDb = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM se214.bao_cao_vi_pham WHERE tin_id = ? AND nguoi_gui_id = ?",
                Integer.class,
                tin.tinId(),
                r1.taiKhoan().getId()
        );
        assertThat(countDb).isEqualTo(5);
    }

    @Test
    @DisplayName("PostgreSQL thật (KV-CT-05 — Lịch A & Lịch B): Gửi báo cáo đồng thời với chủ xóa tin, kiểm chứng cả 2 thứ tự commit; xóa trước chặn 404, báo cáo trước tự động đóng sang da_dong (tin_da_xoa)")
    void guiBaoCaoDongThoiVoiChuXoaTin() throws Exception {
        // =========================================================================
        // LỊCH A: Chủ xóa tin giữ khóa dòng tin_bat_dong_san và commit trước ->
        //         Luồng gửi báo cáo đang chờ khóa tin trên PostgreSQL sẽ bị chặn 404 KHONG_TIM_THAY
        // =========================================================================
        TaiKhoanSession chuA = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TaiKhoanSession kdvA = taoTaiKhoanVaPhien(VaiTroTaiKhoan.KIEM_DUYET_VIEN);
        TaiKhoanSession r1A = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TinDaTao tinA = taoTinDaDuyet(chuA, kdvA, "pg-bc-ct05-lich-a");

        ExecutorService poolA = Executors.newSingleThreadExecutor();
        try (var connection = jdbcTemplate.getDataSource().getConnection();
             var lockTin = connection.prepareStatement(
                     "SELECT id FROM se214.tin_bat_dong_san WHERE id = ? FOR UPDATE")) {
            connection.setAutoCommit(false);
            lockTin.setObject(1, tinA.tinId());
            try (var row = lockTin.executeQuery()) {
                assertThat(row.next()).isTrue();
            }

            // Luồng gửi báo cáo đã khóa tai_khoan và đang chờ khóa dòng tin_bat_dong_san
            Future<Object> baoCaoFutureA = poolA.submit(() -> {
                try {
                    return reportService(T0.plusSeconds(2)).guiBaoCao(
                            r1A.rawCookie(),
                            tinA.tinId(),
                            "pg-bc-ct05-a-key",
                            Map.of("lyDo", "Báo cáo chờ sau xóa tin Lịch A")
                    );
                } catch (Throwable ex) {
                    return ex;
                }
            });
            choLuotChoKhoaTinPostgres();

            // Trong cùng giao dịch đang giữ khóa tin_bat_dong_san, chủ tin đánh dấu tin da_xoa và commit trước
            try (var updateTin = connection.prepareStatement("""
                    UPDATE se214.tin_bat_dong_san
                    SET trang_thai = 'da_xoa',
                        phien_ban_cap_nhat = phien_ban_cap_nhat + 1
                    WHERE id = ?
                    """)) {
                updateTin.setObject(1, tinA.tinId());
                updateTin.executeUpdate();
            }
            connection.commit();

            Object kqBaoCaoA = baoCaoFutureA.get(15, TimeUnit.SECONDS);
            assertThat(kqBaoCaoA).isInstanceOf(ListingNotFoundException.class);
            Integer countDbA = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM se214.bao_cao_vi_pham WHERE tin_id = ? AND nguoi_gui_id = ?",
                    Integer.class,
                    tinA.tinId(),
                    r1A.taiKhoan().getId()
            );
            assertThat(countDbA).isZero();
        } finally {
            poolA.shutdownNow();
        }

        // =========================================================================
        // LỊCH B: Gửi báo cáo giữ khóa dòng tin_bat_dong_san và commit trước ->
        //         Chủ xóa tin chờ khóa rồi commit ngay sau.
        //         Đọc lại DB sau khi xóa tin xác nhận báo cáo đã chuyển sang da_dong (ly_do_dong = 'tin_da_xoa')
        // =========================================================================
        TaiKhoanSession chuB = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TaiKhoanSession kdvB = taoTaiKhoanVaPhien(VaiTroTaiKhoan.KIEM_DUYET_VIEN);
        TaiKhoanSession r1B = taoTaiKhoanVaPhien(VaiTroTaiKhoan.NGUOI_DUNG);
        TinDaTao tinB = taoTinDaDuyet(chuB, kdvB, "pg-bc-ct05-lich-b");

        CountDownLatch baoCaoDaGiuKhoaB = new CountDownLatch(1);
        CountDownLatch choPhepBaoCaoCommitB = new CountDownLatch(1);
        Clock clockBaoCaoB = mock(Clock.class);
        when(clockBaoCaoB.instant()).thenAnswer(inv -> {
            baoCaoDaGiuKhoaB.countDown();
            choPhepBaoCaoCommitB.await(5, TimeUnit.SECONDS);
            return T0.plusSeconds(1);
        });
        GuiBaoCaoViPhamService baoCaoServiceB = new GuiBaoCaoViPhamService(
                permissionAndCsrfService,
                baoCaoViPhamRepository,
                clockBaoCaoB
        );

        ExecutorService poolB = Executors.newFixedThreadPool(2);
        try {
            Future<BaoCaoGhiKetQua> baoCaoFutureB = poolB.submit(() -> baoCaoServiceB.guiBaoCao(
                    r1B.rawCookie(),
                    tinB.tinId(),
                    "pg-bc-ct05-b-key",
                    Map.of("lyDo", "Báo cáo giữ khóa trước xóa tin Lịch B")
            ));
            assertThat(baoCaoDaGiuKhoaB.await(5, TimeUnit.SECONDS)).isTrue();

            Future<TinGhiKetQua> xoaFutureB = poolB.submit(() -> quanLyTinService(T0.plusSeconds(2)).xoaTin(
                    chuB.rawCookie(),
                    tinB.tinId(),
                    "pg-xoa-ct05-b",
                    "\"0\""
            ));
            choLuotChoKhoaPostgres();
            choPhepBaoCaoCommitB.countDown();

            BaoCaoGhiKetQua kqBaoCaoB = baoCaoFutureB.get(15, TimeUnit.SECONDS);
            TinGhiKetQua kqXoaB = xoaFutureB.get(15, TimeUnit.SECONDS);

            assertThat(kqXoaB.trangThai()).isEqualTo("da_xoa");

            // Đọc lại DB sau khi xóa tin đã commit: tin da_xoa, báo cáo B1 tự động chuyển sang da_dong (tin_da_xoa), 0 thông báo
            String trangThaiTinDb = jdbcTemplate.queryForObject(
                    "SELECT trang_thai FROM se214.tin_bat_dong_san WHERE id = ?",
                    String.class,
                    tinB.tinId()
            );
            assertThat(trangThaiTinDb).isEqualTo("da_xoa");

            Map<String, Object> row = jdbcTemplate.queryForMap(
                    "SELECT trang_thai, ly_do_dong, dong_luc FROM se214.bao_cao_vi_pham WHERE id = ?",
                    kqBaoCaoB.baoCaoId()
            );
            assertThat(row.get("trang_thai")).isEqualTo("da_dong");
            assertThat(row.get("ly_do_dong")).isEqualTo("tin_da_xoa");
            assertThat(row.get("dong_luc")).isNotNull();

            Integer countThongBao = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM se214.thong_bao WHERE bao_cao_id = ?",
                    Integer.class,
                    kqBaoCaoB.baoCaoId()
            );
            assertThat(countThongBao).isZero();
        } finally {
            poolB.shutdownNow();
        }
    }

    private void choLuotChoKhoaTinPostgres() throws InterruptedException {
        long hanCho = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < hanCho) {
            Boolean dangChoKhoa = jdbcTemplate.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM pg_stat_activity
                        WHERE datname = current_database()
                          AND wait_event_type = 'Lock'
                          AND query LIKE '%FROM se214.tin_bat_dong_san%FOR UPDATE%'
                    )
                    """, Boolean.class);
            if (Boolean.TRUE.equals(dangChoKhoa)) {
                return;
            }
            Thread.sleep(20);
        }
    }

    private void choLuotChoKhoaPostgres() throws InterruptedException {
        long hanCho = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < hanCho) {
            Boolean dangChoKhoa = jdbcTemplate.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM pg_stat_activity
                        WHERE datname = current_database()
                          AND wait_event_type = 'Lock'
                    )
                    """, Boolean.class);
            if (Boolean.TRUE.equals(dangChoKhoa)) {
                return;
            }
            Thread.sleep(20);
        }
    }

    private UUID taoAnhBangChungTam(UUID nguoiTaiId) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO se214.anh_bang_chung (id, nguoi_tai_id, khoa_tep_goc, mime_type, kich_thuoc_byte, trang_thai, tao_luc) "
                        + "VALUES (?, ?, ?, 'image/jpeg', 2048, 'tam', ?)",
                id,
                nguoiTaiId,
                "ev-" + id + ".jpg",
                Timestamp.from(T0)
        );
        return id;
    }

    private TaiKhoanSession taoTaiKhoanVaPhien(VaiTroTaiKhoan vaiTro) {
        UUID taiKhoanId = UUID.randomUUID();
        TaiKhoan tk = taiKhoanRepository.save(TaiKhoan.khoiPhucTuLuuTru(
                taiKhoanId,
                UUID.randomUUID(),
                "pg-bc-" + taiKhoanId + "@example.test",
                "Người thử PG",
                "0901234567",
                vaiTro,
                TrangThaiTaiKhoan.HOAT_DONG,
                true,
                0L,
                "san_sang",
                null,
                T0,
                T0,
                T0
        ));
        String rawCookie = "pg-sess-" + UUID.randomUUID();
        String hash = sessionLifecyclePort.hashSessionCookie(rawCookie);
        Instant phienTaoLuc = Instant.now();
        phienXacThucRepository.save(new PhienXacThuc(
                UUID.randomUUID(),
                taiKhoanId,
                hash,
                0L,
                phienTaoLuc,
                null,
                null,
                UUID.randomUUID(),
                "access".getBytes(StandardCharsets.UTF_8),
                "refresh".getBytes(StandardCharsets.UTF_8),
                phienTaoLuc.plusSeconds(3600),
                "v1",
                0L,
                null,
                null,
                false
        ));
        return new TaiKhoanSession(tk, rawCookie);
    }

    private TinDaTao taoTinDaDuyet(TaiKhoanSession chu, TaiKhoanSession kdv, String idempotencyKey) {
        UUID anhId = UUID.randomUUID();
        anhTinRepository.luuAnhTam(anhId, chu.taiKhoan().getId(), anhId + ".jpg", anhId + "-d.jpg", DinhDangAnh.JPEG, 1024);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tieuDe", "Tin công khai PG " + idempotencyKey);
        payload.put("moTa", "Mô tả chi tiết căn hộ trung tâm quận 1");
        payload.put("loaiGiaoDich", "ban");
        payload.put("loaiBds", "can_ho");
        payload.put("giaGoc", "2500000000");
        payload.put("donViGia", "vnd_tong");
        payload.put("dienTichM2", "65");
        payload.put("diaChi", "123 Lê Lợi, Quận 1");
        payload.put("khuVuc", "quan_1");
        payload.put("viDo", "10.7769");
        payload.put("kinhDo", "106.7009");
        payload.put("anhIds", List.of(anhId.toString()));
        TinGhiKetQua kq = tinDangService.dangTin(chu.rawCookie(), idempotencyKey, payload);
        jdbcTemplate.update(
                "UPDATE se214.phien_ban_tin SET ket_qua_kiem_duyet = 'da_duyet', nguoi_duyet_id = ?, thoi_diem_quyet_dinh = ? WHERE id = ?",
                kdv.taiKhoan().getId(),
                Timestamp.from(T0),
                kq.phienBanHienTaiId()
        );
        jdbcTemplate.update(
                "UPDATE se214.tin_bat_dong_san SET trang_thai = 'da_duyet', phien_ban_da_duyet_id = ? WHERE id = ?",
                kq.phienBanHienTaiId(),
                kq.tinId()
        );
        return new TinDaTao(kq.tinId(), kq.phienBanHienTaiId(), anhId);
    }

    private static Map<String, Object> payloadSua(TinDaTao tin, String tieuDeMoi) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("phienBanDaXemId", tin.phienBanId().toString());
        payload.put("tieuDe", tieuDeMoi);
        payload.put("moTa", "Mô tả cập nhật mới của căn hộ quận 1");
        payload.put("loaiGiaoDich", "ban");
        payload.put("loaiBds", "can_ho");
        payload.put("giaGoc", "2600000000");
        payload.put("donViGia", "vnd_tong");
        payload.put("dienTichM2", "65");
        payload.put("diaChi", "123 Lê Lợi, Quận 1");
        payload.put("khuVuc", "quan_1");
        payload.put("viDo", "10.7769");
        payload.put("kinhDo", "106.7009");
        payload.put("anhIds", List.of(tin.anhId().toString()));
        return payload;
    }

    private record TaiKhoanSession(TaiKhoan taiKhoan, String rawCookie) {
    }

    private record TinDaTao(UUID tinId, UUID phienBanId, UUID anhId) {
    }
}
