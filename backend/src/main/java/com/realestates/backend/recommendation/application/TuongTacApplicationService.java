package com.realestates.backend.recommendation.application;

import com.realestates.backend.auth.application.CurrentPermissionAndCsrfService;
import com.realestates.backend.auth.domain.PrincipalPhienHienTai;
import com.realestates.backend.auth.domain.ThaoTacNghiepVu;
import com.realestates.backend.listing.exception.ListingNotFoundException;
import com.realestates.backend.recommendation.domain.LichSuXem;
import com.realestates.backend.recommendation.domain.LichSuXemRepository;
import com.realestates.backend.recommendation.dto.GhiNhanTuongTacRequest;
import com.realestates.backend.recommendation.infrastructure.KiemTraTinChoGoiYPort;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TuongTacApplicationService {

    private final CurrentPermissionAndCsrfService permissionAndCsrfService;
    private final LichSuXemRepository lichSuXemRepository;
    private final KiemTraTinChoGoiYPort kiemTraTinPort;
    private final Clock clock;

    @Autowired
    public TuongTacApplicationService(
            CurrentPermissionAndCsrfService permissionAndCsrfService,
            LichSuXemRepository lichSuXemRepository,
            KiemTraTinChoGoiYPort kiemTraTinPort
    ) {
        this(permissionAndCsrfService, lichSuXemRepository, kiemTraTinPort, Clock.systemUTC());
    }

    public TuongTacApplicationService(
            CurrentPermissionAndCsrfService permissionAndCsrfService,
            LichSuXemRepository lichSuXemRepository,
            KiemTraTinChoGoiYPort kiemTraTinPort,
            Clock clock
    ) {
        this.permissionAndCsrfService = Objects.requireNonNull(permissionAndCsrfService, "permissionAndCsrfService không được null");
        this.lichSuXemRepository = Objects.requireNonNull(lichSuXemRepository, "lichSuXemRepository không được null");
        this.kiemTraTinPort = Objects.requireNonNull(kiemTraTinPort, "kiemTraTinPort không được null");
        this.clock = Objects.requireNonNull(clock, "clock không được null");
    }

    /**
     * Ghi nhận lượt xem tin đăng theo Ma trận quyền Sprint 2 (#24, UC-03, AC-03.2, S2-10, TS2-09).
     * Endpoint: POST /api/listings/{listingId}/views
     * - Khách: 401 CHUA_DANG_NHAP (UnauthenticatedSessionException).
     * - KDV / QTV: 403 KHONG_DU_QUYEN (InsufficientPermissionException).
     * - Người dùng (nguoi_dung): 200 OK, ghi nhận vào CSDL.
     * - Tin không tồn tại hoặc không công khai (BR-01): 404 KHONG_TIM_THAY (ListingNotFoundException).
     * - TS2-09: Cùng tài khoản xem cùng tin nhiều lần trong 1 ngày theo giờ VN chỉ ghi 1 dòng.
     */
    public boolean ghiNhanLuotXem(String rawSessionCookie, UUID listingId) {
        Objects.requireNonNull(listingId, "listingId không được null");

        // 1. Kiểm tra quyền thao tác theo Ma trận Sprint 2:
        // Thao tác GHI_NHAN_LUOT_XEM_TIN chỉ cho phép vai trò nguoi_dung.
        // Khách chưa đăng nhập -> ném UnauthenticatedSessionException (401).
        // KDV, QTV -> ném InsufficientPermissionException (403).
        PrincipalPhienHienTai principal = permissionAndCsrfService.kiemTraQuyenThaoTac(
                rawSessionCookie,
                ThaoTacNghiepVu.GHI_NHAN_LUOT_XEM_TIN,
                null,
                null
        );

        Instant now = clock.instant();

        // 2. BR-01: Tin đăng phải tồn tại và đang công khai hợp lệ
        boolean tinHopLe = kiemTraTinPort.kiemTraTinHopLeCongKhai(listingId, now);
        if (!tinHopLe) {
            throw new ListingNotFoundException();
        }

        // 3. TS2-09: Lưu lịch sử xem (PostgreSql / In-memory tự khử trùng lặp theo ngày theo giờ VN)
        LichSuXem lichSu = LichSuXem.taoMoi(principal.getTaiKhoanId(), listingId, now);
        lichSuXemRepository.save(lichSu);

        return true;
    }

    /**
     * Ghi nhận tương tác tương thích với DTO GhiNhanTuongTacRequest.
     */
    public boolean ghiNhanTuongTac(String rawSessionCookie, GhiNhanTuongTacRequest request) {
        Objects.requireNonNull(request, "request không được null");
        Objects.requireNonNull(request.tinId(), "tinId không được null");
        return ghiNhanLuotXem(rawSessionCookie, request.tinId());
    }
}
