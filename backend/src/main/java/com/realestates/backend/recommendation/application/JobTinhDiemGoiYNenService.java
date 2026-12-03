package com.realestates.backend.recommendation.application;

import com.realestates.backend.recommendation.domain.DiemGoiY;
import com.realestates.backend.recommendation.domain.DiemGoiYRepository;
import com.realestates.backend.recommendation.domain.JobLeaseRepository;
import com.realestates.backend.recommendation.domain.LichSuXem;
import com.realestates.backend.recommendation.domain.LichSuXemRepository;
import com.realestates.backend.recommendation.domain.ViTriToaDo;
import com.realestates.backend.recommendation.infrastructure.KiemTraTinChoGoiYPort;
import com.realestates.backend.recommendation.infrastructure.KiemTraTinChoGoiYPort.ThongTinTinGoiY;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Service thực thi tác vụ nền tính điểm gợi ý bất động sản (Background Recommendation Job)
 * với cơ chế:
 * - Chu kỳ chạy mỗi phút (Job 1 phút)
 * - Cập nhật phần thay đổi (Incremental / Delta - Chỉ tính người có thay đổi)
 * - Khóa phân tán Lease (SDD-23 - CAS update, kiểm hai tiến trình chống đụng độ)
 * - Retry khi gặp lỗi tạm thời (Thử lại có giới hạn)
 * - Fallback hợp lệ khi job gặp sự cố (AC-03.2 & AC-03.3 - Gần trước, mới sau).
 */
@Service
public class JobTinhDiemGoiYNenService implements TrangThaiJobGoiYPort {

    public static final String TEN_JOB = "JOB_TINH_DIEM_GOI_Y";
    public static final Duration CUA_SO_CAP_NHAT_MAC_DINH_1_PHUT = Duration.ofMinutes(1);
    public static final Duration CUA_SO_CAP_NHAT_MAC_DINH_5_PHUT = Duration.ofMinutes(5);
    public static final Duration CUA_SO_LICH_SU_MAC_DINH_30_NGAY = Duration.ofDays(30);
    public static final Duration THOI_HAN_LEASE_MAC_DINH = Duration.ofMinutes(2);
    public static final int SO_LAN_RETRY_MAC_DINH = 3;
    public static final long THOI_GIAN_CHO_RETRY_MS_MAC_DINH = 50L;

    private static final Logger log = LoggerFactory.getLogger(JobTinhDiemGoiYNenService.class);

    private final JobLeaseRepository jobLeaseRepository;
    private final LichSuXemRepository lichSuXemRepository;
    private final DiemGoiYRepository diemGoiYRepository;
    private final KiemTraTinChoGoiYPort kiemTraTinPort;
    private final ThuatToanTinhDiemGoiY thuatToanTinhDiem;
    private final Clock clock;
    private final String instanceId;
    private final Duration thoiHanLease;
    private final int soLanRetryToiDa;
    private final long thoiGianChoRetryMs;

    // Watermark lưu thời điểm chạy thành công lần trước để chỉ quét người dùng có thay đổi
    private volatile Instant thoiDiemChayLanTruoc = null;

    // Trạng thái phục vụ cơ chế Fallback (AC-03.3)
    private volatile boolean dangKichHoatFallback = false;
    private volatile Instant thoiDiemLoiGanNhat = null;
    private volatile String thongDiepLoiGanNhat = null;

    public record KetQuaChayJob(
            boolean thanhCong,
            int soUserDaTinh,
            int soDiemDaLuu,
            String thongDiep,
            int soLanRetry,
            boolean daKichHoatFallback
    ) {
        public KetQuaChayJob(boolean thanhCong, int soUserDaTinh, int soDiemDaLuu, String thongDiep) {
            this(thanhCong, soUserDaTinh, soDiemDaLuu, thongDiep, 0, false);
        }
    }

    @Autowired
    public JobTinhDiemGoiYNenService(
            JobLeaseRepository jobLeaseRepository,
            LichSuXemRepository lichSuXemRepository,
            DiemGoiYRepository diemGoiYRepository,
            KiemTraTinChoGoiYPort kiemTraTinPort,
            @Value("${app.recommendation.job-max-retries:3}") int soLanRetryToiDa,
            @Value("${app.recommendation.job-retry-delay-ms:50}") long thoiGianChoRetryMs
    ) {
        this(
                jobLeaseRepository,
                lichSuXemRepository,
                diemGoiYRepository,
                kiemTraTinPort,
                new ThuatToanTinhDiemGoiY(),
                Clock.systemUTC(),
                UUID.randomUUID().toString(),
                THOI_HAN_LEASE_MAC_DINH,
                soLanRetryToiDa,
                thoiGianChoRetryMs
        );
    }

