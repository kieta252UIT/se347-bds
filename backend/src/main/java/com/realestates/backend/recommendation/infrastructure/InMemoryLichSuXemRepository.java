package com.realestates.backend.recommendation.infrastructure;

import com.realestates.backend.recommendation.domain.LichSuXem;
import com.realestates.backend.recommendation.domain.LichSuXemRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

@Repository
@ConditionalOnProperty(name = "app.repository.type", havingValue = "in-memory", matchIfMissing = true)
public class InMemoryLichSuXemRepository implements LichSuXemRepository {

    private final CopyOnWriteArrayList<LichSuXem> store = new CopyOnWriteArrayList<>();
    private final KiemTraTinChoGoiYPort kiemTraTinPort;

    public InMemoryLichSuXemRepository() {
        this(null);
    }

    @Autowired
    public InMemoryLichSuXemRepository(@Autowired(required = false) KiemTraTinChoGoiYPort kiemTraTinPort) {
        this.kiemTraTinPort = kiemTraTinPort;
    }

    @Override
    public synchronized void save(LichSuXem lichSu) {
        if (lichSu == null) {
            return;
        }
        // TS2-09: Cùng tài khoản xem cùng tin nhiều lần trong một ngày theo giờ Việt Nam chỉ ghi 1 dòng
        boolean daTonTai = store.stream().anyMatch(ls ->
                ls.taiKhoanId().equals(lichSu.taiKhoanId())
                && ls.tinId().equals(lichSu.tinId())
                && ls.ngayXem().equals(lichSu.ngayXem())
        );
        if (!daTonTai) {
            store.add(lichSu);
        }
    }

    @Override
    public synchronized boolean saveIfTinCongKhai(LichSuXem lichSu) {
        if (lichSu == null || lichSu.tinId() == null) {
            return false;
        }
        if (kiemTraTinPort != null && !kiemTraTinPort.kiemTraTinHopLeCongKhai(lichSu.tinId(), lichSu.thoiDiemXem())) {
            return false;
        }
        save(lichSu);
        return true;
    }

    @Override
    public List<LichSuXem> findByTaiKhoanId(UUID taiKhoanId) {
        if (taiKhoanId == null) {
            return List.of();
        }
        return store.stream()
                .filter(ls -> ls.taiKhoanId().equals(taiKhoanId))
                .toList();
    }

    @Override
    public List<UUID> findTaiKhoanCoTuongTacTrongKhoang(Instant tuThoiDiem, Instant denThoiDiem) {
        if (tuThoiDiem == null || denThoiDiem == null) {
            return List.of();
        }
        return store.stream()
                .filter(ls -> !ls.thoiDiemXem().isBefore(tuThoiDiem) && !ls.thoiDiemXem().isAfter(denThoiDiem))
                .map(LichSuXem::taiKhoanId)
                .distinct()
                .toList();
    }

    public void clear() {
        store.clear();
    }
}
