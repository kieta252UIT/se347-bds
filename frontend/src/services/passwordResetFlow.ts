import type { DatLaiKetQua, DatLaiMatKhauPayload } from "../types/auth.ts";

export const RESET_LOGOUT_INCOMPLETE_MESSAGE =
  "Mật khẩu đã được đặt lại. Chưa hoàn tất đăng xuất ở trình duyệt này; hãy kiểm tra tài khoản hiện tại rồi chủ động đăng xuất nếu cần.";

export interface ResetPasswordAndLogoutResult {
  result: DatLaiKetQua;
  logoutAttempted: boolean;
  logoutSucceeded: boolean;
  sessionCleared: boolean;
}

export interface ResetPasswordFlowAuthState {
  isAuthenticated: boolean;
  userEmail: string | null;
}

export interface ResetPasswordAndLogoutDeps {
  runWithLock: <T>(task: () => Promise<T>) => Promise<T>;
  resetPassword: (payload: DatLaiMatKhauPayload) => Promise<DatLaiKetQua>;
  performLogout: () => Promise<void>;
  probeSessionActive: () => Promise<"active" | "unauthorized" | "error">;
  getAuthState: () => ResetPasswordFlowAuthState;
  clearAuth: () => void;
  clearAuthNotice: () => void;
  clearCsrfToken: () => void;
}

export function resolvePasswordResetErrorMessage(err: unknown, fallback: string): string {
  const errObj = err as { code?: string; maLoi?: string; message?: string; thongDiep?: string; status?: number };
  const code = errObj?.code || errObj?.maLoi;
  if (code === "TAM_GIAN_DOAN" || errObj?.status === 503) {
    return (
      "Không thể xác minh mã OTP lúc này do kết nối tới máy chủ xác thực bị chậm. Vui lòng kiểm tra lại mã OTP hoặc thử lại sau ít giây."
    );
  }
  if (code === "DAT_LAI_DANG_XU_LY") {
    return (
      errObj?.thongDiep ||
      errObj?.message ||
      "Thao tác đặt lại mật khẩu của tài khoản đang được xử lý. Vui lòng đợi trong giây lát."
    );
  }
  if (code === "KET_QUA_DAT_LAI_CHUA_XAC_DINH") {
    return (
      errObj?.thongDiep ||
      errObj?.message ||
      "Chưa xác định được toàn bộ kết quả đặt lại do gián đoạn kết nối. Không tự gửi lại liên tục; hãy thử lại sau khi hệ thống tự động đối chiếu (khoảng 30 giây)."
    );
  }
  if (code === "MAT_KHAU_KHONG_DAT_CHINH_SACH") {
    return (
      errObj?.thongDiep ||
      errObj?.message ||
      "Mật khẩu mới không đạt chính sách bảo mật (tối thiểu 8 ký tự, tối đa 72 bytes UTF-8)."
    );
  }
  if (code === "LIEN_KET_KHONG_HOP_LE") {
    return (
      errObj?.thongDiep ||
      errObj?.message ||
      "Mã OTP hoặc liên kết khôi phục không hợp lệ, đã hết hạn hoặc đã được sử dụng."
    );
  }
  return errObj?.thongDiep || errObj?.message || fallback;
}

/**
 * Tạo handler dùng chung cho cả ForgotPasswordModal và ForgotPasswordPage sau khi đặt lại mật khẩu.
 *
 * Tham chiếu hợp đồng (UC-29 / FR-15 / AC-15.3 / thiet-ke-phien-sprint-1.md §5.2):
 * - POST /api/auth/password/reset chỉ thu hồi toàn bộ phiên cũ của tài khoản đích (tai_khoan_id
 *   tương ứng) và trả canDangNhapLai = true; không tự xóa cookie hay đăng xuất tài khoản khác.
 * - Nếu trình duyệt đang đăng nhập đúng tài khoản vừa đặt lại mật khẩu (hoặc chưa đăng nhập
 *   nhưng có thể còn cookie cũ), gọi POST /api/auth/logout để xóa cookie HttpOnly và đồng bộ
 *   trạng thái client về khách.
 * - Nếu trình duyệt đang đăng nhập tài khoản khác (B != A), giữ nguyên phiên của B.
 */
export function createResetPasswordAndLogout(deps: ResetPasswordAndLogoutDeps) {
  return async function resetPasswordAndLogout(
    payload: DatLaiMatKhauPayload
  ): Promise<ResetPasswordAndLogoutResult> {
    return deps.runWithLock(async () => {
      const result = await deps.resetPassword(payload);

      const authState = deps.getAuthState();
      const targetEmail = payload.email?.trim().toLowerCase() || null;
      const currentEmail = authState.userEmail?.trim().toLowerCase() || null;

      if (authState.isAuthenticated && currentEmail && targetEmail && currentEmail !== targetEmail) {
        return {
          result,
          logoutAttempted: false,
          logoutSucceeded: true,
          sessionCleared: false,
        };
      }

      if (authState.isAuthenticated && !targetEmail) {
        const probeStatus = await deps.probeSessionActive();
        if (probeStatus === "active") {
          return {
            result,
            logoutAttempted: false,
            logoutSucceeded: true,
            sessionCleared: false,
          };
        }
        if (probeStatus === "error") {
          return {
            result,
            logoutAttempted: true,
            logoutSucceeded: false,
            sessionCleared: false,
          };
        }
      }

      try {
        await deps.performLogout();
      } catch {
        // Reset đã thành công; không retry ngầm vì browser có thể đã chuyển
        // sang trạng thái khác trong lúc request logout gặp lỗi.
        return {
          result,
          logoutAttempted: true,
          logoutSucceeded: false,
          sessionCleared: false,
        };
      }

      deps.clearAuth();
      deps.clearAuthNotice();
      deps.clearCsrfToken();

      return {
        result,
        logoutAttempted: true,
        logoutSucceeded: true,
        sessionCleared: true,
      };
    });
  };
}