    public JobTinhDiemGoiYNenService(
            JobLeaseRepository jobLeaseRepository,
            LichSuXemRepository lichSuXemRepository,
            DiemGoiYRepository diemGoiYRepository,
            KiemTraTinChoGoiYPort kiemTraTinPort
    ) {
        this(
                jobLeaseRepository,
                lichSuXemRepository,
                diemGoiYRepository,
                kiemTraTinPort,
                SO_LAN_RETRY_MAC_DINH,
                THOI_GIAN_CHO_RETRY_MS_MAC_DINH
        );
    }

    public JobTinhDiemGoiYNenService(
            JobLeaseRepository jobLeaseRepository,
            LichSuXemRepository lichSuXemRepository,
            DiemGoiYRepository diemGoiYRepository,
            KiemTraTinChoGoiYPort kiemTraTinPort,
            ThuatToanTinhDiemGoiY thuatToanTinhDiem,
            Clock clock,
            String instanceId
    ) {
        this(
                jobLeaseRepository,
                lichSuXemRepository,
                diemGoiYRepository,
                kiemTraTinPort,
                thuatToanTinhDiem,
                clock,
                instanceId,
                THOI_HAN_LEASE_MAC_DINH,
                SO_LAN_RETRY_MAC_DINH,
                0L
        );
    }

    public JobTinhDiemGoiYNenService(
            JobLeaseRepository jobLeaseRepository,
            LichSuXemRepository lichSuXemRepository,
            DiemGoiYRepository diemGoiYRepository,
            KiemTraTinChoGoiYPort kiemTraTinPort,
            ThuatToanTinhDiemGoiY thuatToanTinhDiem,
            Clock clock,
            String instanceId,
            Duration thoiHanLease,
            int soLanRetryToiDa,
            long thoiGianChoRetryMs
    ) {
        this.jobLeaseRepository = Objects.requireNonNull(jobLeaseRepository, "jobLeaseRepository không được null");
        this.lichSuXemRepository = Objects.requireNonNull(lichSuXemRepository, "lichSuXemRepository không được null");
        this.diemGoiYRepository = Objects.requireNonNull(diemGoiYRepository, "diemGoiYRepository không được null");
        this.kiemTraTinPort = Objects.requireNonNull(kiemTraTinPort, "kiemTraTinPort không được null");
        this.thuatToanTinhDiem = Objects.requireNonNull(thuatToanTinhDiem, "thuatToanTinhDiem không được null");
        this.clock = Objects.requireNonNull(clock, "clock không được null");
        this.instanceId = instanceId != null ? instanceId : UUID.randomUUID().toString();
        this.thoiHanLease = thoiHanLease != null ? thoiHanLease : THOI_HAN_LEASE_MAC_DINH;
        this.soLanRetryToiDa = Math.max(1, soLanRetryToiDa);
        this.thoiGianChoRetryMs = Math.max(0, thoiGianChoRetryMs);
    }

    public String getInstanceId() {
        return instanceId;
    }

    public Instant getThoiDiemChayLanTruoc() {
        return thoiDiemChayLanTruoc;
    }

    public void setThoiDiemChayLanTruoc(Instant thoiDiemChayLanTruoc) {
        this.thoiDiemChayLanTruoc = thoiDiemChayLanTruoc;
    }

    // --- Triển khai TrangThaiJobGoiYPort cho Fallback ---

    @Override
    public boolean isDangKichHoatFallback() {
        try {
            boolean sharedFallback = jobLeaseRepository.isFallbackActive(TEN_JOB);
            if (!sharedFallback && dangKichHoatFallback) {
                dangKichHoatFallback = false;
            }
            return sharedFallback;
        } catch (RuntimeException ex) {
            return dangKichHoatFallback;
        }
    }

    @Override
    public Instant getThoiDiemLoiGanNhat() {
        return thoiDiemLoiGanNhat;
    }

    @Override
    public String getThongDiepLoiGanNhat() {
        return thongDiepLoiGanNhat;
    }

    public void resetTrangThaiFallback() {
        this.dangKichHoatFallback = false;
        this.thoiDiemLoiGanNhat = null;
        this.thongDiepLoiGanNhat = null;
    }

