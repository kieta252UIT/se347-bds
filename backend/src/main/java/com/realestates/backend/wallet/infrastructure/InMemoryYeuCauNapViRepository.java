package com.realestates.backend.wallet.infrastructure;

import static com.realestates.backend.wallet.domain.payment.DoiChieuKhoanThuNapVi.TRANG_THAI_DA_HUY;

import com.realestates.backend.wallet.domain.YeuCauNapVi;
import com.realestates.backend.wallet.domain.YeuCauNapViRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
@ConditionalOnProperty(name = "app.repository.type", havingValue = "in-memory", matchIfMissing = true)
public class InMemoryYeuCauNapViRepository implements YeuCauNapViRepository {
    private final Map<UUID, YeuCauNapVi> yeuCauTheoId = new HashMap<>();
    private final List<SuKienThanhToan> suKien = new ArrayList<>();

    @Override
    public synchronized Optional<YeuCauNapVi> findByTaiKhoanIdAndMaYDinh(UUID taiKhoanId, String maYDinh) {
        return yeuCauTheoId.values().stream()
                .filter(y -> y.taiKhoanId().equals(taiKhoanId) && y.maYDinh().equals(maYDinh))
                .findFirst();
    }

    @Override
    public synchronized Optional<YeuCauNapVi> findByIdAndTaiKhoanId(UUID id, UUID taiKhoanId) {
        return Optional.ofNullable(yeuCauTheoId.get(id)).filter(y -> y.taiKhoanId().equals(taiKhoanId));
    }

    @Override
    public synchronized Optional<YeuCauNapVi> findByIdForUpdate(UUID id) {
        return Optional.ofNullable(yeuCauTheoId.get(id));
    }

    @Override
    public synchronized Optional<YeuCauNapVi> findByMaYeuCauNapForUpdate(String maYeuCauNap) {
        return yeuCauTheoId.values().stream().filter(y -> y.maYeuCauNap().equals(maYeuCauNap)).findFirst();
    }

    @Override
    public synchronized Trang danhSach(UUID taiKhoanId, String trangThai, long offset, int limit) {
        List<YeuCauNapVi> records = yeuCauTheoId.values().stream()
                .filter(y -> y.taiKhoanId().equals(taiKhoanId))
                .filter(y -> trangThai == null || trangThai.equals(y.ketQua().trangThai()))
                .sorted(Comparator.comparing(YeuCauNapVi::taoLuc)
                        .thenComparing(y -> y.id().toString()).reversed())
                .toList();
        return new Trang(records.stream().skip(offset).limit(limit).toList(), records.size());
    }

    @Override
    public synchronized void them(YeuCauNapVi yeuCau) {
        if (yeuCauTheoId.containsKey(yeuCau.id())
                || findByTaiKhoanIdAndMaYDinh(yeuCau.taiKhoanId(), yeuCau.maYDinh()).isPresent()
                || findByMaYeuCauNapForUpdate(yeuCau.maYeuCauNap()).isPresent()) {
            throw new DuplicateKeyException("Yêu cầu nạp đã tồn tại.");
        }
        yeuCauTheoId.put(yeuCau.id(), yeuCau);
    }

    @Override
    public synchronized void capNhat(YeuCauNapVi yeuCau) {
        yeuCauTheoId.replace(yeuCau.id(), yeuCau);
    }

    @Override
    public synchronized void ghiSuKien(SuKienThanhToan event) {
        suKien.add(event);
    }

    @Override
    public synchronized int dongHetHan(Instant moc, int limit) {
        List<YeuCauNapVi> hetHan = yeuCauTheoId.values().stream()
                .filter(y -> y.dangCho() && !y.hanThanhToan().isAfter(moc))
                .sorted(Comparator.comparing(YeuCauNapVi::hanThanhToan))
                .limit(limit)
                .toList();
        hetHan.forEach(y -> capNhat(y.voiKetQua(YeuCauNapVi.KetQua.trangThai(TRANG_THAI_DA_HUY, "het_han"))));
        return hetHan.size();
    }

    @Override
    public synchronized <T> T thucThiTrongKhoa(Supplier<T> action) {
        return action.get();
    }
}
