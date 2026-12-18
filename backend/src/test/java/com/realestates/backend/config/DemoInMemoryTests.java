package com.realestates.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.realestates.backend.auth.application.AuthLoginService;
import com.realestates.backend.auth.domain.TrangThaiTaiKhoan;
import com.realestates.backend.auth.infrastructure.InMemoryTaiKhoanRepository;
import com.realestates.backend.detail.domain.ChiTietTinRepository;
import com.realestates.backend.listing.domain.DonViGiaTin;
import com.realestates.backend.listing.domain.LoaiBds;
import com.realestates.backend.listing.domain.LoaiGiaoDich;
import com.realestates.backend.listing.domain.NoiDungTinDauVao;
import com.realestates.backend.listing.domain.TinDangRepository.DuLieuSuaTin;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository;
import com.realestates.backend.search.domain.BoLocTimKiem;
import com.realestates.backend.search.domain.KieuGia;
import com.realestates.backend.search.domain.SapXepTin;
import com.realestates.backend.search.domain.TimKiemRepository;
import com.realestates.backend.search.domain.TimKiemRepository.DongTin;
import com.realestates.backend.wallet.application.QuanLyGoiDayTinApplicationService;
import com.realestates.backend.wallet.application.ViDienTuApplicationService;
import com.realestates.backend.wallet.dto.YeuCauMuaGoiRequest;
import com.realestates.backend.wallet.infrastructure.InMemoryGiaoDichViRepository;
import com.realestates.backend.wallet.infrastructure.InMemoryViDienTuRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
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
}
