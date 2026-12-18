package com.realestates.backend.detail.infrastructure;

import com.realestates.backend.auth.domain.TaiKhoan;
import com.realestates.backend.auth.domain.TrangThaiTaiKhoan;
import com.realestates.backend.auth.infrastructure.InMemoryTaiKhoanRepository;
import com.realestates.backend.detail.domain.ChiTietTinRepository;
import com.realestates.backend.listing.domain.NoiDungTinDauVao;
import com.realestates.backend.listing.domain.TinDangRepository;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository.PhienBanLuuTru;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository.TinLuuTru;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/**
 * Hiện thực chi tiết tin công khai in-memory đọc phiên bản đã duyệt từ InMemoryTinDangRepository.
 */
@Repository
@ConditionalOnProperty(name = "app.repository.type", havingValue = "in-memory", matchIfMissing = true)
public class InMemoryChiTietTinRepository implements ChiTietTinRepository {

    private final InMemoryTinDangRepository tinDangRepository;
    private final InMemoryTaiKhoanRepository taiKhoanRepository;

    public InMemoryChiTietTinRepository() {
        this((InMemoryTinDangRepository) null, null);
    }

    @Autowired
    public InMemoryChiTietTinRepository(
            ObjectProvider<InMemoryTinDangRepository> tinDangProvider,
            ObjectProvider<InMemoryTaiKhoanRepository> taiKhoanProvider
    ) {
        this(
                tinDangProvider != null ? tinDangProvider.getIfAvailable() : null,
                taiKhoanProvider != null ? taiKhoanProvider.getIfAvailable() : null
        );
    }

    public InMemoryChiTietTinRepository(
            InMemoryTinDangRepository tinDangRepository,
            InMemoryTaiKhoanRepository taiKhoanRepository
    ) {
        this.tinDangRepository = tinDangRepository;
        this.taiKhoanRepository = taiKhoanRepository;
    }

    @Override
    public Optional<DongChiTiet> docChiTiet(UUID tinId) {
        if (tinDangRepository == null || tinId == null) {
            return Optional.empty();
        }
        Optional<TinLuuTru> tinOpt = tinDangRepository.timTinTheoId(tinId);
        if (tinOpt.isEmpty()) {
            return Optional.empty();
        }
        TinLuuTru tin = tinOpt.get();
        if (tin.phienBanDaDuyetId() == null) {
            return Optional.empty();
        }
        String tt = tin.trangThai();
        if (TinDangRepository.TRANG_THAI_DA_XOA.equals(tt)
                || "bi_go_vi_pham".equals(tt)
                || TinDangRepository.TRANG_THAI_BI_TU_CHOI.equals(tt)) {
            return Optional.empty();
        }
        Optional<TaiKhoan> chuOpt = taiKhoanRepository != null
                ? taiKhoanRepository.findById(tin.chuId())
                : Optional.empty();
        if (chuOpt.isPresent() && chuOpt.get().getTrangThai() != TrangThaiTaiKhoan.HOAT_DONG) {
            return Optional.empty();
        }
        Optional<PhienBanLuuTru> pbOpt = tinDangRepository.docPhienBan(tin.phienBanDaDuyetId());
        if (pbOpt.isEmpty()) {
            return Optional.empty();
        }
        PhienBanLuuTru pb = pbOpt.get();
        NoiDungTinDauVao nd = pb.noiDung();
        List<AnhChiTiet> anh = new ArrayList<>();
        if (pb.anhIds() != null) {
            for (int i = 0; i < pb.anhIds().size(); i++) {
                anh.add(new AnhChiTiet(pb.anhIds().get(i), i + 1));
            }
        }
        String hoTen = chuOpt.map(TaiKhoan::getHoTen).orElse("Chủ tin demo");
        String soDienThoai = chuOpt.map(TaiKhoan::getSoDienThoai).orElse(null);

        return Optional.of(new DongChiTiet(
                tin.id(),
                tin.ngayDang(),
                pb.id(),
                pb.soPhienBan(),
                nd.tieuDe(),
                nd.moTa(),
                nd.loaiGiaoDich().getGiaTri(),
                nd.loaiBds().getGiaTri(),
                nd.giaGoc(),
                nd.donViGia().getGiaTri(),
                nd.dienTichM2(),
                nd.diaChi(),
                nd.khuVuc(),
                parseDecimal(nd.viDo()),
                parseDecimal(nd.kinhDo()),
                pb.taoLuc(),
                hoTen,
                soDienThoai,
                anh
        ));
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
}
