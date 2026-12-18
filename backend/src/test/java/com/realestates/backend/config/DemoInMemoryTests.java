package com.realestates.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.realestates.backend.auth.application.AuthLoginService;
import com.realestates.backend.auth.domain.TrangThaiTaiKhoan;
import com.realestates.backend.auth.infrastructure.InMemoryTaiKhoanRepository;
import com.realestates.backend.detail.domain.ChiTietTinRepository;
import com.realestates.backend.listing.domain.DinhDangAnh;
import com.realestates.backend.listing.domain.DonViGiaTin;
import com.realestates.backend.listing.domain.LoaiBds;
import com.realestates.backend.listing.domain.LoaiGiaoDich;
import com.realestates.backend.listing.domain.NoiDungTinDauVao;
import com.realestates.backend.listing.domain.TinDangRepository;
import com.realestates.backend.listing.domain.TinDangRepository.DuLieuSuaTin;
import com.realestates.backend.listing.domain.TinDangRepository.DuLieuTaoTin;
import com.realestates.backend.listing.dto.TinGhiKetQua;
import com.realestates.backend.listing.infrastructure.InMemoryAnhTinRepository;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository;
import com.realestates.backend.search.domain.BoLocTimKiem;
import com.realestates.backend.search.domain.KieuGia;
import com.realestates.backend.search.domain.SapXepTin;
import com.realestates.backend.search.domain.TimKiemRepository;
import com.realestates.backend.search.domain.TimKiemRepository.DongTin;
import com.realestates.backend.wallet.application.QuanLyGoiDayTinApplicationService;
import com.realestates.backend.wallet.application.ViDienTuApplicationService;
import com.realestates.backend.wallet.domain.GoiDayTin;
import com.realestates.backend.wallet.dto.YeuCauMuaGoiRequest;
import com.realestates.backend.wallet.infrastructure.InMemoryGiaoDichViRepository;
import com.realestates.backend.wallet.infrastructure.InMemoryGoiDayTinRepository;
import com.realestates.backend.wallet.infrastructure.InMemoryViDienTuRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@ActiveProfiles("demo-inmemory")
@AutoConfigureMockMvc
class DemoInMemoryTests {

    @Autowired InMemoryTaiKhoanRepository taiKhoan;
    @Autowired InMemoryTinDangRepository tinDang;
    @Autowired InMemoryAnhTinRepository anhTin;
    @Autowired TimKiemRepository timKiem;
    @Autowired ChiTietTinRepository chiTiet;

    private static BoLocTimKiem boLoc(KieuGia cheDo, BigDecimal min, BigDecimal max, int kichThuoc) {
        return new BoLocTimKiem(null, null, null, null, cheDo, min, max, null, null,
                null, null, null, null, SapXepTin.MAC_DINH, 0, kichThuoc);
    }

    private static final BoLocTimKiem TAT_CA = boLoc(KieuGia.TONG, null, null, 20);

    @Test
    @DirtiesContext
    void suaTinAnNgayCaPhienBanCuDenKhiDuyetLai(@Autowired MockMvc mvc) throws Exception {
        var id = timKiem.timKiem(TAT_CA, 5).tuNhien().getFirst().tinId();
        var tin = tinDang.timTinTheoId(id).orElseThrow();
        var cu = tinDang.docPhienBan(tin.phienBanDaDuyetId()).orElseThrow();
        assertThat(chiTiet.docChiTiet(id).orElseThrow().phienBanId()).isEqualTo(cu.id());

        var noiDung = new NoiDungTinDauVao("Bán đất có sổ", "Đất mặt tiền", LoaiGiaoDich.BAN, LoaiBds.DAT,
                new BigDecimal("20000000"), DonViGiaTin.VND_M2, new BigDecimal("50.5"),
                "12 Nguyễn Trãi", "Hà Nội", "21.003200", "105.724400");
        var moi = tinDang.suaTinTrongTransaction(new DuLieuSuaTin(id, tin.chuId(), cu.id(), tin.phienBanCapNhat(),
                noiDung, cu.anhIds(), "dat_so_bo", Instant.now(), "sua", "hash-sua"));
        assertThat(tinDang.timTinTheoId(id).orElseThrow().phienBanDaDuyetId()).isEqualTo(cu.id());
        assertThat(timKiem.timKiem(TAT_CA, 5).tuNhien()).extracting(DongTin::tinId).doesNotContain(id);
        assertThat(chiTiet.docChiTiet(id)).isEmpty();
        mvc.perform(get("/api/listings/{id}", id)).andExpect(status().isNotFound());

        tinDang.capNhatQuyetDinhKiemDuyet(id, moi.phienBanHienTaiId(), moi.phienBanCapNhat(),
                taiKhoan.findByEmail("kdv@se347.local").orElseThrow().getId(), true, null, Instant.now(), "duyet", "hash-duyet");
        assertThat(chiTiet.docChiTiet(id).orElseThrow().phienBanId()).isEqualTo(moi.phienBanHienTaiId());
        mvc.perform(get("/api/listings/{id}", id)).andExpect(status().isOk());
        var tong = new BigDecimal("1010000000");
        var ketQua = timKiem.timKiem(boLoc(KieuGia.TONG, tong, tong, 20), 5);
        assertThat(ketQua.tuNhien()).extracting(DongTin::phienBanId).containsExactly(moi.phienBanHienTaiId());
    }

