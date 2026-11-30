package com.realestates.backend.recommendation.infrastructure;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.realestates.backend.recommendation.domain.TieuChiGoiY;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class PostgreSqlKiemTraTinChoGoiYAdapterTest {

    @Test
    @DisplayName("SQL Adapter: Lọc giá trong SQL trước khi ORDER BY và LIMIT 200")
    void testBuildFilterSql_LocGiaTruocKhiLimit200() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        PostgreSqlKiemTraTinChoGoiYAdapter adapter = new PostgreSqlKiemTraTinChoGoiYAdapter(jdbcTemplate);

        TieuChiGoiY tieuChi = new TieuChiGoiY(
                "can_ho",
                "ban",
                new BigDecimal("1000000000"),
                new BigDecimal("2000000000"),
                "Quan 1"
        );

        adapter.layDanhSachTinCongKhaiHopLe(tieuChi, Instant.now());

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> paramsCaptor = ArgumentCaptor.forClass(Object[].class);

        verify(jdbcTemplate).query(sqlCaptor.capture(), any(RowMapper.class), paramsCaptor.capture());

        String sql = sqlCaptor.getValue();
        Object[] params = paramsCaptor.getValue();

        // Kiểm tra điều kiện lọc giá xuất hiện trước LIMIT 200
        int idxGiaFilter = sql.indexOf("pb.don_vi_gia");
        int idxLimit = sql.indexOf("LIMIT 200");

        assertTrue(idxGiaFilter > 0, "Câu SQL phải chứa mệnh đề tính giá quy đổi chuẩn hóa");
        assertTrue(idxLimit > 0, "Câu SQL phải chứa LIMIT 200");
        assertTrue(idxGiaFilter < idxLimit, "Mệnh đề lọc giá phải nằm trước LIMIT 200 trong câu SQL");

        // Kiểm tra params chứa giaMin và giaMax
        boolean hasGiaMin = false;
        boolean hasGiaMax = false;
        for (Object param : params) {
            if (param instanceof BigDecimal bd) {
                if (bd.compareTo(new BigDecimal("1000000000")) == 0) hasGiaMin = true;
                if (bd.compareTo(new BigDecimal("2000000000")) == 0) hasGiaMax = true;
            }
        }
        assertTrue(hasGiaMin, "Params phải chứa giá trị giaMin");
        assertTrue(hasGiaMax, "Params phải chứa giá trị giaMax");
    }
}
