package com.realestates.backend.recommendation.application;

import static org.junit.jupiter.api.Assertions.*;

import com.realestates.backend.recommendation.domain.DiemGoiY;
import com.realestates.backend.recommendation.domain.LichSuXem;
import com.realestates.backend.recommendation.domain.ViTriToaDo;
import com.realestates.backend.recommendation.infrastructure.InMemoryDiemGoiYRepository;
import com.realestates.backend.recommendation.infrastructure.InMemoryJobLeaseRepository;
import com.realestates.backend.recommendation.infrastructure.InMemoryKiemTraTinChoGoiYAdapter;
import com.realestates.backend.recommendation.infrastructure.InMemoryLichSuXemRepository;
import com.realestates.backend.recommendation.infrastructure.KiemTraTinChoGoiYPort.ThongTinTinGoiY;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JobTinhDiemGoiYNenServiceTest {

    private InMemoryJobLeaseRepository leaseRepository;
    private InMemoryLichSuXemRepository lichSuXemRepository;
    private InMemoryDiemGoiYRepository diemGoiYRepository;
    private InMemoryKiemTraTinChoGoiYAdapter kiemTraTinAdapter;
    private ThuatToanTinhDiemGoiY thuatToanTinhDiem;
    private Clock fixedClock;

    private final Instant now = Instant.parse("2026-11-24T10:00:00Z");

    @BeforeEach
    void setUp() {
        leaseRepository = new InMemoryJobLeaseRepository();
        lichSuXemRepository = new InMemoryLichSuXemRepository();
        diemGoiYRepository = new InMemoryDiemGoiYRepository();
        kiemTraTinAdapter = new InMemoryKiemTraTinChoGoiYAdapter();
        kiemTraTinAdapter.clear();
        thuatToanTinhDiem = new ThuatToanTinhDiemGoiY();
        fixedClock = Clock.fixed(now, ZoneOffset.UTC);
    }

    @Test
    @DisplayName("SDD-23: Distributed Lease chống đụng độ - Chỉ 1 tiến trình được chạy, tiến trình thứ 2 bị chặn")
    void testDistributedLease_ChongDungDoDaTienTrinh() {
        JobTinhDiemGoiYNenService instance1 = new JobTinhDiemGoiYNenService(
                leaseRepository, lichSuXemRepository, diemGoiYRepository, kiemTraTinAdapter,
                thuatToanTinhDiem, fixedClock, "instance-pod-01"
        );

        JobTinhDiemGoiYNenService instance2 = new JobTinhDiemGoiYNenService(
                leaseRepository, lichSuXemRepository, diemGoiYRepository, kiemTraTinAdapter,
                thuatToanTinhDiem, fixedClock, "instance-pod-02"
        );

        // Instance 1 chủ động giành lease trong 2 phút
        boolean gianhLease1 = leaseRepository.acquireOrRenewLease(
                JobTinhDiemGoiYNenService.TEN_JOB,
                instance1.getInstanceId(),
                Duration.ofMinutes(2),
                now
        );
        assertTrue(gianhLease1, "Instance 1 phải giành được lease ban đầu");

        // Instance 2 cố gắng chạy cùng lúc
        var ketQua2 = instance2.chayJobTinhDiemNen(Duration.ofMinutes(5));
        assertFalse(ketQua2.thanhCong(), "Instance 2 phải bị từ chối do lease đang bận");
        assertTrue(ketQua2.thongDiep().contains("Lease đang được giữ bởi tiến trình khác"));

        // Instance 1 giải phóng lease
        leaseRepository.releaseLease(JobTinhDiemGoiYNenService.TEN_JOB, instance1.getInstanceId(), now);

        // Sau khi instance 1 nhả lease, instance 2 chạy lại sẽ thành công
        var ketQua2Sau = instance2.chayJobTinhDiemNen(Duration.ofMinutes(5));
        assertTrue(ketQua2Sau.thanhCong(), "Instance 2 phải chạy thành công sau khi lease được giải phóng");
    }

    @Test
    @DisplayName("AC-03.2 & Q28: Cửa sổ 5 phút - Quét và cập nhật điểm nền cho người dùng có tương tác mới")
    void testCapNhatDiemTrongCuaSo5Phut() {
        JobTinhDiemGoiYNenService jobService = new JobTinhDiemGoiYNenService(
                leaseRepository, lichSuXemRepository, diemGoiYRepository, kiemTraTinAdapter,
                thuatToanTinhDiem, fixedClock, "worker-node-1"
        );

        UUID user1Id = UUID.randomUUID();
        UUID user2Id = UUID.randomUUID();
        UUID tinId = UUID.randomUUID();

        kiemTraTinAdapter.mockThemTin(new ThongTinTinGoiY(
                tinId, UUID.randomUUID(), "Căn hộ Q1", "Mô tả", "ban", "can_ho",
                new BigDecimal("2000000000"), "vnd_tong", new BigDecimal("2000000000"),
                BigDecimal.ZERO, new BigDecimal("50"), "Địa chỉ", "Quan 1",
                ViTriToaDo.TOA_DO_MAC_DINH_TPHCM, now, null, "da_duyet", "hoat_dong", false
        ));

        // User 1 có tương tác xem tin cách đây 2 phút (nằm trong cửa sổ 5 phút)
        lichSuXemRepository.save(new LichSuXem(UUID.randomUUID(), user1Id, tinId, now.minus(2, ChronoUnit.MINUTES)));

        // User 2 có tương tác cách đây 10 phút (ngoài cửa sổ 5 phút)
        lichSuXemRepository.save(new LichSuXem(UUID.randomUUID(), user2Id, tinId, now.minus(10, ChronoUnit.MINUTES)));

        // Chạy job với cửa sổ 5 phút
        var ketQua = jobService.chayJobTinhDiemNen(Duration.ofMinutes(5));

        assertTrue(ketQua.thanhCong());
        // Chỉ có User 1 được tính toán
        assertEquals(1, ketQua.soUserDaTinh());
        assertEquals(1, ketQua.soDiemDaLuu());

        // Kiểm tra trong kho điểm nền
        List<DiemGoiY> diemUser1 = diemGoiYRepository.findByTaiKhoanId(user1Id);
        assertEquals(1, diemUser1.size());
        assertEquals(tinId, diemUser1.getFirst().tinId());

        // User 2 không có điểm nền mới do tương tác cũ
        List<DiemGoiY> diemUser2 = diemGoiYRepository.findByTaiKhoanId(user2Id);
        assertTrue(diemUser2.isEmpty());
    }

    @Test
    @DisplayName("Kiểm quyền giữ lease ngay tại bước ghi - Khi lease hết hạn và tiến trình khác tiếp quản, tiến trình cũ bị chặn ghi đè điểm")
    void testKiemTraQuyenGiuLeaseKhiGhi_HaiTienTrinh() {
        MutableClock clock = new MutableClock(now, ZoneOffset.UTC);

        UUID user1Id = UUID.randomUUID();
        UUID tin1Id = UUID.randomUUID();

        kiemTraTinAdapter.mockThemTin(new ThongTinTinGoiY(
                tin1Id, UUID.randomUUID(), "Căn hộ Q1", "Mô tả", "ban", "can_ho",
                new BigDecimal("2000000000"), "vnd_tong", new BigDecimal("2000000000"),
                BigDecimal.ZERO, new BigDecimal("50"), "Địa chỉ", "Quan 1",
                ViTriToaDo.TOA_DO_MAC_DINH_TPHCM, now, null, "da_duyet", "hoat_dong", false
        ));

        // Giả lập lease của instance 1 hết hạn và instance 2 tiếp quản ngay trước khi instance 1 ghi điểm
        InMemoryLichSuXemRepository spyLichSu = new InMemoryLichSuXemRepository() {
            @Override
            public List<LichSuXem> findByTaiKhoanId(UUID taiKhoanId) {
                clock.advance(Duration.ofMinutes(3));
                leaseRepository.acquireOrRenewLease(
                        JobTinhDiemGoiYNenService.TEN_JOB,
                        "instance-pod-02",
                        Duration.ofMinutes(2),
                        clock.instant()
                );
                return super.findByTaiKhoanId(taiKhoanId);
            }
        };
        spyLichSu.save(new LichSuXem(UUID.randomUUID(), user1Id, tin1Id, now.minus(1, ChronoUnit.MINUTES)));

        JobTinhDiemGoiYNenService instance1 = new JobTinhDiemGoiYNenService(
                leaseRepository, spyLichSu, diemGoiYRepository, kiemTraTinAdapter,
                thuatToanTinhDiem, clock, "instance-pod-01"
        );

        JobTinhDiemGoiYNenService instance2 = new JobTinhDiemGoiYNenService(
                leaseRepository, lichSuXemRepository, diemGoiYRepository, kiemTraTinAdapter,
                thuatToanTinhDiem, clock, "instance-pod-02"
        );

        // Instance 1 bắt đầu chạy
        var ketQua1 = instance1.chayJobTinhDiemNen(Duration.ofMinutes(5));

        // Instance 1 phải bị từ chối tại bước ghi vì mất quyền giữ lease
        assertFalse(ketQua1.thanhCong(), "Instance 1 phải thất bại vì mất quyền giữ lease trước khi ghi");
        assertEquals("Mất quyền giữ lease trong quá trình ghi điểm", ketQua1.thongDiep());
        // Điểm của instance 1 không được lưu
        assertTrue(diemGoiYRepository.findByTaiKhoanId(user1Id).isEmpty(), "Điểm không được ghi đè bởi tiến trình cũ đã mất lease");

        // Instance 2 (tiến trình đang nắm lease hợp lệ) chạy tính điểm và ghi thành công
        lichSuXemRepository.save(new LichSuXem(UUID.randomUUID(), user1Id, tin1Id, now.minus(1, ChronoUnit.MINUTES)));
        var ketQua2 = instance2.chayJobTinhDiemNen(Duration.ofMinutes(5));
        assertTrue(ketQua2.thanhCong(), "Instance 2 nắm lease hợp lệ phải tính và ghi thành công");
        assertEquals(1, diemGoiYRepository.findByTaiKhoanId(user1Id).size(), "Điểm phải được ghi bởi tiến trình mới nắm lease");
    }

    @Test
    @DisplayName("Lưu mốc xử lý thành công - Tiếp tục từ mốc đó để không bỏ sót tương tác phát sinh trong lúc job chạy")
    void testLuuMocXuLyThanhCongVaTiepTucTuMocDo() {
        MutableClock clock = new MutableClock(now, ZoneOffset.UTC);

        JobTinhDiemGoiYNenService jobService = new JobTinhDiemGoiYNenService(
                leaseRepository, lichSuXemRepository, diemGoiYRepository, kiemTraTinAdapter,
                thuatToanTinhDiem, clock, "worker-node-1"
        );

        UUID user1Id = UUID.randomUUID();
        UUID user2Id = UUID.randomUUID();
        UUID tinId = UUID.randomUUID();

        kiemTraTinAdapter.mockThemTin(new ThongTinTinGoiY(
                tinId, UUID.randomUUID(), "Căn hộ Q1", "Mô tả", "ban", "can_ho",
                new BigDecimal("2000000000"), "vnd_tong", new BigDecimal("2000000000"),
                BigDecimal.ZERO, new BigDecimal("50"), "Địa chỉ", "Quan 1",
                ViTriToaDo.TOA_DO_MAC_DINH_TPHCM, now, null, "da_duyet", "hoat_dong", false
        ));

        // Lượt 1: T0 = now (10:00:00). User 1 có tương tác lúc 09:58:00
        lichSuXemRepository.save(new LichSuXem(UUID.randomUUID(), user1Id, tinId, now.minus(2, ChronoUnit.MINUTES)));

        var ketQua1 = jobService.chayJobTinhDiemNen(Duration.ofMinutes(5));
        assertTrue(ketQua1.thanhCong());
        assertEquals(1, ketQua1.soUserDaTinh());
        assertEquals(Optional.of(now), jobService.getMocXuLyThanhCongCuoi(), "Mốc xử lý cuối phải được lưu là T0");

        // Trong lúc job chạy xong hoặc ngay sau T0: User 2 có tương tác lúc T0 + 15 giây (10:00:15)
        Instant thoiDiemTuongTacUser2 = now.plus(15, ChronoUnit.SECONDS);
        lichSuXemRepository.save(new LichSuXem(UUID.randomUUID(), user2Id, tinId, thoiDiemTuongTacUser2));

        // Lịch chạy fixedDelay 5 phút sau khi lượt 1 kết thúc -> T_next = T0 + 5 phút 30 giây (10:05:30)
        // Nếu chỉ quét lùi 5 phút (10:05:30 - 5 phút = 10:00:30), tương tác lúc 10:00:15 sẽ bị BỎ SÓT!
        // Nhưng do lưu mốc thành công cuối (10:00:00), lượt 2 quét từ 10:00:00 đến 10:05:30!
        clock.advance(Duration.ofSeconds(330)); // 5 phút 30 giây

        var ketQua2 = jobService.chayJobTinhDiemNen(Duration.ofMinutes(5));
        assertTrue(ketQua2.thanhCong());
        assertEquals(1, ketQua2.soUserDaTinh(), "User 2 tương tác lúc 10:00:15 phải được bắt và tính điểm");
        assertEquals(Optional.of(clock.instant()), jobService.getMocXuLyThanhCongCuoi(), "Mốc xử lý cuối được cập nhật lên T_next");

        // Kiểm tra User 2 có điểm
        List<DiemGoiY> diemUser2 = diemGoiYRepository.findByTaiKhoanId(user2Id);
        assertEquals(1, diemUser2.size());
        assertEquals(tinId, diemUser2.getFirst().tinId());
    }

    static class MutableClock extends Clock {
        private Instant currentInstant;
        private final ZoneId zone;

        public MutableClock(Instant initialInstant, ZoneId zone) {
            this.currentInstant = initialInstant;
            this.zone = zone;
        }

        public void advance(Duration duration) {
            this.currentInstant = this.currentInstant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(currentInstant, zone);
        }

        @Override
        public Instant instant() {
            return currentInstant;
        }
    }
}