    @Test
    @DirtiesContext
    void khongCongKhaiTinKhiChuBiKhoaHoacKhongTonTai() {
        var id = timKiem.timKiem(TAT_CA, 5).tuNhien().getFirst().tinId();
        var chu = taiKhoan.findById(tinDang.timTinTheoId(id).orElseThrow().chuId()).orElseThrow();
        taiKhoan.save(chu.capNhatTrangThai(TrangThaiTaiKhoan.BI_KHOA, Instant.now()));
        assertThat(timKiem.timKiem(TAT_CA, 5).tuNhien()).extracting(DongTin::tinId).doesNotContain(id);
        assertThat(chiTiet.docChiTiet(id)).isEmpty();

        taiKhoan.clear();
        assertThat(timKiem.timKiem(TAT_CA, 5).tuNhien()).isEmpty();
        assertThat(chiTiet.docChiTiet(id)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "TONG, 3250000000, , 2",
            "TONG, , 3250000000, 2",
            "TONG, 3250000000, 3250000000, 1",
            // 28.000.000 / 240 = 116666,666… nằm dưới giá hiển thị 116666,67.
            "M2, 116666.67, , 2",
            "M2, , 116666.66, 0",
            "M2, , 116666.67, 1",
            // 3.250.000.000 / 68,5 lớn hơn cận trên dù làm tròn ra đúng cận.
            "M2, , 47445255.47, 1"
    })
    void locGiaKhongLamTron(KieuGia cheDo, BigDecimal min, BigDecimal max, int soTin) {
        var ketQua = timKiem.timKiem(boLoc(cheDo, min, max, 20), 5);
        assertThat(ketQua.tongSoTuNhien()).isEqualTo(soTin);
        assertThat(ketQua.tuNhien()).hasSize(soTin);
    }

    @ParameterizedTest
    @CsvSource({"user@se347.local, 500000", "user2@se347.local, 300000"})
    void viMauCoButToanKhopSoDu(String email, BigDecimal soDu, @Autowired InMemoryViDienTuRepository viRepo,
            @Autowired InMemoryGiaoDichViRepository giaoDich, @Autowired ViDienTuApplicationService dichVuVi) {
        var vi = viRepo.findByTaiKhoanId(taiKhoan.findByEmail(email).orElseThrow().getId()).orElseThrow();
        assertThat(vi.soDuVnd()).isEqualByComparingTo(soDu);
        assertThat(giaoDich.findByViId(vi.id())).isNotEmpty();
        assertThat(dichVuVi.kiemToanNhatQuanSoDu(vi.id())).isTrue();
    }

