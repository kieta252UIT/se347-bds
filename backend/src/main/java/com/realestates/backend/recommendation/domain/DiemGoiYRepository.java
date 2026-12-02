package com.realestates.backend.recommendation.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DiemGoiYRepository {

    List<DiemGoiY> findByTaiKhoanId(UUID taiKhoanId);

    Optional<DiemGoiY> findByTaiKhoanIdAndTinId(UUID taiKhoanId, UUID tinId);

    void save(DiemGoiY diemGoiY);

    void saveAll(List<DiemGoiY> danhSachDiem);

    void deleteByTaiKhoanId(UUID taiKhoanId);

    default void danhDauCanTinhLai(UUID taiKhoanId, Instant thoiDiem) {
    }

    default List<UUID> findTaiKhoanCanTinhLaiTrongKhoang(Instant tuThoiDiem, Instant denThoiDiem) {
        return List.of();
    }

    default List<UUID> findTinYeuThichByTaiKhoanId(UUID taiKhoanId) {
        return List.of();
    }
}
