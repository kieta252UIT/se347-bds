package com.realestates.backend.search.infrastructure;

import com.realestates.backend.auth.domain.TaiKhoan;
import com.realestates.backend.auth.domain.TrangThaiTaiKhoan;
import com.realestates.backend.auth.infrastructure.InMemoryTaiKhoanRepository;
import com.realestates.backend.listing.domain.NoiDungTinDauVao;
import com.realestates.backend.listing.domain.TinDangRepository;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository.PhienBanLuuTru;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository.TinLuuTru;
import com.realestates.backend.search.domain.BoLocTimKiem;
import com.realestates.backend.search.domain.TimKiemRepository;
import com.realestates.backend.wallet.domain.GoiDayTin;
import com.realestates.backend.wallet.infrastructure.InMemoryGoiDayTinRepository;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/**
 * Hiện thực tìm kiếm in-memory đọc từ InMemoryTinDangRepository (phục vụ chạy thử / demo không cần PostgreSQL).
 */
@Repository
@ConditionalOnProperty(name = "app.repository.type", havingValue = "in-memory", matchIfMissing = true)
public class InMemoryTimKiemRepository implements TimKiemRepository {

    private final InMemoryTinDangRepository tinDangRepository;
    private final InMemoryTaiKhoanRepository taiKhoanRepository;
    private final InMemoryGoiDayTinRepository goiDayTinRepository;

    public InMemoryTimKiemRepository() {
        this((InMemoryTinDangRepository) null, null, null);
    }

    @Autowired
    public InMemoryTimKiemRepository(
            ObjectProvider<InMemoryTinDangRepository> tinDangProvider,
            ObjectProvider<InMemoryTaiKhoanRepository> taiKhoanProvider,
            ObjectProvider<InMemoryGoiDayTinRepository> goiDayTinProvider
    ) {
        this(
                tinDangProvider != null ? tinDangProvider.getIfAvailable() : null,
                taiKhoanProvider != null ? taiKhoanProvider.getIfAvailable() : null,
                goiDayTinProvider != null ? goiDayTinProvider.getIfAvailable() : null
        );
    }

    public InMemoryTimKiemRepository(
            InMemoryTinDangRepository tinDangRepository,
            InMemoryTaiKhoanRepository taiKhoanRepository,
            InMemoryGoiDayTinRepository goiDayTinRepository
    ) {
        this.tinDangRepository = tinDangRepository;
        this.taiKhoanRepository = taiKhoanRepository;
        this.goiDayTinRepository = goiDayTinRepository;
    }

    @Override
    public KetQua timKiem(BoLocTimKiem boLoc, int soTaiTroToiDa) {
        Instant now = Instant.now();
        if (tinDangRepository == null) {
            return new KetQua(List.of(), 0, List.of(), now);
        }

        List<TinLuuTru> allListings = tinDangRepository.docTatCaTin();
        List<DongTin> matched = new ArrayList<>();
        List<DongTin> sponsored = new ArrayList<>();

        for (TinLuuTru tin : allListings) {
            if (!laTinCongKhai(tin)) {
                continue;
            }
            if (!chuTinHoatDong(tin.chuId())) {
                continue;
            }
            Optional<PhienBanLuuTru> pbOpt = tinDangRepository.docPhienBan(tin.phienBanDaDuyetId());
            if (pbOpt.isEmpty()) {
                continue;
            }
            PhienBanLuuTru pb = pbOpt.get();
            NoiDungTinDauVao nd = pb.noiDung();
            if (!khopBoLoc(nd, boLoc)) {
                continue;
            }
            DongTin row = toDongTin(tin, pb);
            matched.add(row);
            if (soTaiTroToiDa > 0 && laTinTaiTro(tin.id(), now)) {
                sponsored.add(row);
            }
        }

        Comparator<DongTin> order = Comparator
                .comparing(DongTin::ngayDang, Comparator.reverseOrder())
                .thenComparing(DongTin::tinId);
        matched.sort(order);
        sponsored.sort(order);

        long tongSo = matched.size();
        int fromIndex = Math.min(boLoc.trang() * boLoc.kichThuoc(), matched.size());
        int toIndex = Math.min(fromIndex + boLoc.kichThuoc(), matched.size());
        List<DongTin> tuNhien = matched.subList(fromIndex, toIndex);
        List<DongTin> taiTro = soTaiTroToiDa > 0
                ? sponsored.subList(0, Math.min(soTaiTroToiDa, sponsored.size()))
                : List.of();
        return new KetQua(tuNhien, tongSo, taiTro, now);
    }

