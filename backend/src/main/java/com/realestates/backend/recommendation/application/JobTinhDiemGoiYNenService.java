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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Service thực thi tác vụ nền tính điểm gợi ý bất động sản (Background Recommendation Job)
 * với cơ chế khóa phân tán Lease chống đụng độ khi chạy đa tiến trình theo kiến trúc SDD-23.
 */
@Service
public class JobTinhDiemGoiYNenService {

    public static final String TEN_JOB = "JOB_TINH_DIEM_GOI_Y";
    private static final Logger log = LoggerFactory.getLogger(JobTinhDiemGoiYNenService.class);

    private final JobLeaseRepository jobLeaseRepository;
    private final LichSuXemRepository lichSuXemRepository;
    private final DiemGoiYRepository diemGoiYRepository;
    private final KiemTraTinChoGoiYPort kiemTraTinPort;
    private final ThuatToanTinhDiemGoiY thuatToanTinhDiem;
    private final Clock clock;
    private final String instanceId;
    private final AtomicReference<Instant> mocXuLyThanhCongCuoi = new AtomicReference<>();

    public record KetQuaChayJob(
            boolean thanhCong,
            int soUserDaTinh,
            int soDiemDaLuu,
            String thongDiep
    ) {
    }

    @Autowired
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
                new ThuatToanTinhDiemGoiY(),
                Clock.systemUTC(),
                UUID.randomUUID().toString()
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
        this.jobLeaseRepository = Objects.requireNonNull(jobLeaseRepository, "jobLeaseRepository không được null");
        this.lichSuXemRepository = Objects.requireNonNull(lichSuXemRepository, "lichSuXemRepository không được null");
        this.diemGoiYRepository = Objects.requireNonNull(diemGoiYRepository, "diemGoiYRepository không được null");
        this.kiemTraTinPort = Objects.requireNonNull(kiemTraTinPort, "kiemTraTinPort không được null");
        this.thuatToanTinhDiem = Objects.requireNonNull(thuatToanTinhDiem, "thuatToanTinhDiem không được null");
        this.clock = Objects.requireNonNull(clock, "clock không được null");
        this.instanceId = instanceId != null ? instanceId : UUID.randomUUID().toString();
    }

    public String getInstanceId() {
        return instanceId;
    }

    public Optional<Instant> getMocXuLyThanhCongCuoi() {
        return Optional.ofNullable(mocXuLyThanhCongCuoi.get());
    }

    public void setMocXuLyThanhCongCuoi(Instant moc) {
        mocXuLyThanhCongCuoi.set(moc);
    }

    public boolean coQuyenGiuLease(Instant now) {
        return jobLeaseRepository.findByName(TEN_JOB)
                .map(lease -> lease.thuocVe(instanceId) && lease.conHieuLuc(now))
                .orElse(false);
    }

    /**
     * Thực hiện một chu kỳ chạy tính điểm nền (được gọi từ Spring @Scheduled hoặc gọi thủ công / test).
     */
    public KetQuaChayJob chayJobTinhDiemNen(Duration cuaSoCapNhatTuongTac) {
        Instant now = clock.instant();

        // 1. Cố gắng giành lease trong 2 phút
        boolean daGianhLease = jobLeaseRepository.acquireOrRenewLease(
                TEN_JOB,
                instanceId,
                Duration.ofMinutes(2),
                now
        );

        if (!daGianhLease) {
            log.info("Tiến trình {} bỏ qua nhịp chạy vì lease đang thuộc về tiến trình khác", instanceId);
            return new KetQuaChayJob(false, 0, 0, "Lease đang được giữ bởi tiến trình khác");
        }

        try {
            // 2. Quét danh sách người dùng có tương tác trong cửa sổ thời gian
            // Sử dụng mốc xử lý thành công cuối nếu có để không bỏ sót tương tác trong lúc job chạy
            Instant mocCuoi = mocXuLyThanhCongCuoi.get();
            Instant tuThoiDiem = (mocCuoi != null)
                    ? mocCuoi
                    : now.minus(cuaSoCapNhatTuongTac != null ? cuaSoCapNhatTuongTac : Duration.ofMinutes(5));
            List<UUID> danhSachUserId = lichSuXemRepository.findTaiKhoanCoTuongTacTrongKhoang(tuThoiDiem, now);

            if (danhSachUserId.isEmpty()) {
                jobLeaseRepository.releaseLease(TEN_JOB, instanceId, now);
                mocXuLyThanhCongCuoi.set(now);
                return new KetQuaChayJob(true, 0, 0, "Không có tương tác mới nào trong cửa sổ 5 phút");
            }

            // 3. Lấy danh sách tin công khai hợp lệ (BR-01)
            List<ThongTinTinGoiY> danhSachTin = kiemTraTinPort.layDanhSachTinCongKhaiHopLe(null, now);
            Map<UUID, ThongTinTinGoiY> mapTin = danhSachTin.stream()
                    .collect(Collectors.toMap(ThongTinTinGoiY::tinId, t -> t, (t1, t2) -> t1));

            int tongDiemDaLuu = 0;
            int soUserDaTinh = 0;

            // 4. Tính toán điểm cho từng user
            for (UUID userId : danhSachUserId) {
                List<LichSuXem> lichSu = lichSuXemRepository.findByTaiKhoanId(userId);
                List<DiemGoiY> danhSachDiemMoi = new ArrayList<>();

                for (ThongTinTinGoiY tin : danhSachTin) {
                    BigDecimal diem = thuatToanTinhDiem.tinhDiemTongHop(
                            tin,
                            ViTriToaDo.TOA_DO_MAC_DINH_TPHCM, // vị trí mặc định người dùng
                            lichSu,
                            mapTin,
                            now
                    );
                    danhSachDiemMoi.add(new DiemGoiY(userId, tin.tinId(), diem, now));
                }

                // Kiểm tra quyền giữ lease ngay tại bước ghi
                Instant thoiDiemGhi = clock.instant();
                if (!coQuyenGiuLease(thoiDiemGhi)) {
                    log.warn("Tiến trình {} mất quyền giữ lease tại bước ghi cho user {}, hủy ghi đè điểm", instanceId, userId);
                    return new KetQuaChayJob(false, soUserDaTinh, tongDiemDaLuu, "Mất quyền giữ lease trong quá trình ghi điểm");
                }

                diemGoiYRepository.saveAll(danhSachDiemMoi);
                tongDiemDaLuu += danhSachDiemMoi.size();
                soUserDaTinh++;
            }

            // 5. Giải phóng lease và lưu mốc xử lý thành công
            jobLeaseRepository.releaseLease(TEN_JOB, instanceId, now);
            mocXuLyThanhCongCuoi.set(now);

            return new KetQuaChayJob(
                    true,
                    danhSachUserId.size(),
                    tongDiemDaLuu,
                    "Tính toán thành công điểm nền cho " + danhSachUserId.size() + " tài khoản"
            );

        } catch (Exception ex) {
            log.error("Lỗi trong quá trình chạy job tính điểm nền", ex);
            jobLeaseRepository.releaseLease(TEN_JOB, instanceId, now);
            throw ex;
        }
    }

    /**
     * Tự động kích hoạt job theo lịch định kỳ (mặc định 5 phút = 300.000 ms theo Q28 & SDD-23).
     */
    @Scheduled(fixedDelayString = "${app.recommendation.job-interval-ms:300000}")
    public void scheduledRun() {
        try {
            chayJobTinhDiemNen(Duration.ofMinutes(5));
        } catch (Exception e) {
            log.warn("Lỗi khi chạy scheduled job tính điểm nền: {}", e.getMessage());
        }
    }
}
