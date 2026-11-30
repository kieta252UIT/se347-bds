package com.realestates.backend.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.realestates.backend.auth.application.CurrentPermissionAndCsrfService;
import com.realestates.backend.auth.domain.PrincipalPhienHienTai;
import com.realestates.backend.auth.domain.ThaoTacNghiepVu;
import com.realestates.backend.auth.domain.TrangThaiTaiKhoan;
import com.realestates.backend.auth.domain.VaiTroTaiKhoan;
import com.realestates.backend.auth.exception.AuthExceptionHandler;
import com.realestates.backend.auth.exception.InsufficientPermissionException;
import com.realestates.backend.auth.exception.UnauthenticatedSessionException;
import com.realestates.backend.config.AuthSessionCookieConfig;
import com.realestates.backend.listing.exception.ListingExceptionHandler;
import com.realestates.backend.recommendation.application.GoiYApplicationService;
import com.realestates.backend.recommendation.application.ThuatToanTinhDiemGoiY;
import com.realestates.backend.recommendation.application.TuongTacApplicationService;
import com.realestates.backend.recommendation.controller.GoiYController;
import com.realestates.backend.recommendation.controller.LuotXemTinController;
import com.realestates.backend.recommendation.domain.DiemGoiY;
import com.realestates.backend.recommendation.domain.ViTriToaDo;
import com.realestates.backend.recommendation.infrastructure.InMemoryDiemGoiYRepository;
import com.realestates.backend.recommendation.infrastructure.InMemoryKiemTraTinChoGoiYAdapter;
import com.realestates.backend.recommendation.infrastructure.InMemoryLichSuXemRepository;
import com.realestates.backend.recommendation.infrastructure.KiemTraTinChoGoiYPort.ThongTinTinGoiY;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class GoiYApiTests {

    private MockMvc mockMvc;
    private CurrentPermissionAndCsrfService permissionService;
    private InMemoryKiemTraTinChoGoiYAdapter kiemTraTinAdapter;
    private InMemoryDiemGoiYRepository diemGoiYRepository;
    private InMemoryLichSuXemRepository lichSuXemRepository;

    private final Instant now = Instant.parse("2026-11-24T10:00:00Z");
    private final UUID userId = UUID.randomUUID();
    private final String sessionCookieName = "sb_session";

    private UUID tinThuongId;
    private UUID tinTaiTroId;

    @BeforeEach
    void setUp() {
        permissionService = Mockito.mock(CurrentPermissionAndCsrfService.class);
        kiemTraTinAdapter = new InMemoryKiemTraTinChoGoiYAdapter();
        kiemTraTinAdapter.clear();
        diemGoiYRepository = new InMemoryDiemGoiYRepository();
        lichSuXemRepository = new InMemoryLichSuXemRepository();

        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);
        Random random = new Random(100);

        GoiYApplicationService goiYApplicationService = new GoiYApplicationService(
                permissionService,
                kiemTraTinAdapter,
                diemGoiYRepository,
                new ThuatToanTinhDiemGoiY(),
                fixedClock,
                random
        );

        TuongTacApplicationService tuongTacApplicationService = new TuongTacApplicationService(
                permissionService,
                lichSuXemRepository,
                kiemTraTinAdapter,
                fixedClock
        );

        AuthSessionCookieConfig cookieConfig = Mockito.mock(AuthSessionCookieConfig.class);
        Mockito.when(cookieConfig.getSessionCookieName()).thenReturn(sessionCookieName);

        GoiYController controller = new GoiYController(
                goiYApplicationService,
                tuongTacApplicationService,
                cookieConfig
        );

        LuotXemTinController luotXemTinController = new LuotXemTinController(
                tuongTacApplicationService,
                cookieConfig
        );

        mockMvc = MockMvcBuilders.standaloneSetup(controller, luotXemTinController)
                .setControllerAdvice(new AuthExceptionHandler(), new ListingExceptionHandler())
                .build();

        // Chuẩn bị dữ liệu mẫu
        tinThuongId = UUID.randomUUID();
        kiemTraTinAdapter.mockThemTin(new ThongTinTinGoiY(
                tinThuongId,
                UUID.randomUUID(),
                "Tin bán nhà Quận 1",
                "Mô tả",
                "ban",
                "can_ho",
                new BigDecimal("2500000000"),
                "vnd_tong",
                new BigDecimal("2500000000"),
                BigDecimal.ZERO,
                new BigDecimal("50"),
                "Địa chỉ",
                "quan_1",
                new ViTriToaDo(new BigDecimal("10.7769"), new BigDecimal("106.7009")),
                now.minusSeconds(3600),
                null,
                "da_duyet",
                "hoat_dong",
                false
        ));

        tinTaiTroId = UUID.randomUUID();
        kiemTraTinAdapter.mockThemTin(new ThongTinTinGoiY(
                tinTaiTroId,
                UUID.randomUUID(),
                "Tin bán biệt thự tài trợ",
                "Mô tả",
                "ban",
                "nha_rieng",
                new BigDecimal("15000000000"),
                "vnd_tong",
                new BigDecimal("15000000000"),
                BigDecimal.ZERO,
                new BigDecimal("120"),
                "Địa chỉ",
                "quan_1",
                new ViTriToaDo(new BigDecimal("10.7750"), new BigDecimal("106.7020")),
                now.minusSeconds(7200),
                null,
                "da_duyet",
                "hoat_dong",
                true
        ));
    }

    @Test
    @DisplayName("API GET /api/recommendations - Trả về 200 OK kèm header Cache-Control: no-store và Vary: Cookie")
    void testGetRecommendations_Headers() throws Exception {
        Mockito.when(permissionService.phanGiaiPrincipalTuyChonChoYeuCauCongKhai(null))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/recommendations"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.VARY, "Cookie"))
                .andExpect(jsonPath("$.goiYTuNhien").isArray())
                .andExpect(jsonPath("$.duocTaiTro").isArray());
    }

    @Test
    @DisplayName("API GET /api/recommendations - Khách có GPS TP.HCM -> Nhận cả danh sách tự nhiên và tài trợ")
    void testGetRecommendations_KhachCoGps() throws Exception {
        Mockito.when(permissionService.phanGiaiPrincipalTuyChonChoYeuCauCongKhai(null))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/recommendations")
                        .param("viDo", "10.7769")
                        .param("kinhDo", "106.7009"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goiYTuNhien[0].tinId").value(tinThuongId.toString()))
                .andExpect(jsonPath("$.duocTaiTro[0].tinId").value(tinTaiTroId.toString()));
    }

    @Test
    @DisplayName("API GET /api/recommendations - Người dùng đăng nhập có điểm nền -> Ưu tiên tin điểm cao")
    void testGetRecommendations_NguoiDungCoDiemNen() throws Exception {
        PrincipalPhienHienTai principal = new PrincipalPhienHienTai(
                UUID.randomUUID(), userId, "hash", "user@test.com", "Test User", "0900000000",
                VaiTroTaiKhoan.NGUOI_DUNG, TrangThaiTaiKhoan.HOAT_DONG, true, 0L
        );
        Mockito.when(permissionService.phanGiaiPrincipalTuyChonChoYeuCauCongKhai("token-123"))
                .thenReturn(Optional.of(principal));

        // Lưu điểm nền cao cho tinThuongId
        diemGoiYRepository.save(new DiemGoiY(userId, tinThuongId, new BigDecimal("85.50"), now));

        mockMvc.perform(get("/api/recommendations")
                        .cookie(new Cookie(sessionCookieName, "token-123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goiYTuNhien[0].tinId").value(tinThuongId.toString()))
                .andExpect(jsonPath("$.goiYTuNhien[0].diemGoiY").value(85.50));
    }

    // =========================================================================
    // POST /api/listings/{listingId}/views theo Ma trận quyền #24 (UC-03, AC-03.2, S2-10)
    // =========================================================================

    @Test
    @DisplayName("API POST /api/listings/{listingId}/views - Khách chưa đăng nhập -> trả 401 CHUA_DANG_NHAP")
    void testPostViews_KhachChuaDangNhap_Tra401() throws Exception {
        Mockito.when(permissionService.kiemTraQuyenThaoTac(isNull(), eq(ThaoTacNghiepVu.GHI_NHAN_LUOT_XEM_TIN), isNull(), isNull()))
                .thenThrow(new UnauthenticatedSessionException());

        mockMvc.perform(post("/api/listings/{listingId}/views", tinThuongId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.maLoi").value("CHUA_DANG_NHAP"));

        assertThat(lichSuXemRepository.findByTaiKhoanId(userId)).isEmpty();
    }

    @Test
    @DisplayName("API POST /api/listings/{listingId}/views - Kiểm duyệt viên (KDV) -> trả 403 KHONG_DU_QUYEN")
    void testPostViews_KiemDuyetVien_Tra403() throws Exception {
        Mockito.when(permissionService.kiemTraQuyenThaoTac(eq("kdv-token"), eq(ThaoTacNghiepVu.GHI_NHAN_LUOT_XEM_TIN), isNull(), isNull()))
                .thenThrow(new InsufficientPermissionException("Vai trò kiem_duyet_vien không được phép thực hiện thao tác GHI_NHAN_LUOT_XEM_TIN."));

        mockMvc.perform(post("/api/listings/{listingId}/views", tinThuongId)
                        .cookie(new Cookie(sessionCookieName, "kdv-token")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.maLoi").value("KHONG_DU_QUYEN"));

        assertThat(lichSuXemRepository.findByTaiKhoanId(userId)).isEmpty();
    }

    @Test
    @DisplayName("API POST /api/listings/{listingId}/views - Quản trị viên (QTV) -> trả 403 KHONG_DU_QUYEN")
    void testPostViews_QuanTriVien_Tra403() throws Exception {
        Mockito.when(permissionService.kiemTraQuyenThaoTac(eq("qtv-token"), eq(ThaoTacNghiepVu.GHI_NHAN_LUOT_XEM_TIN), isNull(), isNull()))
                .thenThrow(new InsufficientPermissionException("Vai trò quan_tri_vien không được phép thực hiện thao tác GHI_NHAN_LUOT_XEM_TIN."));

        mockMvc.perform(post("/api/listings/{listingId}/views", tinThuongId)
                        .cookie(new Cookie(sessionCookieName, "qtv-token")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.maLoi").value("KHONG_DU_QUYEN"));

        assertThat(lichSuXemRepository.findByTaiKhoanId(userId)).isEmpty();
    }

    @Test
    @DisplayName("API POST /api/listings/{listingId}/views - Người dùng xem tin công khai -> trả 200 OK và lưu DB")
    void testPostViews_NguoiDung_ThanhCong_Tra200() throws Exception {
        PrincipalPhienHienTai principal = new PrincipalPhienHienTai(
                UUID.randomUUID(), userId, "hash", "user@test.com", "Test User", "0900000000",
                VaiTroTaiKhoan.NGUOI_DUNG, TrangThaiTaiKhoan.HOAT_DONG, true, 0L
        );
        Mockito.when(permissionService.kiemTraQuyenThaoTac(eq("user-token"), eq(ThaoTacNghiepVu.GHI_NHAN_LUOT_XEM_TIN), isNull(), isNull()))
                .thenReturn(principal);

        mockMvc.perform(post("/api/listings/{listingId}/views", tinThuongId)
                        .cookie(new Cookie(sessionCookieName, "user-token")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.VARY, "Cookie"))
                .andExpect(jsonPath("$.thanhCong").value(true))
                .andExpect(jsonPath("$.thongDiep").value("Đã ghi nhận lượt xem"));

        assertThat(lichSuXemRepository.findByTaiKhoanId(userId)).hasSize(1);
    }

    @Test
    @DisplayName("API POST /api/listings/{listingId}/views - Tin không công khai BR-01 -> trả 404 KHONG_TIM_THAY")
    void testPostViews_TinKhongCongKhai_Tra404() throws Exception {
        UUID tinKhongTonTai = UUID.randomUUID();
        PrincipalPhienHienTai principal = new PrincipalPhienHienTai(
                UUID.randomUUID(), userId, "hash", "user@test.com", "Test User", "0900000000",
                VaiTroTaiKhoan.NGUOI_DUNG, TrangThaiTaiKhoan.HOAT_DONG, true, 0L
        );
        Mockito.when(permissionService.kiemTraQuyenThaoTac(eq("user-token"), eq(ThaoTacNghiepVu.GHI_NHAN_LUOT_XEM_TIN), isNull(), isNull()))
                .thenReturn(principal);

        mockMvc.perform(post("/api/listings/{listingId}/views", tinKhongTonTai)
                        .cookie(new Cookie(sessionCookieName, "user-token")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.maLoi").value("KHONG_TIM_THAY"));
    }

    @Test
    @DisplayName("API POST /api/listings/{listingId}/views - ID sai định dạng UUID -> trả 404 KHONG_TIM_THAY")
    void testPostViews_IdSaiDinhDang_Tra404() throws Exception {
        mockMvc.perform(post("/api/listings/{listingId}/views", "invalid-uuid-format")
                        .cookie(new Cookie(sessionCookieName, "user-token")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.maLoi").value("KHONG_TIM_THAY"));
    }

    @Test
    @DisplayName("API POST /api/recommendations/interactions - Tương thích ngược delegate sang ghi nhận lượt xem")
    void testPostInteraction_TuongThichNguoc() throws Exception {
        PrincipalPhienHienTai principal = new PrincipalPhienHienTai(
                UUID.randomUUID(), userId, "hash", "user@test.com", "Test User", "0900000000",
                VaiTroTaiKhoan.NGUOI_DUNG, TrangThaiTaiKhoan.HOAT_DONG, true, 0L
        );
        Mockito.when(permissionService.kiemTraQuyenThaoTac(eq("token-123"), eq(ThaoTacNghiepVu.GHI_NHAN_LUOT_XEM_TIN), isNull(), isNull()))
                .thenReturn(principal);

        String jsonBody = """
                {
                    "tinId": "%s",
                    "loaiTuongTac": "xem"
                }
                """.formatted(tinThuongId);

        mockMvc.perform(post("/api/recommendations/interactions")
                        .cookie(new Cookie(sessionCookieName, "token-123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thanhCong").value(true));

        assertThat(lichSuXemRepository.findByTaiKhoanId(userId)).hasSize(1);
    }
}
