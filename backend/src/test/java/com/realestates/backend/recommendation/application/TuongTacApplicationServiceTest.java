package com.realestates.backend.recommendation.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.realestates.backend.auth.application.CurrentPermissionAndCsrfService;
import com.realestates.backend.auth.domain.PrincipalPhienHienTai;
import com.realestates.backend.auth.domain.TaiKhoan;
import com.realestates.backend.auth.domain.TrangThaiTaiKhoan;
import com.realestates.backend.auth.domain.VaiTroTaiKhoan;
import com.realestates.backend.auth.exception.UnauthenticatedSessionException;
import com.realestates.backend.listing.exception.ListingNotFoundException;
import com.realestates.backend.recommendation.domain.LichSuXem;
import com.realestates.backend.recommendation.domain.LichSuXemRepository;
import com.realestates.backend.recommendation.dto.GhiNhanTuongTacRequest;
import com.realestates.backend.recommendation.infrastructure.InMemoryLichSuXemRepository;
import com.realestates.backend.recommendation.infrastructure.KiemTraTinChoGoiYPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TuongTacApplicationServiceTest {

    private CurrentPermissionAndCsrfService permissionService;
    private LichSuXemRepository lichSuXemRepository;
    private KiemTraTinChoGoiYPort kiemTraTinPort;
    private Clock fixedClock;

    private TuongTacApplicationService tuongTacService;

    private final Instant now = Instant.parse("2026-11-24T10:00:00Z");
    private UUID userId;
    private PrincipalPhienHienTai principal;

    @BeforeEach
    void setUp() {
        permissionService = mock(CurrentPermissionAndCsrfService.class);
        kiemTraTinPort = mock(KiemTraTinChoGoiYPort.class);
        lichSuXemRepository = spy(new InMemoryLichSuXemRepository(kiemTraTinPort));
        fixedClock = Clock.fixed(now, ZoneOffset.UTC);

        tuongTacService = new TuongTacApplicationService(
                permissionService,
                lichSuXemRepository,
                kiemTraTinPort,
                fixedClock
        );

        userId = UUID.randomUUID();
        principal = new PrincipalPhienHienTai(
                UUID.randomUUID(),
                userId,
                "cookie_hash",
                "user@example.com",
                "Nguyen Van A",
                "0901234567",
                VaiTroTaiKhoan.NGUOI_DUNG,
                TrangThaiTaiKhoan.HOAT_DONG,
                true,
                0L
        );
    }

    @Test
    @DisplayName("Quyền Khách: Xem tin công khai không có phiên hợp lệ -> ném UnauthenticatedSessionException, không ghi DB")
    void testTuongTac_KhachVangLai_TinCongKhai_KhongGhiDB() {
        UUID tinId = UUID.randomUUID();
        when(permissionService.thucThiGhiNhieuTaiKhoanCoKiemLaiQuyenTrongTransaction(
                isNull(), any(), anyCollection(), any(), any(), any(), anyMap(), any()))
                .thenThrow(new UnauthenticatedSessionException("Chưa đăng nhập"));

        GhiNhanTuongTacRequest request = new GhiNhanTuongTacRequest(tinId, "xem");
        assertThrows(UnauthenticatedSessionException.class, () -> tuongTacService.ghiNhanTuongTac(null, request));
        verify(lichSuXemRepository, never()).save(any(LichSuXem.class));
    }

    @Test
    @DisplayName("Quyền Người dùng: Xem tin công khai hợp lệ -> lưu lịch sử tương tác vào CSDL")
    void testTuongTac_NguoiDungDangNhap_TinCongKhai_GhiNhanVaoDB() {
        UUID tinId = UUID.randomUUID();
        when(kiemTraTinPort.kiemTraTinHopLeCongKhai(tinId, now)).thenReturn(true);
        when(permissionService.thucThiGhiNhieuTaiKhoanCoKiemLaiQuyenTrongTransaction(
                eq("valid-cookie"), any(), anyCollection(), any(), any(), any(), anyMap(), any()))
                .thenAnswer(inv -> {
                    @SuppressWarnings("unchecked")
                    BiFunction<PrincipalPhienHienTai, Map<UUID, TaiKhoan>, Boolean> fn = inv.getArgument(7);
                    return fn.apply(principal, Map.of());
                });

        GhiNhanTuongTacRequest request = new GhiNhanTuongTacRequest(tinId, "xem");
        boolean ketQua = tuongTacService.ghiNhanTuongTac("valid-cookie", request);

        assertTrue(ketQua, "Người dùng đăng nhập phải trả về true");
        verify(lichSuXemRepository, times(1)).save(any(LichSuXem.class));

        var lichSu = lichSuXemRepository.findByTaiKhoanId(userId);
        assertEquals(1, lichSu.size());
        assertEquals(tinId, lichSu.getFirst().tinId());
        assertEquals(userId, lichSu.getFirst().taiKhoanId());
        assertEquals(now, lichSu.getFirst().thoiDiemXem());
    }

    @Test
    @DisplayName("BR-01: Tin không công khai hợp lệ (bị gỡ hoặc chủ bị khóa) -> ném ListingNotFoundException")
    void testTuongTac_TinKhongCongKhaiHoacKhongTonTai_NemListingNotFoundException() {
        UUID tinBiGoId = UUID.randomUUID();
        when(kiemTraTinPort.kiemTraTinHopLeCongKhai(tinBiGoId, now)).thenReturn(false);
        when(permissionService.thucThiGhiNhieuTaiKhoanCoKiemLaiQuyenTrongTransaction(
                eq("valid-cookie"), any(), anyCollection(), any(), any(), any(), anyMap(), any()))
                .thenAnswer(inv -> {
                    @SuppressWarnings("unchecked")
                    BiFunction<PrincipalPhienHienTai, Map<UUID, TaiKhoan>, Boolean> fn = inv.getArgument(7);
                    return fn.apply(principal, Map.of());
                });

        GhiNhanTuongTacRequest request = new GhiNhanTuongTacRequest(tinBiGoId, "xem");

        assertThrows(ListingNotFoundException.class, () ->
                tuongTacService.ghiNhanTuongTac("valid-cookie", request)
        );

        verify(lichSuXemRepository, never()).save(any(LichSuXem.class));
    }

    @Test
    @DisplayName("Xử lý lỗi: Request null ném NullPointerException")
    void testTuongTac_RequestNull_NemNullPointerException() {
        assertThrows(NullPointerException.class, () ->
                tuongTacService.ghiNhanTuongTac("valid-cookie", null)
        );
    }

    @Test
    @DisplayName("Review 5: Ghi lượt xem giữ khóa chủ tin qua kiểm tra BR-01 cho tới sau save(), chặn thao tác khóa chủ đồng thời")
    void testGhiNhanLuotXem_KhoaChuTinQuaBR01VaSave_ChanKhoaChuDongThoi() throws Exception {
        var taiKhoanRepo = new com.realestates.backend.auth.infrastructure.InMemoryTaiKhoanRepository();
        var phienRepo = new com.realestates.backend.auth.infrastructure.InMemoryPhienXacThucRepository();
        var sessionLifecycle = new com.realestates.backend.auth.infrastructure.DefaultAuthBrowserSessionLifecycleAdapter(
                "TEST_CSRF_HMAC_SECRET_KEY_32_BYTES_MINIMUM", phienRepo);
        var realPermissionService = new CurrentPermissionAndCsrfService(
                taiKhoanRepo, phienRepo, sessionLifecycle, List.of("https://localhost"));
        var anhRepo = new com.realestates.backend.listing.infrastructure.InMemoryAnhTinRepository();
        var tinDangRepo = new com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository(anhRepo);
        var goiRepo = new com.realestates.backend.wallet.infrastructure.InMemoryGoiDayTinRepository();
        var realAdapter = new com.realestates.backend.recommendation.infrastructure.InMemoryKiemTraTinChoGoiYAdapter(
                tinDangRepo, taiKhoanRepo, goiRepo);

        UUID ownerId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();
        taiKhoanRepo.save(TaiKhoan.taoNguoiDungDaXacMinh(
                ownerId, UUID.randomUUID(), "owner-lock@example.test", "Chủ tin", "0901234567", now));
        taiKhoanRepo.save(TaiKhoan.taoNguoiDungDaXacMinh(
                viewerId, UUID.randomUUID(), "viewer-lock@example.test", "Người xem", "0901234568", now));

        String viewerCookie = sessionLifecycle.generateRawSessionCookie();
        phienRepo.save(com.realestates.backend.auth.domain.PhienXacThuc.taoPhienMoi(
                UUID.randomUUID(), viewerId, sessionLifecycle.hashSessionCookie(viewerCookie),
                0L, now, UUID.randomUUID(),
                "a".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "r".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                now.plusSeconds(3600), "v1"));

        UUID anhId = UUID.randomUUID();
        anhRepo.luuAnhTam(anhId, ownerId, "tmp/a.jpg", "pub/a.jpg",
                com.realestates.backend.listing.domain.DinhDangAnh.JPEG, 1024L);
        var noiDung = new com.realestates.backend.listing.domain.NoiDungTinDauVao(
                "Tin thật", "Mô tả tin thật",
                com.realestates.backend.listing.domain.LoaiGiaoDich.BAN,
                com.realestates.backend.listing.domain.LoaiBds.CAN_HO,
                new java.math.BigDecimal("2000000000"),
                com.realestates.backend.listing.domain.DonViGiaTin.VND_TONG,
                new java.math.BigDecimal("50"), "123 Lê Lợi", "quan_1", "10.77", "106.70");
        var taoTin = tinDangRepo.taoTinMoiTrongTransaction(
                new com.realestates.backend.listing.domain.TinDangRepository.DuLieuTaoTin(
                        ownerId, noiDung, List.of(anhId), "dat",
                        java.time.LocalDate.of(2026, 11, 24), now, "INTENT_VIEW_LOCK", "hash", "{}"));
        tinDangRepo.datTrangThaiTinChoTest(taoTin.tinId(), "da_duyet", taoTin.phienBanHienTaiId());

        CountDownLatch enteredBeforeSave = new CountDownLatch(1);
        CountDownLatch releaseBeforeSave = new CountDownLatch(1);
        var pauseFirst = new java.util.concurrent.atomic.AtomicBoolean(true);
        InMemoryLichSuXemRepository pausedRepo = new InMemoryLichSuXemRepository(realAdapter) {
            @Override
            public void save(LichSuXem lichSu) {
                if (pauseFirst.compareAndSet(true, false)) {
                    enteredBeforeSave.countDown();
                    try {
                        assertTrue(releaseBeforeSave.await(5, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }
                super.save(lichSu);
            }
        };

        TuongTacApplicationService realService = new TuongTacApplicationService(
                realPermissionService, pausedRepo, realAdapter, Clock.fixed(now, ZoneOffset.UTC));
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Thread lockThread = null;
        try {
            var viewFuture = executor.submit(() -> realService.ghiNhanLuotXem(viewerCookie, taoTin.tinId()));
            assertTrue(enteredBeforeSave.await(5, TimeUnit.SECONDS));

            CountDownLatch lockStarted = new CountDownLatch(1);
            CountDownLatch lockCompleted = new CountDownLatch(1);
            lockThread = new Thread(() -> {
                lockStarted.countDown();
                realPermissionService.khoaTaiKhoanNguyenTu(ownerId, now.plusSeconds(1));
                lockCompleted.countDown();
            }, "lock-owner-thread");
            lockThread.start();
            assertTrue(lockStarted.await(5, TimeUnit.SECONDS));

            long deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadlineNs) {
                Thread.State state = lockThread.getState();
                if (state == Thread.State.WAITING || state == Thread.State.TIMED_WAITING || state == Thread.State.BLOCKED) {
                    break;
                }
                Thread.yield();
            }
            Thread.State state = lockThread.getState();
            assertTrue(state == Thread.State.WAITING || state == Thread.State.TIMED_WAITING || state == Thread.State.BLOCKED,
                    "Luồng khóa chủ tin phải đang chờ khóa từ luồng ghi lượt xem");
            assertEquals(1L, lockCompleted.getCount());

            releaseBeforeSave.countDown();
            assertTrue(viewFuture.get(5, TimeUnit.SECONDS));
            assertTrue(lockCompleted.await(5, TimeUnit.SECONDS));
            assertThrows(ListingNotFoundException.class,
                    () -> realService.ghiNhanLuotXem(viewerCookie, taoTin.tinId()));
        } finally {
            releaseBeforeSave.countDown();
            executor.shutdownNow();
            if (lockThread != null) {
                lockThread.join(5000);
            }
        }
    }
}
