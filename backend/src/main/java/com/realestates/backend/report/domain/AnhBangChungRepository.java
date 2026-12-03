package com.realestates.backend.report.domain;

import com.realestates.backend.auth.domain.MaTranQuyenSprint2.AnhBangChungBaoCaoTruyCap;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import java.util.List;

public interface AnhBangChungRepository {

    record AnhTam(UUID id, UUID nguoiTaiId, String khoaTep, String mimeType, long kichThuocByte) {}

    record AnhDeDoc(AnhBangChungBaoCaoTruyCap quyenTruyCap, String khoaTep, String mimeType) {}

    record AnhChoDon(UUID id, String khoaTep) {}

    List<AnhChoDon> chonAnhChoDon(Instant hetHan);

    void xoaMetadataChoDon(UUID id);

    void luuAnhTam(AnhTam anh);

    Optional<AnhDeDoc> timAnhDeDoc(UUID id);
}
