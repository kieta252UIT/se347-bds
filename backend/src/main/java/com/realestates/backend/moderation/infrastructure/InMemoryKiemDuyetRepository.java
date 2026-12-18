package com.realestates.backend.moderation.infrastructure;

import com.realestates.backend.listing.domain.NoiDungTinDauVao;
import com.realestates.backend.listing.domain.TinDangRepository;
import com.realestates.backend.listing.domain.TinDangRepository.KetQuaYeuCauGhi;
import com.realestates.backend.listing.domain.TinDangRepository.LoaiLoiQuanLyTin;
import com.realestates.backend.listing.domain.TinDangRepository.LoiNghiepVuQuanLyTinException;
import com.realestates.backend.listing.dto.TinGhiKetQua;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository.PhienBanLuuTru;
import com.realestates.backend.listing.infrastructure.InMemoryTinDangRepository.TinLuuTru;
import com.realestates.backend.moderation.domain.KiemDuyetRepository;
import com.realestates.backend.moderation.dto.AnhHienThi;
import com.realestates.backend.moderation.dto.GiaQuyDoiHienThi;
import com.realestates.backend.moderation.dto.PhienBanNoiDung;
import com.realestates.backend.moderation.dto.TinQuanLy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/**
 * Hiện thực hàng chờ và quyết định kiểm duyệt in-memory đọc/ghi qua InMemoryTinDangRepository.
 */
@Repository
@ConditionalOnProperty(name = "app.repository.type", havingValue = "in-memory", matchIfMissing = true)
public class InMemoryKiemDuyetRepository implements KiemDuyetRepository {

    private final InMemoryTinDangRepository tinDangRepository;

    public InMemoryKiemDuyetRepository() {
        this((InMemoryTinDangRepository) null);
    }

    @Autowired
    public InMemoryKiemDuyetRepository(ObjectProvider<InMemoryTinDangRepository> tinDangProvider) {
        this(tinDangProvider != null ? tinDangProvider.getIfAvailable() : null);
    }

    public InMemoryKiemDuyetRepository(InMemoryTinDangRepository tinDangRepository) {
        this.tinDangRepository = tinDangRepository;
    }

    @Override
    public List<TinQuanLy> docHangCho(int boQua, int gioiHan) {
        if (tinDangRepository == null) {
            return List.of();
        }
        List<TinQuanLy> pending = tinDangRepository.docTatCaTin().stream()
                .filter(t -> TinDangRepository.TRANG_THAI_CHO_KIEM_DUYET.equals(t.trangThai()))
                .sorted(Comparator.comparing(TinLuuTru::ngayDang).thenComparing(TinLuuTru::id))
                .map(this::toTinQuanLy)
                .flatMap(Optional::stream)
                .toList();
        int from = Math.min(Math.max(0, boQua), pending.size());
        int to = Math.min(from + Math.max(0, gioiHan), pending.size());
        return pending.subList(from, to);
    }

    @Override
    public long demHangCho() {
        if (tinDangRepository == null) {
            return 0L;
        }
        return tinDangRepository.docTatCaTin().stream()
                .filter(t -> TinDangRepository.TRANG_THAI_CHO_KIEM_DUYET.equals(t.trangThai()))
                .count();
    }

    @Override
    public Optional<TinQuanLy> docTinCanDuyet(UUID tinId) {
        if (tinDangRepository == null || tinId == null) {
            return Optional.empty();
        }
        return tinDangRepository.timTinTheoId(tinId).flatMap(this::toTinQuanLy);
    }

    @Override
    public Optional<KetQuaYeuCauQuyetDinh> timYeuCauQuyetDinh(UUID taiKhoanId, String maYDinh) {
        if (tinDangRepository == null) {
            return Optional.empty();
        }
        Optional<KetQuaYeuCauGhi> replay = tinDangRepository.timYeuCauQuyetDinh(taiKhoanId, maYDinh);
        return replay.map(r -> new KetQuaYeuCauQuyetDinh(r.duLieuBam(), r.ketQua()));
    }