    private boolean laTinCongKhai(TinLuuTru tin) {
        if (tin.phienBanDaDuyetId() == null) {
            return false;
        }
        String tt = tin.trangThai();
        return !TinDangRepository.TRANG_THAI_DA_XOA.equals(tt)
                && !"bi_go_vi_pham".equals(tt)
                && !TinDangRepository.TRANG_THAI_BI_TU_CHOI.equals(tt);
    }

    private boolean chuTinHoatDong(UUID chuId) {
        if (taiKhoanRepository == null) {
            return true;
        }
        return taiKhoanRepository.findById(chuId)
                .map(TaiKhoan::getTrangThai)
                .map(st -> st == TrangThaiTaiKhoan.HOAT_DONG)
                .orElse(true);
    }

    private boolean laTinTaiTro(UUID tinId, Instant now) {
        if (goiDayTinRepository == null) {
            return false;
        }
        Optional<GoiDayTin> goiOpt = goiDayTinRepository.findGoiChuaKetThuc(tinId);
        if (goiOpt.isEmpty()) {
            return false;
        }
        GoiDayTin goi = goiOpt.get();
        return ("dang_hoat_dong".equals(goi.trangThai()) || "dang_hieu_luc".equals(goi.trangThai()))
                && (goi.hetHanLuc() == null || goi.hetHanLuc().isAfter(now));
    }

    private static boolean khopBoLoc(NoiDungTinDauVao nd, BoLocTimKiem boLoc) {
        if (boLoc.loaiGiaoDich() != null && nd.loaiGiaoDich() != boLoc.loaiGiaoDich()) {
            return false;
        }
        if (boLoc.loaiBds() != null && nd.loaiBds() != boLoc.loaiBds()) {
            return false;
        }
        if (boLoc.khuVuc() != null && !boLoc.khuVuc().isBlank()) {
            String khuVucNorm = foldAscii(nd.khuVuc());
            if (!khuVucNorm.contains(foldAscii(boLoc.khuVuc()))) {
                return false;
            }
        }
        if (boLoc.coTuKhoa()) {
            String text = foldAscii(nd.tieuDe() + " " + nd.moTa() + " " + nd.diaChi() + " " + nd.khuVuc());
            for (String kw : boLoc.tuKhoa()) {
                if (!text.contains(foldAscii(kw))) {
                    return false;
                }
            }
        }
        if (boLoc.dienTichMin() != null && nd.dienTichM2().compareTo(boLoc.dienTichMin()) < 0) {
            return false;
        }
        if (boLoc.dienTichMax() != null && nd.dienTichM2().compareTo(boLoc.dienTichMax()) > 0) {
            return false;
        }
        if (boLoc.coVung()) {
            BigDecimal lat = parseDecimal(nd.viDo());
            BigDecimal lon = parseDecimal(nd.kinhDo());
            if (lat == null || lon == null
                    || lat.compareTo(boLoc.nam()) < 0
                    || lat.compareTo(boLoc.bac()) > 0
                    || lon.compareTo(boLoc.tay()) < 0
                    || lon.compareTo(boLoc.dong()) > 0) {
                return false;
            }
        }
        return true;
    }

    private static DongTin toDongTin(TinLuuTru tin, PhienBanLuuTru pb) {
        NoiDungTinDauVao nd = pb.noiDung();
        UUID anhDaiDienId = pb.anhIds() != null && !pb.anhIds().isEmpty() ? pb.anhIds().get(0) : null;
        Integer anhDaiDienThuTu = anhDaiDienId != null ? 1 : null;
        return new DongTin(
                tin.id(),
                pb.id(),
                nd.tieuDe(),
                nd.loaiGiaoDich().getGiaTri(),
                nd.loaiBds().getGiaTri(),
                nd.giaGoc(),
                nd.donViGia().getGiaTri(),
                nd.dienTichM2(),
                nd.khuVuc(),
                parseDecimal(nd.viDo()),
                parseDecimal(nd.kinhDo()),
                tin.ngayDang(),
                anhDaiDienId,
                anhDaiDienThuTu
        );
    }

    private static BigDecimal parseDecimal(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String foldAscii(String input) {
        if (input == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
        return decomposed.toLowerCase(Locale.ROOT).trim();
    }
}
