package com.realestates.backend.recommendation.domain;

import com.realestates.backend.auth.domain.TaiKhoan;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface LichSuXemRepository {

    void save(LichSuXem lichSu);

    default Optional<UUID> findChuTinId(UUID tinId) {
        return Optional.empty();
    }

    default boolean saveIfTinCongKhai(LichSuXem lichSu) {
        save(lichSu);
        return true;
    }

    default boolean saveIfTinCongKhai(LichSuXem lichSu, Map<UUID, TaiKhoan> lockedAccounts) {
        return saveIfTinCongKhai(lichSu);
    }

    final class ChuTinChuaDuocKhoaException extends RuntimeException {
        private final UUID chuTinId;

        public ChuTinChuaDuocKhoaException(UUID chuTinId) {
            super("Chủ tin chưa được khóa trước khi kiểm tra BR-01");
            this.chuTinId = chuTinId;
        }

        public UUID getChuTinId() {
            return chuTinId;
        }
    }

    List<LichSuXem> findByTaiKhoanId(UUID taiKhoanId);

    /**
     * Lấy lịch sử tương tác của người dùng trong khoảng thời gian xác định (cửa sổ trượt 30 ngày).
     */
    List<LichSuXem> findByTaiKhoanIdTrongKhoang(UUID taiKhoanId, Instant tuThoiDiem, Instant denThoiDiem);

    /**
     * Tìm danh sách các tài khoản có phát sinh tương tác trong khoảng thời gian xác định
     * (phục vụ quét cửa sổ cập nhật của job nền theo AC-03.2 & Q28).
     */
    List<UUID> findTaiKhoanCoTuongTacTrongKhoang(Instant tuThoiDiem, Instant denThoiDiem);

    /**
     * Tìm các tài khoản có tương tác vừa hết hạn khỏi cửa sổ 30 ngày trong khoảng [tuThoiDiemHetHan, denThoiDiemHetHan).
     */
    default List<UUID> findTaiKhoanCoTuongTacHetHan30Ngay(Instant tuThoiDiemHetHan, Instant denThoiDiemHetHan) {
        return List.of();
    }

    /**
     * Tìm thời điểm tương tác muộn nhất trước mốc hết hạn 30 ngày cho các tài khoản có lịch sử cũ.
     */
    default Map<UUID, Instant> findMaxThoiDiemXemTruoc(Instant mocHetHan) {
        return Map.of();
    }

    /**
     * Đọc danh sách tài khoản đang cần tính lại điểm gợi ý kèm phiên bản đánh dấu.
     */
    default Map<UUID, Long> findTaiKhoanCanTinhDiem() {
        return Map.of();
    }

    /**
     * Xác nhận đã tính điểm thành công cho các tài khoản theo đúng phiên bản đã đọc.
     */
    default void xacNhanDaTinhDiem(Map<UUID, Long> daXuLyTheoPhienBan) {
        // Mặc định no-op
    }
}
