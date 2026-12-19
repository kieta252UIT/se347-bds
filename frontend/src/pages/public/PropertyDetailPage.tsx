import { useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { useAuth } from "@/hooks/useAuth";
import { ReportListingModal } from "@/components/property/ReportListingModal";
import { GalleryImage } from "@/components/property/GalleryImage";
import { searchService } from "@/services/searchService";
import { favoriteService } from "@/services/favoriteService";
import { listingService } from "@/services/listingService";
import { API_BASE_URL } from "@/services/api";
import type { ServerListingResponse } from "@/types/listing";
import type { TinCongKhaiDto } from "@/types/search";
import {
  formatDienTichM2,
  formatDonViGiaLabel,
  formatGiaGocVaDonVi,
  formatGiaQuyDoi,
  formatLoaiBdsLabel,
  formatLoaiGiaoDichLabel,
} from "@/utils/priceFormatter";
import "./property-detail-page.css";

// Cuộn riêng dải ảnh thu nhỏ, giữ nguyên vị trí đọc của trang.
function centerThumbnail(button: HTMLButtonElement | null) {
  const strip = button?.parentElement;
  if (!button || !strip || strip.scrollWidth <= strip.clientWidth) return;
  strip.scrollTo({ left: button.offsetLeft + (button.offsetWidth - strip.clientWidth) / 2 });
}

const ownerStatuses: Record<string, string> = {
  cho_kiem_duyet: "Chờ kiểm duyệt",
  da_duyet: "Đã duyệt",
  bi_tu_choi: "Bị từ chối",
  da_xoa: "Đã xóa",
  bi_go_vi_pham: "Đã gỡ do vi phạm",
};

function ownerDetail(item: ServerListingResponse) {
  return {
    id: item.id,
    trangThai: item.trangThai,
    ngayDang: item.ngayDang,
    lyDo: item.lyDoTuChoi || item.lyDoNgungHienThi,
    noiDung: {
      ...item,
      giaQuyDoiHienThi: null,
      anh: item.anhIds.map((id, index) => ({
        id,
        thuTu: index + 1,
        duongDanDoc: `${API_BASE_URL}/images/${encodeURIComponent(id)}/content`,
      })),
    },
  };
}

function formatDateTimeVi(isoString: string | null): string {
  if (!isoString) return "Chưa công khai";
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) return isoString;
  return new Intl.DateTimeFormat("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  }).format(date);
}

export function PropertyDetailPage() {
  const { id, ownerId } = useParams();
  const { user } = useAuth();
  const listingId = ownerId ?? id ?? "";
  return <ListingDetail key={`${ownerId ? user?.id : "public"}:${listingId}`} id={listingId} ownerView={!!ownerId} />;
}

function ListingDetail({ id, ownerView }: { id: string; ownerView: boolean }) {
  const navigate = useNavigate();
  const { isAuthenticated, isUser, user, isLoading: checkingSession } = useAuth();
  const [listing, setListing] = useState<TinCongKhaiDto | ReturnType<typeof ownerDetail> | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const validId = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(id);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [activeImageIdx, setActiveImageIdx] = useState<number>(0);
  const [isLightboxOpen, setIsLightboxOpen] = useState<boolean>(false);
  const [isFavorite, setIsFavorite] = useState<boolean>(false);
  const [dangTaiYeuThich, setDangTaiYeuThich] = useState(false);
  const [loiYeuThich, setLoiYeuThich] = useState(false);
  const [luotTaiYeuThich, setLuotTaiYeuThich] = useState(0);
  const [isTogglingFav, setIsTogglingFav] = useState<boolean>(false);
  const [copiedPhone, setCopiedPhone] = useState<boolean>(false);
  // Ảnh thu nhỏ và khung bản đồ chờ ảnh chính tải xong để không tranh băng thông với nó (NFR-02).
  const [anhChinhDaTai, setAnhChinhDaTai] = useState<boolean>(false);

  useEffect(() => {
    if (!validId) {
      setIsLoading(false);
      return;
    }
    const request = new AbortController();
    const load = ownerView
      ? listingService.getMyListing(id, request.signal).then(ownerDetail)
      : searchService.getPublicListingDetail(id, request.signal);

    load.then((data) => {
      if (!request.signal.aborted) setListing(data);
    }).catch((err: unknown) => {
      if (request.signal.aborted) return;
      const status = (err as { status?: number })?.status;
      if (status !== 404) {
        setErrorMsg(status === 403
          ? "Bạn không có quyền xem tin này."
          : "Không thể tải thông tin bất động sản lúc này. Vui lòng thử lại sau.");
      }
    }).finally(() => {
      if (!request.signal.aborted) setIsLoading(false);
    });
    return () => request.abort();
  }, [id, ownerView, validId]);

  useEffect(() => {
    if (listing && !ownerView && isUser && user?.emailDaXacMinh) {
      void searchService.recordListingView(id).catch((err) => {
        console.warn("Không thể ghi nhận lượt xem tin:", err);
      });
    }
  }, [id, listing, ownerView, isUser, user?.emailDaXacMinh]);

  // Kiểm tra trạng thái đã lưu trong danh sách yêu thích (đọc đủ các trang ngoài 50 mục đầu - M14)
  useEffect(() => {
    if (!isUser || ownerView || !validId) return;
    let active = true;
    setIsFavorite(false);
    setLoiYeuThich(false);
    setDangTaiYeuThich(true);
    favoriteService
      .getAllFavoriteIds()
      .then((favoriteIds) => {
        if (!active) return;
        setIsFavorite(favoriteIds.includes(id));
      })
      .catch(() => {
        if (active) setLoiYeuThich(true);
      })
      .finally(() => {
        if (active) setDangTaiYeuThich(false);
      });
    return () => {
      active = false;
    };
  }, [isUser, user?.id, id, validId, ownerView, luotTaiYeuThich]);

  const images = useMemo(() => {
    return [...(listing?.noiDung.anh ?? [])].sort((a, b) => a.thuTu - b.thuTu);
  }, [listing]);

  useEffect(() => {
    if (!isLightboxOpen) return;

    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setIsLightboxOpen(false);
      } else if (e.key === "ArrowLeft" && images.length > 1) {
        setActiveImageIdx((curr) =>
          curr === 0 ? images.length - 1 : curr - 1
        );
      } else if (e.key === "ArrowRight" && images.length > 1) {
        setActiveImageIdx((curr) =>
          curr === images.length - 1 ? 0 : curr + 1
        );
      }
    };

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    window.addEventListener("keydown", handleKeyDown);

    return () => {
      document.body.style.overflow = previousOverflow;
      window.removeEventListener("keydown", handleKeyDown);
    };
  }, [isLightboxOpen, images.length]);

  const handleToggleFavorite = async () => {
    if (!listing || ownerView) return;

    if (!isAuthenticated) {
      navigate("/dang-nhap", {
        state: { from: { pathname: `/tin-dang/${listing.id}` } },
      });
      return;
    }

    if (isTogglingFav) return;
    const nextState = !isFavorite;
    setIsFavorite(nextState);
    setIsTogglingFav(true);

    try {
      if (nextState) {
        await favoriteService.addFavorite(listing.id);
      } else {
        await favoriteService.removeFavorite(listing.id);
      }
    } catch {
      setIsFavorite(!nextState);
    } finally {
      setIsTogglingFav(false);
    }
  };

  const handleCopyPhone = async (phone: string) => {
    try {
      await navigator.clipboard.writeText(phone);
      setCopiedPhone(true);
      window.setTimeout(() => setCopiedPhone(false), 2500);
    } catch {
      setCopiedPhone(false);
    }
  };

  if (isLoading) {
    return (
      <div className="pdp-container">
        <div
          className="pdp-card"
          style={{ textAlign: "center", padding: "48px 24px" }}
        >
          <p style={{ margin: 0, color: "#5c7268", fontSize: "15px" }}>
            Đang tải thông tin chi tiết bất động sản...
          </p>
        </div>
      </div>
    );
  }

  if (!listing) {
    return (
      <div className="pdp-container">
        <div
          className="pdp-card"
          style={{ textAlign: "center", padding: "54px 24px" }}
        >
          <h2 style={{ margin: "0 0 10px", color: "#142c23" }}>
            {errorMsg
              ? "Không thể tải dữ liệu"
              : "Không tìm thấy tin đăng"}
          </h2>
          <p
            style={{
              margin: "0 auto 22px",
              maxWidth: "520px",
              color: "#647a70",
              fontSize: "14px",
              lineHeight: 1.6,
            }}
          >
            {errorMsg ||
              (ownerView ? "Tin không tồn tại hoặc không thuộc tài khoản của bạn." :
                "Tin đăng này không tồn tại hoặc hiện không hiển thị công khai.")}
          </p>
          <Link to={ownerView ? "/quan-ly-tin" : "/tim-kiem"} className="pdp-back-btn">
            {ownerView ? "← Quay lại quản lý tin" : "← Quay lại trang tìm kiếm"}
          </Link>
        </div>
      </div>
    );
  }

  const { noiDung } = listing;
  const lienHe = "lienHe" in listing ? listing.lienHe : user;
  const originalPriceText = formatGiaGocVaDonVi(
    noiDung.giaGoc,
    noiDung.donViGia
  );
  const convertedPriceText = formatGiaQuyDoi(noiDung.giaQuyDoiHienThi);
  const activeImage = images[activeImageIdx] || images[0];
  const latNum = Number(noiDung.viDo);
  const lngNum = Number(noiDung.kinhDo);
  const googleMapsUrl = `https://www.google.com/maps?q=${latNum},${lngNum}`;
  const ownerName = lienHe?.hoTen?.trim() || "Chủ sở hữu bất động sản";
  const ownerPhone = lienHe?.soDienThoai?.trim() || null;
  const ownerInitial = ownerName.charAt(0).toUpperCase();

  return (
    <div className="pdp-container">
      <div className="pdp-top-nav">
        <button
          type="button"
          className="pdp-back-btn"
          onClick={() => navigate(-1)}
        >
          <svg
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <path d="M19 12H5m6-6-6 6 6 6" />
          </svg>
          Quay lại
        </button>

        <nav className="pdp-breadcrumb" aria-label="Đường dẫn điều hướng">
          <Link to="/">Trang chủ</Link>
          <span>/</span>
          {ownerView ? <Link to="/quan-ly-tin">Quản lý tin</Link> : <Link to="/tim-kiem">Tìm kiếm</Link>}
          <span>/</span>
          <span>{formatLoaiBdsLabel(noiDung.loaiBds)}</span>
        </nav>
      </div>

      {/* Khu vực bộ sưu tập ảnh (lazy loading) */}
      {activeImage && <section className="pdp-gallery" aria-label="Hình ảnh bất động sản">
        <div
          className="pdp-main-image-wrap"
          onClick={() => setIsLightboxOpen(true)}
          role="button"
          tabIndex={0}
          onKeyDown={(e) => {
            if (e.key === "Enter" || e.key === " ") {
              e.preventDefault();
              setIsLightboxOpen(true);
            }
          }}
          aria-label="Nhấn để phóng to xem toàn bộ hình ảnh"
          title="Nhấn vào hình để xem đầy đủ"
          style={{ cursor: "zoom-in" }}
        >
          <GalleryImage
            src={activeImage.duongDanDoc}
            alt={`${noiDung.tieuDe} - Ảnh ${activeImageIdx + 1}`}
            className="pdp-main-image"
            fetchPriority="high"
            onLoad={() => setAnhChinhDaTai(true)}
            onError={() => setAnhChinhDaTai(true)}
          />

          <div className="pdp-gallery-badges">
            <span className="pdp-badge pdp-badge-primary">
              {formatLoaiGiaoDichLabel(noiDung.loaiGiaoDich)}
            </span>
            <span className="pdp-badge pdp-badge-secondary">
              {formatLoaiBdsLabel(noiDung.loaiBds)}
            </span>
          </div>

          {images.length > 1 && (
            <>
              <button
                type="button"
                className="pdp-gallery-nav-btn prev"
                onClick={(e) => {
                  e.stopPropagation();
                  setActiveImageIdx((curr) =>
                    curr === 0 ? images.length - 1 : curr - 1
                  );
                }}
                aria-label="Ảnh trước"
              >
                ‹
              </button>
              <button
                type="button"
                className="pdp-gallery-nav-btn next"
                onClick={(e) => {
                  e.stopPropagation();
                  setActiveImageIdx((curr) =>
                    curr === images.length - 1 ? 0 : curr + 1
                  );
                }}
                aria-label="Ảnh tiếp theo"
              >
                ›
              </button>
            </>
          )}

          <span className="pdp-image-counter">
            🔍 Xem đầy đủ • {activeImageIdx + 1} / {images.length} ảnh
          </span>
        </div>

        {images.length > 1 && (
          <div
            className="pdp-thumb-row"
            role="tablist"
            aria-label="Chọn ảnh xem chi tiết"
          >
            {images.map((img, idx) => (
              <button
                key={img.id}
                ref={idx === activeImageIdx ? centerThumbnail : null}
                type="button"
                className={`pdp-thumb-btn ${
                  idx === activeImageIdx ? "active" : ""
                }`}
                onClick={() => setActiveImageIdx(idx)}
                aria-label={`Xem ảnh ${idx + 1}`}
                aria-selected={idx === activeImageIdx}
              >
                {anhChinhDaTai && (
                  <img
                    src={img.duongDanDoc}
                    alt={`Ảnh thu nhỏ ${idx + 1}`}
                    loading="lazy"
                  />
                )}
              </button>
            ))}
          </div>
        )}
      </section>}

      <div className="pdp-grid">
        {/* Cột trái: Thông tin chi tiết, giá gốc, giá quy đổi, mô tả và vị trí */}
        <div className="pdp-main">
          <section className="pdp-card">
            {"lyDo" in listing && (
              <div className="pdp-owner-status">
                <strong>{ownerStatuses[listing.trangThai] ?? listing.trangThai}</strong>
                {" · Phiên bản "}{noiDung.soPhienBan}
                {listing.lyDo && <p>{listing.lyDo}</p>}
              </div>
            )}
            <h1 className="pdp-title">{noiDung.tieuDe}</h1>
            <p className="pdp-address-line">
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.9"
                strokeLinecap="round"
                strokeLinejoin="round"
                aria-hidden="true"
              >
                <path d="M20 10c0 5-8 11-8 11S4 15 4 10a8 8 0 1 1 16 0Z" />
                <circle cx="12" cy="10" r="2.5" />
              </svg>
              <span>
                {noiDung.diaChi} • <strong>{noiDung.khuVuc}</strong>
              </span>
            </p>

            <div className="pdp-key-metrics">
              <div className="pdp-metric-box">
                <span className="pdp-metric-label">
                  Giá gốc niêm yết ({formatDonViGiaLabel(noiDung.donViGia)})
                </span>
                <strong className="pdp-metric-primary">
                  {originalPriceText}
                </strong>
                <span className="pdp-metric-sub">
                  Hình thức: {formatLoaiGiaoDichLabel(noiDung.loaiGiaoDich)}
                </span>
              </div>

              <div className="pdp-metric-box">
                <span className="pdp-metric-label">Giá quy đổi tham chiếu</span>
                <strong className="pdp-metric-primary">
                  {convertedPriceText
                    ? `≈ ${convertedPriceText}`
                    : originalPriceText}
                </strong>
                <span className="pdp-metric-sub">
                  {noiDung.giaQuyDoiHienThi?.chuThich ||
                    "Giá quy đổi tham khảo; không dùng để lọc."}
                </span>
              </div>

              <div className="pdp-metric-box">
                <span className="pdp-metric-label">Diện tích sử dụng</span>
                <strong className="pdp-metric-primary">
                  {formatDienTichM2(noiDung.dienTichM2)}
                </strong>
                <span className="pdp-metric-sub">
                  Phân loại: {formatLoaiBdsLabel(noiDung.loaiBds)}
                </span>
              </div>
            </div>
          </section>

          <section className="pdp-card">
            <h2 className="pdp-section-title">Mô tả chi tiết</h2>
            <p className="pdp-description">{noiDung.moTa}</p>
          </section>

          <section className="pdp-card">
            <h2 className="pdp-section-title">Thông số bất động sản</h2>
            <div className="pdp-specs-grid">
              <div className="pdp-spec-item">
                <span>Loại giao dịch</span>
                <strong>{formatLoaiGiaoDichLabel(noiDung.loaiGiaoDich)}</strong>
              </div>
              <div className="pdp-spec-item">
                <span>Loại bất động sản</span>
                <strong>{formatLoaiBdsLabel(noiDung.loaiBds)}</strong>
              </div>
              <div className="pdp-spec-item">
                <span>Diện tích</span>
                <strong>{formatDienTichM2(noiDung.dienTichM2)}</strong>
              </div>
              <div className="pdp-spec-item">
                <span>Đơn vị giá gốc</span>
                <strong>{formatDonViGiaLabel(noiDung.donViGia)}</strong>
              </div>
              <div className="pdp-spec-item">
                <span>Khu vực hành chính</span>
                <strong>{noiDung.khuVuc}</strong>
              </div>
              <div className="pdp-spec-item">
                <span>{ownerView ? "Ngày đăng tin" : "Ngày đăng công khai"}</span>
                <strong>{formatDateTimeVi(listing.ngayDang)}</strong>
              </div>
            </div>
          </section>

          <section className="pdp-card">
            <div className="pdp-map-header">
              <div>
                <h2
                  className="pdp-section-title"
                  style={{ marginBottom: "4px" }}
                >
                  Vị trí trên bản đồ
                </h2>
                <span style={{ color: "#687e74", fontSize: "12.5px" }}>
                  Tọa độ GPS: {noiDung.viDo}, {noiDung.kinhDo}
                </span>
              </div>
              <a
                href={googleMapsUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="pdp-ext-map-link"
              >
                Mở trên Google Maps ↗
              </a>
            </div>

            <iframe
              title="Bản đồ vị trí bất động sản"
              className="pdp-map-frame"
              loading="lazy"
              src={
                anhChinhDaTai || images.length === 0
                  ? `https://www.openstreetmap.org/export/embed.html?bbox=${
                      lngNum - 0.008
                    }%2C${latNum - 0.006}%2C${lngNum + 0.008}%2C${
                      latNum + 0.006
                    }&layer=mapnik&marker=${latNum}%2C${lngNum}`
                  : undefined
              }
            />
          </section>
        </div>

        {/* Cột phải: Thẻ liên hệ chủ tin & Lưu yêu thích */}
        <aside className="pdp-sidebar" aria-label="Thông tin liên hệ chủ tin">
          <div className="pdp-contact-card">
            <div className="pdp-owner-row">
              <div className="pdp-owner-avatar" aria-hidden="true">
                {ownerInitial}
              </div>
              <div className="pdp-owner-info">
                <small>Người đăng tin</small>
                <strong>{ownerName}</strong>
                {listing.trangThai === "da_duyet" && <span className="pdp-owner-verified">✓ Tin đã kiểm duyệt</span>}
              </div>
            </div>

            <div className="pdp-contact-actions">
              {ownerPhone ? (
                <>
                  <a
                    href={`tel:${ownerPhone}`}
                    className="pdp-phone-call-btn"
                  >
                    <svg
                      viewBox="0 0 24 24"
                      width="18"
                      height="18"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="2"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      aria-hidden="true"
                    >
                      <path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72c.127.96.361 1.903.7 2.81a2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45c.907.339 1.85.573 2.81.7A2 2 0 0 1 22 16.92Z" />
                    </svg>
                    Gọi ngay: {ownerPhone}
                  </a>

                  <button
                    type="button"
                    className="pdp-copy-phone-btn"
                    onClick={() => handleCopyPhone(ownerPhone)}
                  >
                    {copiedPhone
                      ? "✓ Đã sao chép số điện thoại"
                      : "Sao chép số điện thoại"}
                  </button>
                </>
              ) : (
                <div
                  style={{
                    padding: "12px",
                    borderRadius: "10px",
                    background: "#f6faf8",
                    color: "#576e64",
                    fontSize: "13px",
                    textAlign: "center",
                  }}
                >
                  Chủ tin chưa cập nhật số điện thoại liên hệ công khai.
                </div>
              )}

              {!checkingSession && !ownerView && (!isAuthenticated || isUser) && (
                <>
                  <button
                    type="button"
                    className={`pdp-fav-action-btn ${
                      isFavorite ? "favorited" : ""
                    }`}
                    onClick={handleToggleFavorite}
                    disabled={isTogglingFav || dangTaiYeuThich || loiYeuThich}
                    aria-pressed={isFavorite}
                  >
                    <svg
                      viewBox="0 0 24 24"
                      width="18"
                      height="18"
                      fill={isFavorite ? "currentColor" : "none"}
                      stroke="currentColor"
                      strokeWidth="1.9"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      aria-hidden="true"
                    >
                      <path d="M20.8 8.5c0 5.5-8.8 10.4-8.8 10.4S3.2 14 3.2 8.5A4.3 4.3 0 0 1 11 6l1 1.2L13 6a4.3 4.3 0 0 1 7.8 2.5Z" />
                    </svg>
                    {isFavorite
                      ? "Đã lưu vào tin yêu thích (Bỏ lưu)"
                      : "Lưu vào danh sách yêu thích"}
                  </button>
                  {loiYeuThich && (
                    <p role="alert">
                      Chưa đọc được danh sách tin đã lưu.{" "}
                      <button type="button" onClick={() => setLuotTaiYeuThich((luot) => luot + 1)}>Thử lại</button>
                    </p>
                  )}
                  <ReportListingModal
                    key={`${listing.id}:${user?.id ?? "guest"}`}
                    listingId={String(listing.id)}
                    listingTitle={noiDung.tieuDe}
                    onOpen={() => {
                      if (isAuthenticated) return true;
                      navigate("/dang-nhap", {
                        state: { from: { pathname: `/tin-dang/${listing.id}` } },
                      });
                      return false;
                    }}
                  />
                </>
              )}
            </div>

            <div className="pdp-safety-note">
              <strong>Lưu ý giao dịch an toàn:</strong> Đối chiếu giấy tờ pháp
              lý và hiện trạng thực tế của bất động sản trước khi đặt cọc.
            </div>
          </div>
        </aside>
      </div>

      {/* Lightbox xem đầy đủ hình ảnh */}
      {isLightboxOpen && activeImage && (
        <div
          className="pdp-lightbox-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Xem đầy đủ hình ảnh bất động sản"
          onClick={() => setIsLightboxOpen(false)}
        >
          <div
            className="pdp-lightbox-topbar"
            onClick={(e) => e.stopPropagation()}
          >
            <span className="pdp-lightbox-counter">
              Ảnh {activeImageIdx + 1} / {images.length} — {noiDung.tieuDe}
            </span>
            <button
              type="button"
              className="pdp-lightbox-close"
              onClick={() => setIsLightboxOpen(false)}
              aria-label="Đóng trình xem ảnh"
            >
              ✕
            </button>
          </div>

          <div
            className="pdp-lightbox-stage"
            onClick={(e) => e.stopPropagation()}
          >
            {images.length > 1 && (
              <button
                type="button"
                className="pdp-lightbox-nav prev"
                onClick={() =>
                  setActiveImageIdx((curr) =>
                    curr === 0 ? images.length - 1 : curr - 1
                  )
                }
                aria-label="Xem hình trước"
                title="Hình trước (←)"
              >
                ‹
              </button>
            )}

            <GalleryImage
              src={activeImage.duongDanDoc}
              alt={`${noiDung.tieuDe} - Ảnh đầy đủ ${activeImageIdx + 1}`}
              className="pdp-lightbox-img"
            />

            {images.length > 1 && (
              <button
                type="button"
                className="pdp-lightbox-nav next"
                onClick={() =>
                  setActiveImageIdx((curr) =>
                    curr === images.length - 1 ? 0 : curr + 1
                  )
                }
                aria-label="Xem hình tiếp theo"
                title="Hình tiếp theo (→)"
              >
                ›
              </button>
            )}
          </div>

          {images.length > 1 && (
            <div
              className="pdp-lightbox-thumbs"
              onClick={(e) => e.stopPropagation()}
            >
              {images.map((img, idx) => (
                <button
                  key={`lb-${img.id}`}
                  ref={idx === activeImageIdx ? centerThumbnail : null}
                  type="button"
                  className={`pdp-lightbox-thumb ${
                    idx === activeImageIdx ? "active" : ""
                  }`}
                  onClick={() => setActiveImageIdx(idx)}
                  aria-label={`Chọn xem ảnh ${idx + 1}`}
                  aria-pressed={idx === activeImageIdx}
                >
                  <img src={img.duongDanDoc} alt={`Ảnh ${idx + 1}`} />
                </button>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
