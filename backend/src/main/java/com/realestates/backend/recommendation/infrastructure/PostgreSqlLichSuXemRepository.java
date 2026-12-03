package com.realestates.backend.recommendation.infrastructure;

import com.realestates.backend.recommendation.domain.LichSuXem;
import com.realestates.backend.recommendation.domain.LichSuXemRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
@ConditionalOnProperty(name = "app.repository.type", havingValue = "postgres")
public class PostgreSqlLichSuXemRepository implements LichSuXemRepository {

    private final JdbcTemplate jdbcTemplate;

    private static final RowMapper<LichSuXem> ROW_MAPPER = (rs, rowNum) -> new LichSuXem(
            (UUID) rs.getObject("id"),
            (UUID) rs.getObject("tai_khoan_id"),
            (UUID) rs.getObject("tin_id"),
            rs.getTimestamp("thoi_diem_xem").toInstant()
    );

    @Autowired
    public PostgreSqlLichSuXemRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate không được null");
    }

    @Override
    public void save(LichSuXem lichSu) {
        if (lichSu == null) {
            return;
        }
        String sql = """
                WITH ins AS (
                    INSERT INTO se214.lich_su_xem (id, tai_khoan_id, tin_id, thoi_diem_xem)
                    VALUES (?, ?, ?, ?)
                    RETURNING tai_khoan_id, thoi_diem_xem
                )
                INSERT INTO se214.goi_y_tai_khoan_can_tinh (tai_khoan_id, phien_ban, cap_nhat_luc)
                SELECT tai_khoan_id, 1, thoi_diem_xem
                FROM ins
                ON CONFLICT (tai_khoan_id) DO UPDATE
                SET phien_ban = se214.goi_y_tai_khoan_can_tinh.phien_ban + 1,
                    cap_nhat_luc = EXCLUDED.cap_nhat_luc
                """;
        jdbcTemplate.update(
                sql,
                lichSu.id(),
                lichSu.taiKhoanId(),
                lichSu.tinId(),
                Timestamp.from(lichSu.thoiDiemXem())
        );
    }

    @Override
    public List<LichSuXem> findByTaiKhoanId(UUID taiKhoanId) {
        if (taiKhoanId == null) {
            return List.of();
        }
        String sql = """
                SELECT id, tai_khoan_id, tin_id, thoi_diem_xem
                FROM se214.lich_su_xem
                WHERE tai_khoan_id = ?
                ORDER BY thoi_diem_xem DESC
                LIMIT 100
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, taiKhoanId);
    }

    @Override
    public List<LichSuXem> findByTaiKhoanIdTrongKhoang(UUID taiKhoanId, Instant tuThoiDiem, Instant denThoiDiem) {
        if (taiKhoanId == null || tuThoiDiem == null || denThoiDiem == null) {
            return List.of();
        }
        String sql = """
                SELECT id, tai_khoan_id, tin_id, thoi_diem_xem
                FROM se214.lich_su_xem
                WHERE tai_khoan_id = ?
                  AND thoi_diem_xem >= ?
                  AND thoi_diem_xem <= ?
                ORDER BY thoi_diem_xem DESC
                """;
        return jdbcTemplate.query(
                sql,
                ROW_MAPPER,
                taiKhoanId,
                Timestamp.from(tuThoiDiem),
                Timestamp.from(denThoiDiem)
        );
    }

    @Override
    public List<UUID> findTaiKhoanCoTuongTacTrongKhoang(Instant tuThoiDiem, Instant denThoiDiem) {
        if (tuThoiDiem == null || denThoiDiem == null) {
            return List.of();
        }
        String sql = """
                SELECT DISTINCT tai_khoan_id
                FROM se214.lich_su_xem
                WHERE thoi_diem_xem >= ? AND thoi_diem_xem <= ?
                """;
        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> (UUID) rs.getObject("tai_khoan_id"),
                Timestamp.from(tuThoiDiem),
                Timestamp.from(denThoiDiem)
        );
    }

    @Override
    public List<UUID> findTaiKhoanCoTuongTacHetHan30Ngay(Instant tuThoiDiemHetHan, Instant denThoiDiemHetHan) {
        if (tuThoiDiemHetHan == null || denThoiDiemHetHan == null) {
            return List.of();
        }
        String sql = """
                SELECT DISTINCT tai_khoan_id
                FROM se214.lich_su_xem
                WHERE thoi_diem_xem >= ? AND thoi_diem_xem < ?
                """;
        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> (UUID) rs.getObject("tai_khoan_id"),
                Timestamp.from(tuThoiDiemHetHan),
                Timestamp.from(denThoiDiemHetHan)
        );
    }

    @Override
    public Map<UUID, Long> findTaiKhoanCanTinhDiem() {
        Map<UUID, Long> result = new LinkedHashMap<>();
        jdbcTemplate.query("SELECT tai_khoan_id, phien_ban FROM se214.goi_y_tai_khoan_can_tinh", rs -> {
            UUID taiKhoanId = rs.getObject("tai_khoan_id", UUID.class);
            long phienBan = rs.getLong("phien_ban");
            if (taiKhoanId != null) {
                result.put(taiKhoanId, phienBan);
            }
        });
        return result;
    }

    @Override
    public void xacNhanDaTinhDiem(Map<UUID, Long> daXuLyTheoPhienBan) {
        if (daXuLyTheoPhienBan == null || daXuLyTheoPhienBan.isEmpty()) {
            return;
        }
        String sql = "DELETE FROM se214.goi_y_tai_khoan_can_tinh WHERE tai_khoan_id = ? AND phien_ban = ?";
        for (Map.Entry<UUID, Long> entry : daXuLyTheoPhienBan.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                jdbcTemplate.update(sql, entry.getKey(), entry.getValue());
            }
        }
    }
}
