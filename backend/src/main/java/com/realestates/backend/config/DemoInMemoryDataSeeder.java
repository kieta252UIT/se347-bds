package com.realestates.backend.config;

import com.realestates.backend.auth.domain.TaiKhoan;
import com.realestates.backend.auth.domain.TrangThaiTaiKhoan;
import com.realestates.backend.auth.domain.VaiTroTaiKhoan;
import com.realestates.backend.auth.infrastructure.InMemorySupabaseAuthAdapter;
import com.realestates.backend.auth.infrastructure.InMemoryTaiKhoanRepository;
import com.realestates.backend.listing.domain.DinhDangAnh;
import com.realestates.backend.listing.domain.DonViGiaTin;
import com.realestates.backend.listing.domain.LoaiBds;
import com.realestates.backend.listing.domain.LoaiGiaoDich;
import com.realestates.backend.listing.domain.NoiDungTinDauVao;
import com.realestates.backend.listing.domain.TinDangRepository;
import com.realestates.backend.listing.domain.TinDangRepository.DuLieuTaoTin;
import com.realestates.backend.listing.dto.TinGhiKetQua;
import com.realestates.backend.listing.infrastructure.InMemoryAnhStorageAdapter;
import com.realestates.backend.listing.infrastructure.InMemoryAnhTinRepository;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository;
import com.realestates.backend.wallet.application.ViDienTuApplicationService;
import com.realestates.backend.wallet.infrastructure.InMemoryViDienTuRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Khởi tạo dữ liệu mẫu sẵn có khi chạy cấu hình demo in-memory (SPRING_PROFILES_ACTIVE=demo-inmemory).
 */
