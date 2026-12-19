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
  const { listingService, createListingUpdater } = await vite.ssrLoadModule("/src/services/listingService.ts");
  const { priceInVnd, priceUnits } = await vite.ssrLoadModule("/src/utils/listingPrice.ts");
  const { createFavoriteWriter, favoriteService } = await vite.ssrLoadModule("/src/services/favoriteService.ts");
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

  await t.test("Đổi tiêu đề giữ giá, đơn vị và diện tích của cả bảy loại đơn giá", async () => {
    setCsrfToken("test");
    const cases = [
      ["ban", "vnd_tong", "1456000000", "1.456.000.000 VNĐ"],
      ["ban", "vnd_m2", "50000000", "50.000.000 VNĐ/m²"],
      ["ban", "vnd_m2", "9007199254740993.01", "9.007.199.254.740.993,01 VNĐ/m²", "80"],
      ["cho_thue", "vnd_ngay", "500000", "500.000 VNĐ/ngày"],
      ["cho_thue", "vnd_thang", "8000000", "8.000.000 VNĐ/tháng"],
      ["cho_thue", "vnd_nam", "96000000", "96.000.000 VNĐ/năm"],
      ["cho_thue", "vnd_m2_ngay", "1234.50", "1.234,5 VNĐ/m²/ngày"],
      ["cho_thue", "vnd_m2_thang", "100000", "100.000 VNĐ/m²/tháng"],
    ];
    for (const [loaiGiaoDich, donViGia, giaGoc, label, dienTichM2 = "80.000000000000001"] of cases) {
      assert.ok(priceUnits[loaiGiaoDich].includes(donViGia));
      assert.ok(!priceUnits[loaiGiaoDich === "ban" ? "cho_thue" : "ban"].includes(donViGia));
      const original = { id, loaiGiaoDich, donViGia, giaGoc, dienTichM2, tieuDe: "Tin cũ",
        trangThai: loaiGiaoDich === "ban" ? "da_duyet" : "bi_tu_choi", phienBanCapNhat: 3 };
      // Cho Axios giải mã JSON như khi nhận phản hồi HTTP.
      respond(200, JSON.stringify([original]));
      const [card] = await listingService.fetchMyListings();
      assert.equal(card.price, label);
      assert.equal(card.area, dienTichM2);
      const raw = card.rawPayload;
      assert.equal(raw.giaGoc, giaGoc);
      assert.equal(raw.dienTichM2, dienTichM2);
      respond(200, { phienBanCapNhat: 4 });
      await createListingUpdater()("user", id, card.phienBanCapNhat, {
        ...raw, tieuDe: "Tin mới", giaGoc: priceInVnd(raw.giaGoc, "vnd"),
      });
      const sent = JSON.parse(request.data);
      for (const field of ["giaGoc", "donViGia", "dienTichM2", "loaiGiaoDich"]) {
        assert.equal(sent[field], original[field]);
      }
      respond(200, JSON.stringify({ id, ...sent, trangThai: "cho_kiem_duyet", phienBanCapNhat: 4 }));
      const detail = await listingService.getMyListing(id);
      assert.equal(detail.trangThai, "cho_kiem_duyet");
      assert.equal(detail.giaGoc, giaGoc);
      assert.equal(detail.donViGia, donViGia);
      assert.equal(detail.dienTichM2, original.dienTichM2);
    }
    assert.equal(priceInVnd("1.456", "billion"), "1456000000");
    assert.equal(priceInVnd("0.00000125", "million"), "1.25");
    for (const invalid of ["0.0", "-1", "1e6", ""]) assert.equal(priceInVnd(invalid, "vnd"), null);
  });

  await t.test("Mất phản hồi PUT sau khi ghi chỉ tạo một phiên bản khi thử lại", async () => {
    setCsrfToken("test");
    const update = createListingUpdater();
    const payload = { tieuDe: "Tin mới" };
    const keys = [];
    let version = 3;
    api.defaults.adapter = async (config) => {
      const key = config.headers.get("Idempotency-Key");
      keys.push(key);
      assert.equal(config.headers.get("If-Match"), '"3"');
      if (keys.length === 1) {
        version++;
        throw Object.assign(new Error("Mất phản hồi"), { config });
      }
      if (key !== keys[0]) throw Object.assign(new Error("Phiên bản cũ"), { config, response: { status: 412, config } });
      return { status: 200, data: { phienBanCapNhat: version }, headers: {}, config };
    };
    await assert.rejects(update("user", id, 3, payload));
    assert.equal((await update("user", id, 3, { ...payload })).phienBanCapNhat, 4);
    assert.ok(keys[0]);
    assert.equal(keys[0], keys[1]);
    assert.equal(version, 4);
    await assert.rejects(update("user", id, 3, payload), { status: 412 });
    assert.notEqual(keys[2], keys[0]);
    respond(503, {});
    const retryKeys = new Set();
    for (const args of [["user", id, 3, payload], ["user", id, 3, { tieuDe: "Khác" }],
      ["user", id, 4, { tieuDe: "Khác" }], ["other", id, 4, { tieuDe: "Khác" }]]) {
      await assert.rejects(update(...args), { status: 503 });
      retryKeys.add(request.headers.get("Idempotency-Key"));
    }
    assert.equal(retryKeys.size, 4);
  });

  await t.test("Chặn bấm trùng một tin khi lưu, cho phép lưu tin khác và bỏ lưu sau khi PUT xong", async () => {
    setCsrfToken("test");
    let pending;
    const write = createFavoriteWriter((ids) => { pending = ids; });
    const saved = new Set();
    const calls = [];
    let release;
    const gate = new Promise((resolve) => { release = resolve; });
    api.defaults.adapter = async (config) => {
      const listing = config.url.split("/").at(-1);
      if (config.method === "get") return { status: 200, data: { noiDung: [...saved].map(id => ({ id })) }, config };
      calls.push(config.method + " " + listing);
      if (listing === id && config.method === "put") await gate;
      if (config.method === "put") saved.add(listing);
      else saved.delete(listing);
      return { status: 204, config };
    };
    const first = write(id, true);
    assert.ok(pending.has(id));
    assert.equal(await write(id, false), undefined);
    assert.equal(await write("other", true), true);
    assert.deepEqual(calls, ["put " + id, "put other"]);
    assert.deepEqual([...pending], [id]);
    release();
    assert.equal(await first, true);
    assert.equal(await write(id, false), false);
    assert.equal(pending.size, 0);
    assert.deepEqual(await favoriteService.getAllFavoriteIds(), ["other"]);
  });

  await t.test("Mất phản hồi yêu thích thì đọc lại trạng thái và luôn mở khóa tin", async () => {
    setCsrfToken("test");
    let pending;
    const write = createFavoriteWriter((ids) => { pending = ids; });
    api.defaults.adapter = async (config) => {
      if (config.method === "get") return { status: 200, config, data: { noiDung: [{ id }] } };
      throw Object.assign(new Error("Mất phản hồi"), { config });
    };
    assert.equal(await write(id, true), true);
    assert.equal(await write(id, false), true);
    respond(503, {});
    await assert.rejects(write(id, false), { status: 503 });
    assert.equal(pending.size, 0);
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
