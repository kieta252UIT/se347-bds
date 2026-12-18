import assert from "node:assert/strict";
import test from "node:test";
import { createServer } from "vite";

test("Kết nối API tin đăng, gợi ý và phiếu khóa", async (t) => {
  const vite = await createServer({
    server: { middlewareMode: true, hmr: false, ws: false, watch: null },
    optimizeDeps: { noDiscovery: true, include: [] },
    appType: "custom",
  });
  t.after(() => vite.close());
  const { default: api, setCsrfToken } = await vite.ssrLoadModule("/src/services/api.ts");
  const { listingService } = await vite.ssrLoadModule("/src/services/listingService.ts");
  const { recommendationService } = await vite.ssrLoadModule("/src/services/recommendationService.ts");
  const { mapTinTomTatToPropertyItem } = await vite.ssrLoadModule("/src/services/searchService.ts");
  const { layDanhSachYeuCauKhoa } = await vite.ssrLoadModule("/src/services/adminService.ts");
  const id = "81111111-1111-4111-8111-111111111110";
  let request;
  function respond(status, data) {
    api.defaults.adapter = async (config) => {
      request = config;
      const response = { status, data, headers: {}, config };
      if (status >= 400) throw Object.assign(new Error("API"), { response, config });
      return response;
    };
  }

  await t.test("Phân biệt danh sách rỗng với lỗi tải danh sách", async () => {
    respond(200, []);
    assert.deepEqual(await listingService.fetchMyListings(), []);
    respond(503, {});
    await assert.rejects(listingService.fetchMyListings(), { status: 503 });
  });

  await t.test("Đọc đúng phiên bản cá nhân và giữ nguyên lỗi khi không có quyền xem tin", async () => {
    const item = { id, trangThai: "bi_tu_choi", soPhienBan: 2, ngayDang: "2020-01-01T02:00:00Z" };
    respond(200, item);
    assert.deepEqual(await listingService.getMyListing(id), item);
    assert.equal(request.url, "/me/listings/" + id);
    respond(404, {});
    await assert.rejects(listingService.getMyListing(id), { status: 404 });
  });

  await t.test("Nộp lại tin gửi If-Match và trả lỗi 404 cho biểu mẫu", async () => {
    setCsrfToken("test");
    respond(404, { maLoi: "TIN_KHONG_TON_TAI" });
    await assert.rejects(listingService.updateListing(id, { giaGoc: "1456000000" }, { ifMatch: 3 }),
      { status: 404, code: "TIN_KHONG_TON_TAI" });
    assert.equal(request.method, "put");
    assert.equal(request.headers.get("If-Match"), '"3"');
    assert.equal(JSON.parse(request.data).giaGoc, "1456000000");
  });

  await t.test("Giữ tọa độ của tin và bỏ qua tọa độ bị thiếu", () => {
    const item = { id, giaGoc: "1200000000", dienTichM2: "75", viDo: "10.7769", kinhDo: "106.7009" };
    const mapped = mapTinTomTatToPropertyItem(item);
    assert.equal(mapped.lat, 10.7769);
    assert.equal(mapped.lng, 106.7009);
    assert.equal(mapTinTomTatToPropertyItem({ ...item, viDo: "" }).lat, undefined);
    assert.equal(mapTinTomTatToPropertyItem({ ...item, kinhDo: null }).lng, undefined);
  });

  await t.test("Gợi ý và phiếu khóa dùng đúng API, giữ tổng số phiếu từ backend", async () => {
    const { signal } = new AbortController();
    respond(200, { goiYTuNhien: [{ tinId: id }] });
    const data = await recommendationService.layDanhSachGoiY({ loaiBds: "dat", limit: 3 }, signal);
    assert.equal(data.goiYTuNhien[0].tinId, id);
    assert.equal(request.url, "/recommendations");
    assert.deepEqual(request.params, { loaiBds: "dat", limit: 3 });
    assert.equal(request.signal, signal);
    respond(200, { noiDung: [{ id }], tongSo: 19 });
    const page = await layDanhSachYeuCauKhoa({ trangThai: "cho_admin", trang: 0, kichThuoc: 8 }, signal);
    assert.equal(page.tongSo, 19);
    assert.equal(request.url, "/admin/lock-requests");
    assert.equal(request.params.trangThai, "cho_admin");
    assert.equal(request.signal, signal);
  });
});