    @Test
    @DirtiesContext
    void loaiMoiTinTaiTroTruocKhiDemVaPhanTrang(@Autowired AuthLoginService dangNhap,
            @Autowired QuanLyGoiDayTinApplicationService goi) {
        var cookie = dangNhap.dangNhap(Map.of("email", "user@se347.local", "matKhau", "Demo@123456"),
                "127.0.0.1", null).rawSessionCookie();
        var tin = timKiem.timKiem(TAT_CA, 5).tuNhien();
        assertThat(tin).hasSize(3);
        var mua = tin.subList(0, 2);
        for (var dong : mua) {
            var yeuCau = new YeuCauMuaGoiRequest("GOI_7_NGAY", dong.tinId().toString(), false);
            assertThat(goi.muaGoi(cookie, dong.tinId(), yeuCau).thanhCong()).isTrue();
        }

        for (int gioiHan : new int[]{2, 1, 0}) {
            var ketQua = timKiem.timKiem(boLoc(KieuGia.TONG, null, null, 1), gioiHan);
            assertThat(ketQua.tongSoTuNhien()).isOne();
            assertThat(ketQua.tuNhien()).containsExactly(tin.getLast());
            assertThat(ketQua.taiTro()).hasSize(gioiHan).isSubsetOf(mua).doesNotHaveDuplicates();
        }
    }

    @Test
    void locKhuVucBoQuaDauCauVaCachViet(@Autowired MockMvc mvc) throws Exception {
        String grandParkId = timGrandParkId();
        for (String khuVuc : List.of("TP. Thủ Đức, TP. Hồ Chí Minh", "Thu Duc")) {
            mvc.perform(get("/api/listings").param("khuVuc", khuVuc))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tuNhien.tongSo").value(1))
                    .andExpect(jsonPath("$.tuNhien.noiDung.length()").value(1))
                    .andExpect(jsonPath("$.tuNhien.noiDung[0].id").value(grandParkId));
        }
    }

