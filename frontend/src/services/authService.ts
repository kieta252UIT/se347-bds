import api from "@/services/api";
import type {
  RegisterPayload,
  LoginPayload,
  VerifyEmailPayload,
  ResendVerificationPayload,
  QuenMatKhauPayload,
  DatLaiMatKhauPayload,
  GuiEmailKetQua,
  XacMinhKetQua,
  DangNhapKetQua,
} from "@/types/auth";

async function postAuth<T>(path: string, payload?: unknown): Promise<T> {
  const { data: csrf } = await api.get<{ csrfToken: string }>("/csrf");
  const { data } = await api.post<T>(path, payload, {
    headers: { "X-CSRF-Token": csrf.csrfToken },
  });
  return data;
}

/**
 * Service tập trung xử lý các API Xác thực và Phiên (FR-15 / UC-25, UC-26, UC-27)
 */
export const authService = {
  /**
   * Đăng ký tài khoản Người dùng công khai (UC-25 / POST /api/auth/register)
   */
  async register(payload: RegisterPayload): Promise<GuiEmailKetQua> {
    return postAuth<GuiEmailKetQua>("/auth/register", payload);
  },

  /**
   * Đăng nhập tạo phiên opaque và nhận cookie HttpOnly (UC-27 / POST /api/auth/login)
   */
  async login(payload: LoginPayload): Promise<DangNhapKetQua> {
    return postAuth<DangNhapKetQua>("/auth/login", payload);
  },

  /**
   * Hoàn tất xác minh email qua tokenHash từ link hoặc mã OTP (UC-26 / POST /api/auth/email/verify)
   */
  async verifyEmail(payload: VerifyEmailPayload): Promise<XacMinhKetQua> {
    return postAuth<XacMinhKetQua>("/auth/email/verify", payload);
  },

  /**
   * Yêu cầu gửi lại liên kết / email xác minh (UC-26 / POST /api/auth/email/verification-requests)
   */
  async resendVerification(payload: ResendVerificationPayload): Promise<GuiEmailKetQua> {
    return postAuth<GuiEmailKetQua>("/auth/email/verification-requests", payload);
  },

  /**
   * Đăng xuất thu hồi phiên (UC-28 / POST /api/auth/logout)
   */
  async logout(): Promise<void> {
    await postAuth<void>("/auth/logout");
  },

  /**
   * Yêu cầu gửi OTP đặt lại mật khẩu qua email (POST /api/auth/password/reset-requests)
   */
  async requestPasswordReset(payload: QuenMatKhauPayload): Promise<GuiEmailKetQua> {
    return postAuth<GuiEmailKetQua>("/auth/password/reset-requests", payload);
  },

  /**
   * Xác nhận OTP và đặt lại mật khẩu mới (POST /api/auth/password/reset)
   */
  async resetPassword(payload: DatLaiMatKhauPayload): Promise<XacMinhKetQua> {
    return postAuth<XacMinhKetQua>("/auth/password/reset", payload);
  },
};