    @Override
    public TinGhiKetQua quyetDinhTrongTransaction(DuLieuQuyetDinh duLieu) {
        if (tinDangRepository == null) {
            throw new LoiNghiepVuKiemDuyetException(LoaiLoiKiemDuyet.TIN_KHONG_TON_TAI, "Không tìm thấy tin.");
        }
        try {
            return tinDangRepository.capNhatQuyetDinhKiemDuyet(
                    duLieu.tinId(),
                    duLieu.phienBanDaXemId(),
                    duLieu.phienBanCapNhatDaXem(),
                    duLieu.nguoiDuyetId(),
                    duLieu.pheDuyet(),
                    duLieu.lyDo(),
                    duLieu.thoiDiem(),
                    duLieu.maYDinh(),
                    duLieu.duLieuBam()
            );
        } catch (LoiNghiepVuQuanLyTinException ex) {
            LoaiLoiKiemDuyet mapped = switch (ex.getLoaiLoi()) {
                case TIN_KHONG_TON_TAI -> LoaiLoiKiemDuyet.TIN_KHONG_TON_TAI;
                case PHIEN_BAN_CU -> LoaiLoiKiemDuyet.PHIEN_BAN_CU;
                case TRANG_THAI_KHONG_HOP_LE -> LoaiLoiKiemDuyet.TRANG_THAI_KHONG_HOP_LE;
                case XUNG_DOT_MA_Y_DINH -> LoaiLoiKiemDuyet.XUNG_DOT_MA_Y_DINH;
                default -> LoaiLoiKiemDuyet.TRANG_THAI_KHONG_HOP_LE;
            };
            throw new LoiNghiepVuKiemDuyetException(mapped, ex.getMessage());
        }
    }

    private Optional<TinQuanLy> toTinQuanLy(TinLuuTru tin) {
        Optional<PhienBanLuuTru> pbOpt = tinDangRepository.docPhienBan(tin.phienBanHienTaiId());
        if (pbOpt.isEmpty()) {
            return Optional.empty();
        }
        PhienBanLuuTru pb = pbOpt.get();
        NoiDungTinDauVao nd = pb.noiDung();
        List<AnhHienThi> anh = new ArrayList<>();
        if (pb.anhIds() != null) {
            for (int i = 0; i < pb.anhIds().size(); i++) {
                anh.add(AnhHienThi.tu(pb.anhIds().get(i), i + 1));
            }
        }
        String lyDoNgung = tinDangRepository.docLyDoNgungHienThi(tin.id());
        String lyDoTuChoi = TinDangRepository.TRANG_THAI_BI_TU_CHOI.equals(tin.trangThai()) ? lyDoNgung : null;
        String lyDoNgungHienThi = "bi_go_vi_pham".equals(tin.trangThai()) ? lyDoNgung : null;

        PhienBanNoiDung noiDung = new PhienBanNoiDung(
                pb.id(),
                pb.soPhienBan(),
                nd.tieuDe(),
                nd.moTa(),
                nd.loaiGiaoDich().getGiaTri(),
                nd.loaiBds().getGiaTri(),
                nd.giaGoc() != null ? nd.giaGoc().toPlainString() : null,
                nd.donViGia().getGiaTri(),
                nd.dienTichM2() != null ? nd.dienTichM2().toPlainString() : null,
                nd.diaChi(),
                nd.khuVuc(),
                nd.viDo(),
                nd.kinhDo(),
                anh,
                pb.taoLuc(),
                GiaQuyDoiHienThi.tinhCheDoTong(
                        nd.loaiGiaoDich().getGiaTri(),
                        nd.giaGoc(),
                        nd.donViGia().getGiaTri(),
                        nd.dienTichM2()
                )
        );
        return Optional.of(new TinQuanLy(
                tin.id(),
                tin.trangThai(),
                tin.ngayDang(),
                tin.phienBanCapNhat(),
                tin.phienBanHienTaiId(),
                tin.phienBanDaDuyetId(),
                noiDung,
                pb.ketQuaSoBo(),
                lyDoTuChoi,
                lyDoNgungHienThi
        ));
    }
}