    @Test
    void locTuKhoaKhopNguyenTuKhongKhopChuoiCon(@Autowired MockMvc mvc) throws Exception {
        String grandParkId = timGrandParkId();
        mvc.perform(get("/api/listings").param("tuKhoa", "par"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tuNhien.tongSo").value(0))
                .andExpect(jsonPath("$.tuNhien.noiDung.length()").value(0));

        for (String tuKhoa : List.of("park", "grand park")) {
            mvc.perform(get("/api/listings").param("tuKhoa", tuKhoa))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tuNhien.tongSo").value(1))
                    .andExpect(jsonPath("$.tuNhien.noiDung.length()").value(1))
                    .andExpect(jsonPath("$.tuNhien.noiDung[0].id").value(grandParkId));
        }
    }

    @Test
    @DirtiesContext
    void sapXepMacDinhUuTienDoKhopTuKhoaTruocPhanTrang(@Autowired MockMvc mvc) throws Exception {
        UUID chuId = taiKhoan.findByEmail("user2@se347.local").orElseThrow().getId();
        Instant now = Instant.now();
        String tuKhoaRieng = "kimcuongxephang";

        UUID tinCuKhopTieuDe = taoTinDaDuyet(
                chuId,
                "Căn hộ " + tuKhoaRieng + " mặt tiền thoáng mát",
                "Mô tả trung tính không chứa từ khóa thử nghiệm",
                now.minusSeconds(600),
                "test-rank-title"
        );
        UUID tinMoiKhopMoTa = taoTinDaDuyet(
                chuId,
                "Nhà phố trung tâm Quận 1",
                "Thông tin chi tiết có nhắc " + tuKhoaRieng + " ở phần mô tả",
                now.minusSeconds(60),
                "test-rank-desc"
        );

        mvc.perform(get("/api/listings")
                        .param("tuKhoa", tuKhoaRieng)
                        .param("kichThuoc", "1")
                        .param("sapXep", "mac_dinh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tuNhien.tongSo").value(2))
                .andExpect(jsonPath("$.tuNhien.noiDung.length()").value(1))
                .andExpect(jsonPath("$.tuNhien.noiDung[0].id").value(tinCuKhopTieuDe.toString()));

        mvc.perform(get("/api/listings")
                        .param("tuKhoa", tuKhoaRieng)
                        .param("kichThuoc", "1")
                        .param("sapXep", "moi_nhat"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tuNhien.tongSo").value(2))
                .andExpect(jsonPath("$.tuNhien.noiDung.length()").value(1))
                .andExpect(jsonPath("$.tuNhien.noiDung[0].id").value(tinMoiKhopMoTa.toString()));
    }

    @Test
    @DirtiesContext
    void goiDayTinTamDungKhiChoDuyetVaChayTiepKhiDuocDuyet(@Autowired InMemoryGoiDayTinRepository goiRepo) {
        var chuId = taiKhoan.findByEmail("user@se347.local").orElseThrow().getId();
        var kdvId = taiKhoan.findByEmail("kdv@se347.local").orElseThrow().getId();
        var t0 = Instant.parse("2027-01-01T00:00:00Z");
        var tinId = taoTinDaDuyet(chuId, "Căn hộ thử gói", "Mô tả", t0, "goi");
        var conLai = Duration.ofSeconds(432_000);
        var goi = goiRepo.save(GoiDayTin.taoMoiDangHoatDong(tinId, conLai, t0));

        var lanMot = suaTin(tinId, chuId, t0, "sua-1");
        assertThat(goiRepo.findById(goi.id()).orElseThrow())
                .isEqualTo(new GoiDayTin(goi.id(), tinId, "tam_dung_cho_duyet", conLai, null));

        tinDang.capNhatQuyetDinhKiemDuyet(tinId, lanMot.phienBanHienTaiId(), lanMot.phienBanCapNhat(),
                kdvId, false, "Cần sửa địa chỉ", t0.plusSeconds(3600), "tu-choi", "hash-tu-choi");
        assertThat(goiRepo.findById(goi.id()).orElseThrow().thoiLuongConLai()).isEqualTo(conLai);

        var lanHai = suaTin(tinId, chuId, t0.plusSeconds(7200), "sua-2");
        var t = t0.plusSeconds(10_000);
        for (int i = 0; i < 2; i++) {
            tinDang.capNhatQuyetDinhKiemDuyet(tinId, lanHai.phienBanHienTaiId(), lanHai.phienBanCapNhat(),
                    kdvId, true, null, t.plusSeconds(i * 100), "duyet", "hash-duyet");
        }
        assertThat(goiRepo.findById(goi.id()).orElseThrow())
                .isEqualTo(new GoiDayTin(goi.id(), tinId, "dang_hoat_dong", Duration.ZERO, t.plus(conLai)));
        assertThat(goiRepo.laySuKienGoiTheoGoiId(goi.id()))
                .extracting(InMemoryGoiDayTinRepository.SuKienGoiLuuTru::loai)
                .containsExactly("tam_dung", "chay_tiep");
    }

    @Test
    @DirtiesContext
    void chuTinThayDungLyDoTheoTrangThai() {
        var chuId = taiKhoan.findByEmail("user2@se347.local").orElseThrow().getId();
        var kdvId = taiKhoan.findByEmail("kdv@se347.local").orElseThrow().getId();
        var tinId = taoTinDaDuyet(chuId, "Căn hộ thử lý do", "Mô tả", Instant.now(), "lydo");
        var sua = suaTin(tinId, chuId, Instant.now(), "sua-1");
        tinDang.capNhatQuyetDinhKiemDuyet(tinId, sua.phienBanHienTaiId(), sua.phienBanCapNhat(),
                kdvId, false, "Cần sửa địa chỉ", Instant.now(), "tu-choi", "hash-tu-choi");

        assertThat(tinDang.docTinCuaChuTheoId(chuId, tinId).orElseThrow())
                .satisfies(tin -> {
                    assertThat(tin.lyDoTuChoi()).isEqualTo("Cần sửa địa chỉ");
                    assertThat(tin.lyDoNgungHienThi()).isNull();
                });
        assertThat(tinDang.docDanhSachTinCuaChu(chuId))
                .filteredOn(tin -> tin.tinId().equals(tinId))
                .extracting(TinDangRepository.DuLieuTinCuaToi::lyDoTuChoi)
                .containsExactly("Cần sửa địa chỉ");

        suaTin(tinId, chuId, Instant.now(), "sua-2");
        assertThat(tinDang.docTinCuaChuTheoId(chuId, tinId).orElseThrow())
                .satisfies(tin -> {
                    assertThat(tin.lyDoTuChoi()).isNull();
                    assertThat(tin.lyDoNgungHienThi()).isNull();
                });

        tinDang.goTinDoViPham(tinId, "Tin vi phạm");
        assertThat(tinDang.docTinCuaChuTheoId(chuId, tinId).orElseThrow())
                .satisfies(tin -> {
                    assertThat(tin.lyDoTuChoi()).isNull();
                    assertThat(tin.lyDoNgungHienThi()).isEqualTo("Tin vi phạm");
                });
    }

    @Test
    @DirtiesContext
    void tinTaiTroDuocChonNgauNhien(@Autowired InMemoryGoiDayTinRepository goiRepo) {
        var chuId = taiKhoan.findByEmail("user@se347.local").orElseThrow().getId();
        var coGoi = new HashSet<String>();
        for (int i = 0; i < 10; i++) {
            var tinId = taoTinDaDuyet(chuId, "Tài trợ ngẫu nhiên", "Mô tả", Instant.now(), "tt-" + i);
            goiRepo.save(GoiDayTin.taoMoiDangHoatDong(tinId, Duration.ofDays(7), Instant.now()));
            coGoi.add(tinId.toString());
        }

        var soLan = new HashMap<String, Integer>();
        for (int i = 0; i < 300; i++) {
            var taiTro = timKiem.timKiem(TAT_CA, 5).taiTro();
            assertThat(taiTro).hasSize(5).extracting(dong -> dong.tinId()).doesNotHaveDuplicates();
            taiTro.forEach(dong -> soLan.merge(dong.tinId().toString(), 1, Integer::sum));
        }
        assertThat(soLan.keySet()).isEqualTo(coGoi);
        assertThat(Collections.max(soLan.values())).isLessThanOrEqualTo(3 * Collections.min(soLan.values()));
    }

    private TinGhiKetQua suaTin(UUID tinId, UUID chuId, Instant thoiDiem, String maYDinh) {
        var tin = tinDang.timTinTheoId(tinId).orElseThrow();
        var cu = tinDang.docPhienBan(tin.phienBanHienTaiId()).orElseThrow();
        return tinDang.suaTinTrongTransaction(new DuLieuSuaTin(tinId, chuId, cu.id(), tin.phienBanCapNhat(),
                cu.noiDung(), cu.anhIds(), "dat_so_bo", thoiDiem, maYDinh, "hash-" + maYDinh));
    }

    private String timGrandParkId() {
        return timKiem.timKiem(TAT_CA, 5).tuNhien().stream()
                .filter(dong -> dong.tieuDe().contains("Grand Park"))
                .findFirst()
                .orElseThrow()
                .tinId()
                .toString();
    }

    private UUID taoTinDaDuyet(UUID chuId, String tieuDe, String moTa, Instant thoiDiem, String maYDinh) {
        UUID anhId = UUID.randomUUID();
        anhTin.luuAnhTam(anhId, chuId, "listings/" + anhId + "/goc.png",
                "listings/" + anhId + "/hien-thi.png", DinhDangAnh.PNG, 64);
        LocalDate thangVn = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).withDayOfMonth(1);
        tinDang.datHanMucThangChoTest(chuId, thangVn, 0);
        var created = tinDang.taoTinMoiTrongTransaction(new DuLieuTaoTin(
                chuId,
                new NoiDungTinDauVao(
                        tieuDe,
                        moTa,
                        LoaiGiaoDich.BAN,
                        LoaiBds.CAN_HO,
                        new BigDecimal("2500000000"),
                        DonViGiaTin.VND_TONG,
                        new BigDecimal("60.0"),
                        "10 Lê Lợi, Phường Bến Nghé",
                        "Quận 1, TP. Hồ Chí Minh",
                        "10.775600",
                        "106.701900"
                ),
                List.of(anhId),
                "dat_so_bo",
                thangVn,
                thoiDiem,
                maYDinh,
                "hash-" + maYDinh,
                "{\"nguon\":\"test\"}"
        ));
        tinDang.datTrangThaiTinChoTest(created.tinId(), TinDangRepository.TRANG_THAI_DA_DUYET,
                created.phienBanHienTaiId());
        return created.tinId();
    }
}