    /**
     * Thực hiện chu kỳ chạy tính điểm nền theo yêu cầu S2-10:
     * - Giành khóa phân tán Lease (SDD-23).
     * - Chỉ quét và tính toán điểm cho người dùng CÓ THAY ĐỔI tương tác.
     * - Áp dụng cơ chế Retry khi gặp lỗi tạm thời.
     * - Kích hoạt Fallback hợp lệ ("Gần trước, mới sau") khi các lần Retry thất bại.
     */
    public KetQuaChayJob chayJobTinhDiemNen(Duration cuaSoCapNhatTuongTac) {
        Instant now = clock.instant();

        // 1. Giành quyền sở hữu Distributed Lease với retry có giới hạn nếu kho lease lỗi tạm thời
        String activeToken = null;
        int soLanThuLease = 0;
        Exception loiLeaseCuoi = null;
        while (soLanThuLease < soLanRetryToiDa) {
            try {
                var tokenOpt = jobLeaseRepository.acquireLeaseToken(TEN_JOB, instanceId, thoiHanLease, now);
                if (tokenOpt.isEmpty()) {
                    log.info("Tiến trình {} bỏ qua nhịp chạy vì lease đang thuộc về tiến trình khác", instanceId);
                    return new KetQuaChayJob(false, 0, 0, "Lease đang được giữ bởi tiến trình khác", 0, false);
                }
                activeToken = tokenOpt.get();
                break;
            } catch (Exception ex) {
                soLanThuLease++;
                loiLeaseCuoi = ex;
                log.warn("Tiến trình {} lấy lease thất bại lần {}/{}: {}",
                        instanceId, soLanThuLease, soLanRetryToiDa, ex.getMessage());
                if (soLanThuLease < soLanRetryToiDa && thoiGianChoRetryMs > 0) {
                    try {
                        Thread.sleep(thoiGianChoRetryMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }

        if (activeToken == null) {
            this.dangKichHoatFallback = true;
            this.thoiDiemLoiGanNhat = now;
            this.thongDiepLoiGanNhat = loiLeaseCuoi != null ? loiLeaseCuoi.getMessage() : "Không thể truy cập kho lease";
            try {
                jobLeaseRepository.recordAcquireFailure(TEN_JOB, instanceId, now);
            } catch (Exception ignored) {
            }
            return new KetQuaChayJob(
                    false,
                    0,
                    0,
                    "Không thể lấy lease sau " + soLanThuLease + " lần thử: " + thongDiepLoiGanNhat,
                    soLanThuLease,
                    true
            );
        }

        // 2. Thực thi nghiệp vụ (bao gồm đọc checkpoint) trong phạm vi Retry sau khi đã lấy token
        int soLanThuDaThucHien = 0;
        Exception loiCuoiCung = null;

        while (soLanThuDaThucHien < soLanRetryToiDa) {
            try {
                if (!jobLeaseRepository.renewLeaseWithToken(TEN_JOB, activeToken, thoiHanLease, clock.instant())) {
                    log.warn("Tiến trình {} mất quyền giữ lease khi gia hạn", instanceId);
                    return new KetQuaChayJob(false, 0, 0, "Mất quyền giữ lease khi gia hạn", soLanThuDaThucHien, false);
                }

                // Xác định phạm vi quét thay đổi từ checkpoint bền vững trong kho dùng chung
                Instant tuThoiDiemQuet;
                Instant checkpoint = null;
                if (cuaSoCapNhatTuongTac != null) {
                    tuThoiDiemQuet = now.minus(cuaSoCapNhatTuongTac);
                } else {
                    checkpoint = jobLeaseRepository.findLastProcessedAt(TEN_JOB).orElse(thoiDiemChayLanTruoc);
                    if (checkpoint != null) {
                        tuThoiDiemQuet = checkpoint.isAfter(now) ? now : checkpoint;
                    } else {
                        tuThoiDiemQuet = now.minus(CUA_SO_CAP_NHAT_MAC_DINH_1_PHUT);
                    }
                }

                // a. Luôn đưa tài khoản đang chờ trong hàng đợi vào tập cần tính (kể cả lượt đầu)
                Map<UUID, Long> taiKhoanCanTinhTuXem = lichSuXemRepository.findTaiKhoanCanTinhDiem();
                Set<UUID> tapUserId = new LinkedHashSet<>(taiKhoanCanTinhTuXem.keySet());
                if (cuaSoCapNhatTuongTac != null || checkpoint == null || tapUserId.isEmpty()) {
                    tapUserId.addAll(lichSuXemRepository.findTaiKhoanCoTuongTacTrongKhoang(tuThoiDiemQuet, now));
                }
                List<UUID> danhSachUserId = List.copyOf(tapUserId);

                if (danhSachUserId.isEmpty()) {
                    final String tokenForCheckpoint = activeToken;
                    boolean checkpointed = jobLeaseRepository.executeWithValidLease(
                            TEN_JOB,
                            tokenForCheckpoint,
                            clock.instant(),
                            () -> {
                                if (!jobLeaseRepository.updateLastProcessedAtWithToken(TEN_JOB, tokenForCheckpoint, now)) {
                                    throw new IllegalStateException("Không thể cập nhật checkpoint với lease token hiện tại");
                                }
                            }
                    );
                    if (!checkpointed) {
                        log.warn("Tiến trình {} mất quyền giữ lease khi cập nhật checkpoint", instanceId);
                        return new KetQuaChayJob(false, 0, 0, "Mất quyền giữ lease khi cập nhật checkpoint", soLanThuDaThucHien, false);
                    }
                    thoiDiemChayLanTruoc = now;
                    dangKichHoatFallback = false;
                    thoiDiemLoiGanNhat = null;
                    thongDiepLoiGanNhat = null;
                    nhaLeaseAnToan(activeToken);
                    return new KetQuaChayJob(
                            true,
                            0,
                            0,
                            "Không có tương tác mới nào trong cửa sổ đã quét",
                            soLanThuDaThucHien,
                            false
                    );
                }

                // b. Lấy danh sách tin công khai hợp lệ theo BR-01
                List<ThongTinTinGoiY> danhSachTin = kiemTraTinPort.layDanhSachTinCongKhaiHopLe(null, now);
                Map<UUID, ThongTinTinGoiY> mapTin = danhSachTin.stream()
                        .collect(Collectors.toMap(ThongTinTinGoiY::tinId, t -> t, (t1, t2) -> t1));

                List<DiemGoiY> tatCaDiemMoi = new ArrayList<>();

                // c. Tính toán điểm trong cửa sổ 30 ngày chỉ cho người dùng có thay đổi và gia hạn lease trong lúc tính
                Instant tuThoiDiem30Ngay = now.minus(CUA_SO_LICH_SU_MAC_DINH_30_NGAY);
                for (UUID userId : danhSachUserId) {
                    if (!jobLeaseRepository.renewLeaseWithToken(TEN_JOB, activeToken, thoiHanLease, clock.instant())) {
                        log.warn("Tiến trình {} mất quyền giữ lease trong quá trình tính điểm", instanceId);
                        return new KetQuaChayJob(false, 0, 0, "Mất quyền giữ lease trong quá trình tính điểm", soLanThuDaThucHien, false);
                    }
                    List<LichSuXem> lichSu30Ngay = lichSuXemRepository.findByTaiKhoanIdTrongKhoang(userId, tuThoiDiem30Ngay, now);
                    int daTinhTin = 0;
                    for (ThongTinTinGoiY tin : danhSachTin) {
                        if (daTinhTin > 0 && daTinhTin % 100 == 0
                                && !jobLeaseRepository.renewLeaseWithToken(TEN_JOB, activeToken, thoiHanLease, clock.instant())) {
                            log.warn("Tiến trình {} mất quyền giữ lease trong quá trình tính điểm", instanceId);
                            return new KetQuaChayJob(false, 0, 0, "Mất quyền giữ lease trong quá trình tính điểm", soLanThuDaThucHien, false);
                        }
                        BigDecimal diem = thuatToanTinhDiem.tinhDiemTongHop(
                                tin,
                                ViTriToaDo.TOA_DO_MAC_DINH_TPHCM,
                                lichSu30Ngay,
                                mapTin,
                                now
                        );
                        tatCaDiemMoi.add(new DiemGoiY(userId, tin.tinId(), diem, now));
                        daTinhTin++;
                    }
                }

                Map<UUID, Long> daTinhTuXem = new LinkedHashMap<>();
                for (UUID userId : danhSachUserId) {
                    Long version = taiKhoanCanTinhTuXem.get(userId);
                    if (version != null) {
                        daTinhTuXem.put(userId, version);
                    }
                }

                // d. Xác minh lease token trong cùng giao dịch ghi điểm, xác nhận hàng đợi và cập nhật checkpoint
                final String tokenForWrite = activeToken;
                boolean ghiThanhCong = jobLeaseRepository.executeWithValidLease(
                        TEN_JOB,
                        tokenForWrite,
                        clock.instant(),
                        () -> {
                            diemGoiYRepository.saveAll(tatCaDiemMoi);
                            if (!daTinhTuXem.isEmpty()) {
                                lichSuXemRepository.xacNhanDaTinhDiem(daTinhTuXem);
                            }
                            if (!jobLeaseRepository.updateLastProcessedAtWithToken(TEN_JOB, tokenForWrite, now)) {
                                throw new IllegalStateException("Không thể cập nhật checkpoint với lease token hiện tại");
                            }
                        }
                );
                if (!ghiThanhCong) {
                    log.warn("Tiến trình {} mất lease trước khi ghi điểm", instanceId);
                    return new KetQuaChayJob(false, 0, 0, "Mất quyền giữ lease tại bước ghi", soLanThuDaThucHien, false);
                }

                // e. Chốt kết quả xong mới nhả lease riêng biệt (lỗi nhả lease không kích hoạt retry ghi lại điểm)
                thoiDiemChayLanTruoc = now;
                dangKichHoatFallback = false;
                thoiDiemLoiGanNhat = null;
                thongDiepLoiGanNhat = null;
                nhaLeaseAnToan(activeToken);

                return new KetQuaChayJob(
                        true,
                        danhSachUserId.size(),
                        tatCaDiemMoi.size(),
                        "Tính toán thành công điểm nền cho " + danhSachUserId.size() + " tài khoản có thay đổi",
                        soLanThuDaThucHien,
                        false
                );

            } catch (Exception ex) {
                soLanThuDaThucHien++;
                loiCuoiCung = ex;
                log.warn("Tiến trình {} chạy job thất bại lần {}/{}: {}",
                        instanceId, soLanThuDaThucHien, soLanRetryToiDa, ex.getMessage());

                if (soLanThuDaThucHien < soLanRetryToiDa && thoiGianChoRetryMs > 0) {
                    try {
                        Thread.sleep(thoiGianChoRetryMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }

        // 4. Khi tất cả các lần Retry đều thất bại -> Lưu trạng thái lỗi dùng chung để mọi instance bật Fallback (AC-03.3)
        this.dangKichHoatFallback = true;
        this.thoiDiemLoiGanNhat = now;
        this.thongDiepLoiGanNhat = loiCuoiCung != null ? loiCuoiCung.getMessage() : "Lỗi không xác định";
        try {
            jobLeaseRepository.recordFailure(TEN_JOB, activeToken, now);
        } catch (Exception ignored) {
        }
        log.error("Job tính điểm nền thất bại sau {} lần thử, kích hoạt Fallback: {}",
                soLanThuDaThucHien, thongDiepLoiGanNhat);

        // Luôn nhả lease an toàn để không giữ khóa khi lỗi
        nhaLeaseAnToan(activeToken);

        return new KetQuaChayJob(
                false,
                0,
                0,
                "Job thất bại sau " + soLanThuDaThucHien + " lần thử: " + thongDiepLoiGanNhat,
                soLanThuDaThucHien,
                true
        );
    }

    private void nhaLeaseAnToan(String leaseToken) {
        if (leaseToken == null) {
            return;
        }
        try {
            boolean released = jobLeaseRepository.releaseLeaseWithToken(TEN_JOB, leaseToken, clock.instant());
            if (!released) {
                log.warn("Tiến trình {} không thể nhả lease (có thể đã hết hạn hoặc thuộc về tiến trình khác)", instanceId);
            }
        } catch (Exception ex) {
            log.warn("Lỗi khi nhả lease của tiến trình {}: {}", instanceId, ex.getMessage());
        }
    }

    /**
     * Chạy job mỗi phút (Job 1 phút - Task S2-10).
     * Tiếp tục từ checkpoint bền vững của lần chạy trước để không bỏ sót tương tác giữa hai nhịp.
     */
    public KetQuaChayJob chayJobMoiPhut() {
        return chayJobTinhDiemNen(null);
    }

    /**
     * Chạy job cập nhật phần thay đổi dựa theo watermark của lần chạy trước.
     */
    public KetQuaChayJob chayJobCapNhatPhanThayDoi() {
        return chayJobTinhDiemNen(null);
    }

    /**
     * Chạy chu kỳ tính điểm nền mặc định (chu kỳ 1 phút theo Task S2-10).
     */
    public KetQuaChayJob chayJobTinhDiemNen() {
        return chayJobMoiPhut();
    }

    /**
     * Tự động kích hoạt job theo lịch định kỳ mỗi phút
     * (mặc định 1 phút = 60.000 ms theo Task S2-10 và kiến trúc SDD-23).
     */
    @Scheduled(fixedDelayString = "${app.recommendation.job-interval-ms:60000}")
    public void scheduledRun() {
        try {
            chayJobTinhDiemNen();
        } catch (Exception e) {
            log.warn("Lỗi khi chạy scheduled job tính điểm nền: {}", e.getMessage());
        }
    }
}