@Component
@ConditionalOnProperty(name = "app.demo.seed-enabled", havingValue = "true")
public class DemoInMemoryDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoInMemoryDataSeeder.class);
    private static final String DEMO_PASSWORD = "Demo@123456";
    private static final byte[] SAMPLE_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    );

    private final InMemoryTaiKhoanRepository taiKhoanRepository;
    private final InMemorySupabaseAuthAdapter authAdapter;
    private final InMemoryViDienTuRepository viDienTuRepository;
    private final ViDienTuApplicationService viDienTuService;
    private final InMemoryAnhStorageAdapter anhStorageAdapter;
    private final InMemoryAnhTinRepository anhTinRepository;
    private final InMemoryTinDangRepository tinDangRepository;

    public DemoInMemoryDataSeeder(
            InMemoryTaiKhoanRepository taiKhoanRepository,
            InMemorySupabaseAuthAdapter authAdapter,
            InMemoryViDienTuRepository viDienTuRepository,
            ViDienTuApplicationService viDienTuService,
            InMemoryAnhStorageAdapter anhStorageAdapter,
            InMemoryAnhTinRepository anhTinRepository,
            InMemoryTinDangRepository tinDangRepository
    ) {
        this.taiKhoanRepository = taiKhoanRepository;
        this.authAdapter = authAdapter;
        this.viDienTuRepository = viDienTuRepository;
        this.viDienTuService = viDienTuService;
        this.anhStorageAdapter = anhStorageAdapter;
        this.anhTinRepository = anhTinRepository;
        this.tinDangRepository = tinDangRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!taiKhoanRepository.findAllForAdminListing().isEmpty()) {
            return;
        }
        Instant now = Instant.now();

        TaiKhoan admin = seedUser(
                UUID.fromString("11111111-1111-4111-a111-111111111101"),
                "admin@se347.local",
                "Quản Trị Viên Demo",
                "0901000001",
                VaiTroTaiKhoan.QUAN_TRI_VIEN,
                BigDecimal.ZERO,
                now
        );
        TaiKhoan kdv = seedUser(
                UUID.fromString("11111111-1111-4111-a111-111111111102"),
                "kdv@se347.local",
                "Kiểm Duyệt Viên Demo",
                "0901000002",
                VaiTroTaiKhoan.KIEM_DUYET_VIEN,
                BigDecimal.ZERO,
                now
        );
        TaiKhoan user1 = seedUser(
                UUID.fromString("11111111-1111-4111-a111-111111111103"),
                "user@se347.local",
                "Nguyễn Văn Demo",
                "0901000003",
                VaiTroTaiKhoan.NGUOI_DUNG,
                new BigDecimal("500000"),
                now
        );
        TaiKhoan user2 = seedUser(
                UUID.fromString("11111111-1111-4111-a111-111111111104"),
                "user2@se347.local",
                "Trần Thị Demo",
                "0901000004",
                VaiTroTaiKhoan.NGUOI_DUNG,
                new BigDecimal("300000"),
                now
        );

        LocalDate thangVn = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).withDayOfMonth(1);

        seedListing(
                user1,
                new NoiDungTinDauVao(
                        "Căn hộ 2PN Vinhomes Grand Park view công viên",
                        "Căn hộ đầy đủ nội thất, pháp lý sổ hồng sẵn sàng công chứng, tầng trung thoáng mát.",
                        LoaiGiaoDich.BAN,
                        LoaiBds.CAN_HO,
                        new BigDecimal("3250000000"),
                        DonViGiaTin.VND_TONG,
                        new BigDecimal("68.5"),
                        "88 Phước Thiện, Phường Long Thạnh Mỹ",
                        "TP. Thủ Đức, TP. Hồ Chí Minh",
                        "10.842100",
                        "106.828600"
                ),
                true,
                "demo-seed-1",
                thangVn,
                now.minusSeconds(7200)
        );

        seedListing(
                user1,
                new NoiDungTinDauVao(
                        "Nhà riêng hẻm xe hơi quận Phú Nhuận 1 trệt 2 lầu",
                        "Hẻm 5m thông thoáng, cách mặt tiền Phan Xích Long 150m, tiện ở hoặc làm văn phòng.",
                        LoaiGiaoDich.BAN,
                        LoaiBds.NHA_RIENG,
                        new BigDecimal("7900000000"),
                        DonViGiaTin.VND_TONG,
                        new BigDecimal("82.0"),
                        "45/12 Phan Xích Long, Phường 2",
                        "Quận Phú Nhuận, TP. Hồ Chí Minh",
                        "10.799800",
                        "106.688900"
                ),
                true,
                "demo-seed-2",
                thangVn,
                now.minusSeconds(3600)
        );

        seedListing(
                user1,
                new NoiDungTinDauVao(
                        "Cho thuê đất nền kho bãi mặt tiền Đại lộ Thăng Long",
                        "Khu đất vuông vức, đường container ra vào thuận tiện, hợp đồng dài hạn.",
                        LoaiGiaoDich.CHO_THUE,
                        LoaiBds.DAT,
                        new BigDecimal("28000000"),
                        DonViGiaTin.VND_THANG,
                        new BigDecimal("240.0"),
                        "Km12 Đại lộ Thăng Long, An Khánh",
                        "Huyện Hoài Đức, Hà Nội",
                        "21.003200",
                        "105.724400"
                ),
                true,
                "demo-seed-3",
                thangVn,
                now.minusSeconds(1800)
        );

        seedListing(
                user2,
                new NoiDungTinDauVao(
                        "Phòng trọ mới xây gần ĐH Quốc Gia TP.HCM có gác lửng",
                        "Giờ giấc tự do, khóa vân tay, chỗ để xe rộng rãi, an ninh 24/7.",
                        LoaiGiaoDich.CHO_THUE,
                        LoaiBds.PHONG_TRO,
                        new BigDecimal("3500000"),
                        DonViGiaTin.VND_THANG,
                        new BigDecimal("26.0"),
                        "12 Đường số 6, Phường Linh Trung",
                        "TP. Thủ Đức, TP. Hồ Chí Minh",
                        "10.870500",
                        "106.798200"
                ),
                false,
                "demo-seed-4",
                thangVn,
                now.minusSeconds(600)
        );

        log.info(
                "[DEMO-SEED] Đã nạp 4 tài khoản mẫu (admin={}, kdv={}, user={}, user2={}) và 4 tin BĐS (3 đã duyệt, 1 chờ duyệt).",
                admin.getEmail(), kdv.getEmail(), user1.getEmail(), user2.getEmail()
        );
    }

    private TaiKhoan seedUser(
            UUID id,
            String email,
            String hoTen,
            String soDienThoai,
            VaiTroTaiKhoan vaiTro,
            BigDecimal initialBalance,
            Instant now
    ) {
        UUID supabaseId = UUID.nameUUIDFromBytes(("demo-supabase-" + email).getBytes());
        TaiKhoan account = TaiKhoan.khoiPhucTuLuuTru(
                id,
                supabaseId,
                email,
                hoTen,
                soDienThoai,
                vaiTro,
                TrangThaiTaiKhoan.HOAT_DONG,
                true,
                0L,
                "san_sang",
                null,
                now,
                now,
                now
        );
        taiKhoanRepository.save(account);
        authAdapter.seedVerifiedUser(supabaseId, email, DEMO_PASSWORD, hoTen, soDienThoai);
        viDienTuRepository.createIfAbsent(id);
        if (initialBalance.signum() > 0) {
            viDienTuService.khoiTaoSoDuThuNhatQuan(id, initialBalance, "Số dư ban đầu của ví demo");
        }
        return account;
    }

    private void seedListing(
            TaiKhoan owner,
            NoiDungTinDauVao noiDung,
            boolean approve,
            String seedKey,
            LocalDate thangVn,
            Instant thoiDiem
    ) {
        UUID imageId = UUID.randomUUID();
        String keyGoc = "listings/" + imageId + "/original.png";
        String keyHienThi = "listings/" + imageId + "/display.png";
        anhStorageAdapter.luu(keyGoc, SAMPLE_PNG, "image/png");
        anhStorageAdapter.luu(keyHienThi, SAMPLE_PNG, "image/png");
        anhTinRepository.luuAnhTam(
                imageId,
                owner.getId(),
                keyGoc,
                keyHienThi,
                DinhDangAnh.PNG,
                SAMPLE_PNG.length
        );

        TinGhiKetQua created = tinDangRepository.taoTinMoiTrongTransaction(new DuLieuTaoTin(
                owner.getId(),
                noiDung,
                List.of(imageId),
                "dat_so_bo",
                thangVn,
                thoiDiem,
                seedKey,
                "sha256-" + seedKey,
                "{\"nguon\":\"demo-seed\"}"
        ));
        if (approve) {
            tinDangRepository.datTrangThaiTinChoTest(
                    created.tinId(),
                    TinDangRepository.TRANG_THAI_DA_DUYET,
                    created.phienBanHienTaiId()
            );
        }
    }
}
