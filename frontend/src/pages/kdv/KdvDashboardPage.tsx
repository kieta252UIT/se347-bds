import { useEffect, useState } from "react";
import { Link } from "react-router";
import { useAuth } from "@/hooks/useAuth";
import { moderationService } from "@/services/moderationService";
import { getModerationReports } from "@/services/reportService";
import {
  formatDienTichM2,
  formatGiaGocVaDonVi,
  formatLoaiBdsLabel,
} from "@/utils/priceFormatter";

const PREVIEW_SIZE = 8;

const loadListings = (signal: AbortSignal) =>
  moderationService.getPendingListings(0, 50, signal);
const loadReports = (signal: AbortSignal) =>
  getModerationReports("cho_xu_ly", 0, PREVIEW_SIZE, signal);

type QueueState<T> =
  | { status: "loading"; page?: undefined }
  | { status: "error"; page?: undefined }
  | { status: "ready"; page: T };

function useQueuePage<T>(load: (signal: AbortSignal) => Promise<T>, refresh: number) {
  const [state, setState] = useState<QueueState<T>>({ status: "loading" });

  useEffect(() => {
    const request = new AbortController();
    setState({ status: "loading" });
    load(request.signal).then(
      (page) => {
        if (!request.signal.aborted) setState({ status: "ready", page });
      },
      () => {
        if (!request.signal.aborted) setState({ status: "error" });
      },
    );
    return () => request.abort();
  }, [load, refresh]);

  return state;
}

function formatInstantVi(isoStr?: string | null): string {
  if (!isoStr) return "Đang cập nhật";
  const dt = new Date(isoStr);
  if (Number.isNaN(dt.getTime())) return isoStr;
  const dd = String(dt.getDate()).padStart(2, "0");
  const mm = String(dt.getMonth() + 1).padStart(2, "0");
  const yyyy = dt.getFullYear();
  const hh = String(dt.getHours()).padStart(2, "0");
  const min = String(dt.getMinutes()).padStart(2, "0");
  return `${dd}/${mm}/${yyyy} ${hh}:${min}`;
}

