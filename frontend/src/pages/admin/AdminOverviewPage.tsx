import { useEffect, useState } from "react";
import { layDanhSachYeuCauKhoa } from "@/services/adminService";
import type { TrangKetQua, YeuCauKhoaTaiKhoan } from "@/types/admin";
import { Link } from "react-router";
import { useAuth } from "@/hooks/useAuth";

const lockQueueUrl = "/admin/tai-khoan?tab=de-xuat-khoa";

export function AdminOverviewPage() {
  const { user } = useAuth();
  const [queue, setQueue] = useState<TrangKetQua<YeuCauKhoaTaiKhoan> | null>(null);
  const [failed, setFailed] = useState(false);
  const [refresh, setRefresh] = useState(0);
  const loading = !queue && !failed;

  useEffect(() => {
    const request = new AbortController();
    setFailed(false);
    setQueue(null);
    layDanhSachYeuCauKhoa({ trangThai: "cho_admin", trang: 0, kichThuoc: 8 }, request.signal)
      .then((page) => {
        if (!request.signal.aborted) setQueue(page);
      })
      .catch(() => {
        if (!request.signal.aborted) setFailed(true);
      });
    return () => request.abort();
  }, [refresh, user?.id]);

  return (
    <div>
      <div className="staff-page-header">
        <div className="staff-page-title-group">
          <h1>Tổng quan vận hành Quản trị viên</h1>
          <p>
            Xin chào <strong>{user?.hoTen || user?.email || "Quản trị viên"}</strong>. Trung tâm điều phối các tác vụ cần phê duyệt trong ngày, đối soát tài chính và giám sát toàn hệ thống.
          </p>
        </div>
        <div className="staff-header-actions">
          <Link to="/admin/thong-ke" className="staff-btn staff-btn-dark" style={{ textDecoration: "none" }}>
            Mở Trung tâm Thống kê đa tiêu chí →
          </Link>
          <Link to="/admin/tai-khoan" className="staff-btn staff-btn-outline" style={{ textDecoration: "none" }}>
            Quản lý tài khoản & Phân quyền
          </Link>
        </div>
      </div>

      {/* 4 KPI vận hành nhanh trong ngày */}
      <div className="staff-kpi-grid">
        <Link className="staff-kpi-card" to={lockQueueUrl} style={{ textDecoration: "none" }}>
          <div className="staff-kpi-top">
            <span className="staff-kpi-label">Đề xuất khóa chờ duyệt</span>
            <span className="staff-badge purple">Tài khoản</span>
          </div>
          <div className="staff-kpi-value">{queue?.tongSo ?? "—"}</div>
          <div className="staff-kpi-sub">
            {loading ? "Đang tải…" : failed ? "Không tải được số liệu" : "Xem phiếu từ kiểm duyệt viên →"}
          </div>
        </Link>

        <Link to="/admin/doi-soat" className="staff-kpi-card" style={{ textDecoration: "none" }}>
          <div className="staff-kpi-top">
            <span className="staff-kpi-label">Giao dịch lệch đối soát 02:00</span>
            <span className="staff-badge amber">Dữ liệu mẫu</span>
          </div>
          <div className="staff-kpi-value">2</div>
          <div className="staff-kpi-sub">
            <span className="staff-kpi-trend-warn">Cần điều chỉnh ví thủ công</span>
          </div>
        </Link>

        <Link to="/admin/khieu-nai" className="staff-kpi-card" style={{ textDecoration: "none" }}>
          <div className="staff-kpi-top">
            <span className="staff-kpi-label">Khiếu nại người dùng chờ xử lý</span>
            <span className="staff-badge red">Dữ liệu mẫu</span>
          </div>
          <div className="staff-kpi-value">4</div>
          <div className="staff-kpi-sub">
            <span>Liên quan bồi hoàn gói đẩy tin</span>
          </div>
        </Link>

        <div className="staff-kpi-card">
          <div className="staff-kpi-top">
            <span className="staff-kpi-label">Trạng thái vận hành hệ thống</span>
            <span className="staff-badge green">Dữ liệu mẫu</span>
          </div>
          <div className="staff-kpi-value">100%</div>
          <div className="staff-kpi-sub">
            <span className="staff-kpi-trend-up">Mọi dịch vụ hoạt động bình thường</span>
          </div>
        </div>
      </div>

      <div className="staff-card">
        <div className="staff-card-header">
          <div>
            <h3 className="staff-card-title">Đề xuất khóa tài khoản chờ quyết định</h3>
            {queue && queue.tongSo > 0 && (
              <p className="staff-card-subtitle">Hiển thị {queue.noiDung.length} trong {queue.tongSo} phiếu</p>
            )}
          </div>
          <div className="staff-header-actions">
            <button type="button" className="staff-btn staff-btn-outline staff-btn-sm"
              disabled={loading} onClick={() => setRefresh((n) => n + 1)}>
              {failed ? "Thử lại" : "Làm mới"}
            </button>
            <Link to={lockQueueUrl} className="staff-btn staff-btn-dark staff-btn-sm">Xem tất cả →</Link>
          </div>
        </div>
        <div className="staff-table-wrap">
          {failed ? (
            <p role="alert" style={{ textAlign: "center" }}>Không tải được danh sách đề xuất khóa.</p>
          ) : !queue ? (
            <p role="status" style={{ textAlign: "center" }}>Đang tải đề xuất khóa…</p>
          ) : queue.noiDung.length === 0 ? (
            <p style={{ textAlign: "center" }}>Không có đề xuất khóa nào đang chờ duyệt.</p>
          ) : (
            <table className="staff-table">
              <thead>
                <tr>
                  <th>Tài khoản bị đề xuất</th>
                  <th>Kiểm duyệt viên</th>
                  <th>Lý do đề xuất</th>
                  <th>Số tin vi phạm</th>
                  <th>Ngày gửi</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {queue.noiDung.map((item) => (
                  <tr key={item.id}>
                    <td>
                      <strong>{item.taiKhoanBiDeXuat.hoTen}</strong>
                      <div>{item.taiKhoanBiDeXuat.email}</div>
                    </td>
                    <td>{item.nguoiDeXuatHoTen || item.nguoiDeXuatId}</td>
                    <td style={{ overflowWrap: "anywhere" }}>{item.lyDoDeXuat}</td>
                    <td>{item.canCu.soTinViPham}</td>
                    <td>{new Date(item.taoLuc).toLocaleString("vi-VN")}</td>
                    <td>
                      <Link to={`${lockQueueUrl}&phieu=${encodeURIComponent(item.id)}`}
                        className="staff-btn staff-btn-dark staff-btn-sm">
                        Xem phiếu
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      </div>

      {/* Lối tắt phân hệ Quản trị viên */}
      <div
        style={{
          display: "grid",
          gridTemplateColumns: "repeat(3, minmax(0, 1fr))",
          gap: "1rem",
        }}
      >
        <div className="staff-card" style={{ marginBottom: 0, padding: "1.25rem" }}>
          <span className="staff-badge blue">Báo cáo & Số liệu</span>
          <h3 style={{ margin: "0.6rem 0 0.35rem", fontSize: "1rem" }}>Thống kê & Phân tích đa tiêu chí</h3>
          <p style={{ fontSize: "0.84rem", color: "#64748b", margin: "0 0 1rem", lineHeight: 1.5 }}>
            Lọc doanh thu nạp ví, mua gói đẩy tin, tiền bồi hoàn và thống kê trạng thái tin đăng theo khoảng thời gian, khu vực, loại hình BĐS.
          </p>
          <Link to="/admin/thong-ke" className="staff-btn staff-btn-outline staff-btn-sm" style={{ textDecoration: "none" }}>
            Mở bảng thống kê →
          </Link>
        </div>

        <div className="staff-card" style={{ marginBottom: 0, padding: "1.25rem" }}>
          <span className="staff-badge green">Nhân sự & Người dùng</span>
          <h3 style={{ margin: "0.6rem 0 0.35rem", fontSize: "1rem" }}>Quản lý Tài khoản & Phân quyền</h3>
          <p style={{ fontSize: "0.84rem", color: "#64748b", margin: "0 0 1rem", lineHeight: 1.5 }}>
            Cấp quyền Kiểm duyệt viên / Quản trị viên, khóa tài khoản vi phạm và mở khóa kháng cáo.
          </p>
          <Link to="/admin/tai-khoan" className="staff-btn staff-btn-outline staff-btn-sm" style={{ textDecoration: "none" }}>
            Quản lý tài khoản →
          </Link>
        </div>

        <div className="staff-card" style={{ marginBottom: 0, padding: "1.25rem" }}>
          <span className="staff-badge slate">Tài chính & Giám sát</span>
          <h3 style={{ margin: "0.6rem 0 0.35rem", fontSize: "1rem" }}>Đối soát, Khiếu nại & Nhật ký</h3>
          <p style={{ fontSize: "0.84rem", color: "#64748b", margin: "0 0 1rem", lineHeight: 1.5 }}>
            Kiểm tra phiên đối soát 02:00 sáng, điều chỉnh số dư ví, giải quyết khiếu nại và tra cứu lịch sử hoạt động hệ thống.
          </p>
          <Link to="/admin/giam-sat" className="staff-btn staff-btn-outline staff-btn-sm" style={{ textDecoration: "none" }}>
            Xem nhật ký giám sát →
          </Link>
        </div>
      </div>
    </div>
  );
}
