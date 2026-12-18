package com.realestates.backend.search.infrastructure;

import com.realestates.backend.auth.infrastructure.InMemoryTaiKhoanRepository;
import com.realestates.backend.listing.domain.NoiDungTinDauVao;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository.PhienBanLuuTru;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository.TinLuuTru;
import com.realestates.backend.search.domain.BoLocTimKiem;
import com.realestates.backend.search.domain.ChuanHoaTimKiem;
import com.realestates.backend.search.domain.QuyDoiGiaTimKiem;
import com.realestates.backend.search.domain.SapXepTin;
import com.realestates.backend.search.domain.TimKiemRepository;
import com.realestates.backend.wallet.domain.GoiDayTin;
import com.realestates.backend.wallet.infrastructure.InMemoryGoiDayTinRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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

        Set<String> tuKhoaChuan = boLoc.coTuKhoa() ? chuanHoaTuKhoa(boLoc.tuKhoa()) : Set.of();
        if (boLoc.coTuKhoa() && tuKhoaChuan.isEmpty()) {
            return new KetQua(List.of(), 0, List.of(), now);
        }

        List<TinLuuTru> allListings = tinDangRepository.docTatCaTin();
        List<DongTinXepHang> matched = new ArrayList<>();
        List<DongTin> sponsored = new ArrayList<>();

        for (TinLuuTru tin : allListings) {
            if (tin.chuTinCongKhai(taiKhoanRepository).isEmpty()) {
                continue;
            }
            Optional<PhienBanLuuTru> pbOpt = tinDangRepository.docPhienBan(tin.phienBanDaDuyetId());
            if (pbOpt.isEmpty()) {
                continue;
            }
            PhienBanLuuTru pb = pbOpt.get();
            NoiDungTinDauVao nd = pb.noiDung();
            if (!khopBoLocKhongTuKhoa(nd, boLoc)) {
                continue;
            }
            double hang = boLoc.coTuKhoa() ? tinhDiemKhop(nd, tuKhoaChuan) : 0.0;
            if (hang < 0) {
                continue;
            }
            DongTin row = toDongTin(tin, pb);
            if (laTinTaiTro(tin.id(), now)) {
                sponsored.add(row);
            } else {
                matched.add(new DongTinXepHang(row, hang));
            }
        }

        Comparator<DongTinXepHang> naturalOrder = (boLoc.sapXep() == SapXepTin.MAC_DINH && boLoc.coTuKhoa())
                ? Comparator.comparingDouble(DongTinXepHang::hang).reversed()
                        .thenComparing(d -> d.dong().ngayDang(), Comparator.reverseOrder())
                        .thenComparing(d -> d.dong().tinId())
                : Comparator.comparing((DongTinXepHang d) -> d.dong().ngayDang(), Comparator.reverseOrder())
                        .thenComparing(d -> d.dong().tinId());
        matched.sort(naturalOrder);

        Comparator<DongTin> sponsoredOrder = Comparator
                .comparing(DongTin::ngayDang, Comparator.reverseOrder())
                .thenComparing(DongTin::tinId);
        sponsored.sort(sponsoredOrder);

        long tongSo = matched.size();
        int fromIndex = Math.min(boLoc.trang() * boLoc.kichThuoc(), matched.size());
        int toIndex = Math.min(fromIndex + boLoc.kichThuoc(), matched.size());
        List<DongTin> tuNhien = matched.subList(fromIndex, toIndex).stream()
                .map(DongTinXepHang::dong)
                .toList();
        List<DongTin> taiTro = soTaiTroToiDa > 0
                ? sponsored.subList(0, Math.min(soTaiTroToiDa, sponsored.size()))
                : List.of();
        return new KetQua(tuNhien, tongSo, taiTro, now);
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
        return "dang_hoat_dong".equals(goi.trangThai())
                && goi.hetHanLuc() != null && goi.hetHanLuc().isAfter(now);
    }

    private static boolean khopBoLocKhongTuKhoa(NoiDungTinDauVao nd, BoLocTimKiem boLoc) {
        if (boLoc.loaiGiaoDich() != null && nd.loaiGiaoDich() != boLoc.loaiGiaoDich()) {
            return false;
        }
        if (boLoc.loaiBds() != null && nd.loaiBds() != boLoc.loaiBds()) {
            return false;
        }
        if (boLoc.khuVuc() != null && !boLoc.khuVuc().isBlank()) {
            String khuVucLoc = ChuanHoaTimKiem.chuanHoaKhuVuc(boLoc.khuVuc());
            if (!khuVucLoc.isEmpty()) {
                String khuVucTin = ChuanHoaTimKiem.chuanHoaKhuVuc(safe(nd.khuVuc()) + " " + safe(nd.diaChi()));
                if (!khuVucTin.contains(khuVucLoc)) {
                    return false;
                }
            }
        }
        if (boLoc.giaMin() != null || boLoc.giaMax() != null) {
            QuyDoiGiaTimKiem gia = QuyDoiGiaTimKiem.tu(
                    nd.donViGia().getGiaTri(), boLoc.cheDoGia(), nd.giaGoc(), nd.dienTichM2());
            if (boLoc.giaMin() != null && gia.tu().compareTo(boLoc.giaMin().multiply(gia.mau())) < 0) {
                return false;
            }
            if (boLoc.giaMax() != null && gia.tu().compareTo(boLoc.giaMax().multiply(gia.mau())) > 0) {
                return false;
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

    private static Set<String> chuanHoaTuKhoa(List<String> tuKhoa) {
        Set<String> ketQua = new LinkedHashSet<>();
        for (String kw : tuKhoa) {
            ketQua.addAll(ChuanHoaTimKiem.tachTu(ChuanHoaTimKiem.chuanHoaKhuVuc(safe(kw))));
        }
        return ketQua;
    }

    private static double tinhDiemKhop(NoiDungTinDauVao nd, Set<String> tuKhoaChuan) {
        if (tuKhoaChuan.isEmpty()) {
            return 0.0;
        }
        Set<String> tuTieuDe = tachTapTu(safe(nd.tieuDe()));
        Set<String> tuDiaDiem = tachTapTu(safe(nd.khuVuc()) + " " + safe(nd.diaChi()));
        Set<String> tuMoTa = tachTapTu(safe(nd.moTa()));

        double hang = 0.0;
        for (String tu : tuKhoaChuan) {
            boolean trongTieuDe = tuTieuDe.contains(tu);
            boolean trongDiaDiem = tuDiaDiem.contains(tu);
            boolean trongMoTa = tuMoTa.contains(tu);
            if (!trongTieuDe && !trongDiaDiem && !trongMoTa) {
                return -1.0;
            }
            // Trọng số khớp với vector_tim_kiem (A=tieu_de 1.0, B=khu_vuc+dia_chi 0.4, C=mo_ta 0.2).
            if (trongTieuDe) {
                hang += 1.0;
            }
            if (trongDiaDiem) {
                hang += 0.4;
            }
            if (trongMoTa) {
                hang += 0.2;
            }
        }
        return hang;
    }

    private static Set<String> tachTapTu(String raw) {
        return Set.copyOf(ChuanHoaTimKiem.tachTu(ChuanHoaTimKiem.chuanHoaKhuVuc(raw)));
    }

    private static String safe(String input) {
        return input == null ? "" : input;
    }

    private record DongTinXepHang(DongTin dong, double hang) {
    }
}