export function KdvDashboardPage() {
  const { user } = useAuth();
  const [refresh, setRefresh] = useState(0);
  const listings = useQueuePage(loadListings, refresh);
  const reports = useQueuePage(loadReports, refresh);
  const isLoading = listings.status === "loading" || reports.status === "loading";
  const pendingListings = listings.page?.noiDung ?? [];
  const newSubmissions = pendingListings.filter(
    (item) => (item.noiDung?.soPhienBan ?? 1) <= 1
  ).length;

  return (
    <div>
      <div className="staff-page-header">
        <div className="staff-page-title-group">
          <h1>Bàn làm việc Kiểm duyệt viên</h1>
          <p>
            Xin chào{" "}
            <strong>
              {user?.hoTen || user?.email || "Kiểm duyệt viên"}
            </strong>
            . Theo dõi số lượng tin chờ duyệt và xử lý báo cáo vi phạm từ người dùng.
          </p>
        </div>
        <div className="staff-header-actions">
          <button
            type="button"
            className="staff-btn staff-btn-outline"
            onClick={() => setRefresh((value) => value + 1)}
            disabled={isLoading}
          >
            {isLoading ? "Đang đồng bộ..." : "Làm mới số liệu"}
          </button>
          <Link
            to="/kdv/tham-dinh"
            className="staff-btn staff-btn-primary"
            style={{ textDecoration: "none" }}
          >
            Vào hàng chờ thẩm định ({listings.page?.tongSo ?? "—"}) →
          </Link>
        </div>
      </div>

      {/* 2 KPI Cards: Tin đang chờ kiểm duyệt & Báo cáo đang chờ xử lý */}
      <div
        className="staff-kpi-grid"
        style={{ gridTemplateColumns: "repeat(auto-fit, minmax(280px, 1fr))" }}
      >
        <Link
          to="/kdv/tham-dinh"
          className="staff-kpi-card"
          style={{ textDecoration: "none", color: "inherit" }}
        >
          <div className="staff-kpi-top">
            <span className="staff-kpi-label">Tin đang chờ kiểm duyệt</span>
            <span className="staff-badge amber">Chờ kiểm duyệt</span>
          </div>
          <div className="staff-kpi-value">{listings.page?.tongSo ?? "—"}</div>
          <div className="staff-kpi-sub">
            {listings.page ? (
              listings.page.tongSo > pendingListings.length ? (
                `Hiển thị ${Math.min(PREVIEW_SIZE, pendingListings.length)} tin trong hàng chờ`
              ) : (
                <>
                  <span className="staff-kpi-trend-warn">{newSubmissions} tin đăng mới</span>
                  <span>• {pendingListings.length - newSubmissions} tin sửa nộp lại</span>
                </>
              )
            ) : listings.status === "error" ? "Không tải được số liệu" : "Đang tải số liệu…"}
          </div>
        </Link>

        <Link
          to="/kdv/bao-cao"
          className="staff-kpi-card"
          style={{ textDecoration: "none", color: "inherit" }}
        >
          <div className="staff-kpi-top">
            <span className="staff-kpi-label">Báo cáo đang chờ xử lý</span>
            {reports.page && reports.page.tongSo > 0 && (
              <span className="staff-badge red">Cần kiểm tra</span>
            )}
          </div>
          <div className="staff-kpi-value">{reports.page?.tongSo ?? "—"}</div>
          <div className="staff-kpi-sub">
            {reports.status === "loading" ? "Đang tải số liệu…" :
              reports.status === "error" ? "Không tải được số liệu" :
              reports.page.noiDung.length > 0
                ? `Báo cáo chờ lâu nhất gửi lúc ${formatInstantVi(reports.page.noiDung[0].guiLuc)}`
                : "Không có báo cáo chờ xử lý"}
          </div>
        </Link>
      </div>

      {/* Bảng 1: Hàng chờ thẩm định mới nhất từ API */}
      <div className="staff-card">
        <div className="staff-card-header">
          <div>
            <h3 className="staff-card-title">
              Hàng chờ thẩm định tin đăng mới nhất ({listings.page?.tongSo ?? "—"})
            </h3>
            <p className="staff-card-subtitle">
              Danh sách các tin đăng mới và tin chỉnh sửa đang chờ Kiểm duyệt
              viên xét duyệt từ hệ thống
            </p>
          </div>
          <Link
            to="/kdv/tham-dinh?status=ALL"
            className="staff-btn staff-btn-outline staff-btn-sm"
            style={{ textDecoration: "none" }}
          >
            Xem toàn bộ danh sách tin →
          </Link>
        </div>

        <div className="staff-table-wrap">
          {listings.status === "loading" ? (
            <div style={{ padding: "28px", textAlign: "center", color: "#64748b" }}>
              Đang tải danh sách tin chờ kiểm duyệt...
            </div>
          ) : listings.status === "error" ? (
            <p role="alert" style={{ textAlign: "center" }}>
              Không tải được tin chờ kiểm duyệt. Hãy thử làm mới số liệu.
            </p>
          ) : pendingListings.length > 0 ? (
            <table className="staff-table">
              <thead>
                <tr>
                  <th>Mã tin</th>
                  <th>Tiêu đề & Phân loại</th>
                  <th>Khu vực</th>
                  <th>Nguồn nộp</th>
                  <th>Mức giá & Diện tích</th>
                  <th>Ngày gửi</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {pendingListings.slice(0, PREVIEW_SIZE).map((item) => {
                  const nd = item.noiDung;
                  const isResubmission = (nd?.soPhienBan ?? 1) > 1;
                  return (
                    <tr key={item.id}>
                      <td style={{ fontWeight: 700, color: "#0f3d32" }}>
                        {item.id.slice(0, 8).toUpperCase()}
                      </td>
                      <td>
                        <div style={{ fontWeight: 600, color: "#0f172a" }}>
                          {nd?.tieuDe}
                        </div>
                        <div style={{ fontSize: "0.78rem", color: "#64748b" }}>
                          {formatLoaiBdsLabel(nd?.loaiBds)}
                        </div>
                      </td>
                      <td>{nd?.khuVuc}</td>
                      <td>
                        <span
                          className={`staff-badge ${
                            isResubmission ? "blue" : "amber"
                          }`}
                        >
                          {isResubmission
                            ? `Tin nộp lại (Lần ${nd.soPhienBan})`
                            : "Tin đăng mới"}
                        </span>
                      </td>
                      <td>
                        <div style={{ fontWeight: 700, color: "#08775f" }}>
                          {formatGiaGocVaDonVi(nd?.giaGoc, nd?.donViGia)}
                        </div>
                        <div style={{ fontSize: "0.76rem", color: "#64748b" }}>
                          {formatDienTichM2(nd?.dienTichM2)}
                        </div>
                      </td>
                      <td style={{ color: "#64748b" }}>
                        {formatInstantVi(nd?.taoLuc || item.ngayDang)}
                      </td>
                      <td>
                        <Link
                          to={`/kdv/tham-dinh?openId=${encodeURIComponent(
                            item.id
                          )}`}
                          className="staff-btn staff-btn-primary staff-btn-sm"
                          style={{ textDecoration: "none" }}
                        >
                          Xem và thẩm định
                        </Link>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          ) : (
            <div style={{ padding: "32px 20px", textAlign: "center" }}>
              <p style={{ margin: "0 0 12px", color: "#475569", fontWeight: 600 }}>
                Hiện không có tin đăng nào đang ở trạng thái chờ kiểm duyệt.
              </p>
            </div>
          )}
        </div>
      </div>

      <div className="staff-card">
        <div className="staff-card-header">
          <div>
            <h3 className="staff-card-title">Báo cáo vi phạm chờ xử lý</h3>
            <p className="staff-card-subtitle">
              {reports.page && reports.page.tongSo > reports.page.noiDung.length
                ? `Hiển thị ${reports.page.noiDung.length} trong ${reports.page.tongSo} báo cáo, ưu tiên báo cáo gửi trước.`
                : "Ưu tiên báo cáo gửi trước."}
            </p>
          </div>
          <Link
            to="/kdv/bao-cao"
            className="staff-btn staff-btn-outline staff-btn-sm"
            style={{ textDecoration: "none" }}
          >
            Xem tất cả báo cáo →
          </Link>
        </div>

        <div className="staff-table-wrap">
          {reports.status === "loading" ? (
            <p role="status" style={{ textAlign: "center" }}>Đang tải báo cáo…</p>
          ) : reports.status === "error" ? (
            <p role="alert" style={{ textAlign: "center" }}>
              Không tải được báo cáo. Hãy thử làm mới số liệu.
            </p>
          ) : reports.page.noiDung.length === 0 ? (
            <p style={{ textAlign: "center" }}>Hiện không có báo cáo nào chờ xử lý.</p>
          ) : (
            <table className="staff-table">
              <thead>
                <tr>
                  <th>Mã báo cáo</th>
                  <th>Tin bị báo cáo</th>
                  <th>Lý do báo cáo</th>
                  <th>Thời điểm gửi</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {reports.page.noiDung.map((report) => (
                  <tr key={report.id}>
                    <td title={report.id} style={{ fontWeight: 700 }}>
                      {report.id.slice(0, 8)}
                    </td>
                    <td style={{ overflowWrap: "anywhere" }}>
                      <div style={{ fontWeight: 600 }}>{report.tieuDeTin}</div>
                      <small title={report.tinId}>Mã tin {report.tinId.slice(0, 8)}</small>
                    </td>
                    <td style={{ overflowWrap: "anywhere" }}>{report.lyDo}</td>
                    <td>{formatInstantVi(report.guiLuc)}</td>
                    <td>
                      <Link
                        to="/kdv/bao-cao"
                        state={{ reportId: report.id }}
                        className="staff-btn staff-btn-outline staff-btn-sm"
                        style={{ textDecoration: "none" }}
                      >
                        Kiểm tra và xử lý
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      </div>
    </div>
  );
}
