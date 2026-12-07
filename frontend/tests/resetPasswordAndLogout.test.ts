import test from "node:test";
import assert from "node:assert/strict";
import { runWithAuthCookieLock } from "../src/services/authCookieLock.ts";
import {
  createResetPasswordAndLogout,
  RESET_LOGOUT_INCOMPLETE_MESSAGE,
  type ResetPasswordFlowAuthState,
} from "../src/services/passwordResetFlow.ts";
import type { DatLaiKetQua } from "../src/types/auth.ts";

const SUCCESS_RESULT: DatLaiKetQua = {
  trangThai: "da_dat_lai_mat_khau",
  thongDiep: "Đã đặt lại mật khẩu và thu hồi các phiên cũ. Hãy đăng nhập lại.",
  canDangNhapLai: true,
};

function createHarness(options: {
  authState: ResetPasswordFlowAuthState;
  logoutError?: Error;
  probeResult?: "active" | "unauthorized" | "error";
}) {
  let logoutCalls = 0;
  let clearAuthCalls = 0;
  let clearAuthNoticeCalls = 0;
  let clearCsrfCalls = 0;
  let probeCalls = 0;

  const resetPasswordAndLogout = createResetPasswordAndLogout({
    runWithLock: runWithAuthCookieLock,
    resetPassword: async () => SUCCESS_RESULT,
    performLogout: async () => {
      logoutCalls += 1;
      if (options.logoutError) {
        throw options.logoutError;
      }
    },
    probeSessionActive: async () => {
      probeCalls += 1;
      return options.probeResult ?? "unauthorized";
    },
    getAuthState: () => options.authState,
    clearAuth: () => {
      clearAuthCalls += 1;
    },
    clearAuthNotice: () => {
      clearAuthNoticeCalls += 1;
    },
    clearCsrfToken: () => {
      clearCsrfCalls += 1;
    },
  });

  return {
    resetPasswordAndLogout,
    getCounts: () => ({
      logoutCalls,
      clearAuthCalls,
      clearAuthNoticeCalls,
      clearCsrfCalls,
      probeCalls,
    }),
  };
}

test("đường lỗi logout(): reset thành công nhưng logout thất bại -> không retry ngầm, trả logoutSucceeded=false", async () => {
  const harness = createHarness({
    authState: { isAuthenticated: true, userEmail: "user.a@example.com" },
    logoutError: new Error("Network timeout"),
  });

  const outcome = await harness.resetPasswordAndLogout({
    email: "user.a@example.com",
    otp: "123456",
    matKhauMoi: "NewPass123!",
  });

  assert.equal(outcome.result, SUCCESS_RESULT);
  assert.equal(outcome.logoutAttempted, true);
  assert.equal(outcome.logoutSucceeded, false);
  assert.equal(outcome.sessionCleared, false);
  assert.ok(RESET_LOGOUT_INCOMPLETE_MESSAGE.includes("Chưa hoàn tất đăng xuất"));
  assert.deepEqual(harness.getCounts(), {
    logoutCalls: 1,
    clearAuthCalls: 0,
    clearAuthNoticeCalls: 0,
    clearCsrfCalls: 0,
    probeCalls: 0,
  });
});

test("cùng tài khoản A đang đăng nhập: reset cho A gọi logout() và dọn trạng thái auth client", async () => {
  const harness = createHarness({
    authState: { isAuthenticated: true, userEmail: "User.A@example.com" },
  });

  const outcome = await harness.resetPasswordAndLogout({
    email: "user.a@example.com",
    otp: "123456",
    matKhauMoi: "NewPass123!",
  });

  assert.equal(outcome.logoutAttempted, true);
  assert.equal(outcome.logoutSucceeded, true);
  assert.equal(outcome.sessionCleared, true);
  assert.deepEqual(harness.getCounts(), {
    logoutCalls: 1,
    clearAuthCalls: 1,
    clearAuthNoticeCalls: 1,
    clearCsrfCalls: 1,
    probeCalls: 0,
  });
});

test("khác tài khoản (B đang đăng nhập, reset cho A): không gọi logout() và giữ nguyên phiên B", async () => {
  const harness = createHarness({
    authState: { isAuthenticated: true, userEmail: "user.b@example.com" },
  });

  const outcome = await harness.resetPasswordAndLogout({
    email: "user.a@example.com",
    otp: "123456",
    matKhauMoi: "NewPass123!",
  });

  assert.equal(outcome.logoutAttempted, false);
  assert.equal(outcome.logoutSucceeded, true);
  assert.equal(outcome.sessionCleared, false);
  assert.deepEqual(harness.getCounts(), {
    logoutCalls: 0,
    clearAuthCalls: 0,
    clearAuthNoticeCalls: 0,
    clearCsrfCalls: 0,
    probeCalls: 0,
  });
});

test("luồng tokenHash không kèm email khi đang đăng nhập: /me=active giữ phiên B, /me=unauthorized gọi logout()", async () => {
  const otherAccountHarness = createHarness({
    authState: { isAuthenticated: true, userEmail: "user.b@example.com" },
    probeResult: "active",
  });
  const otherOutcome = await otherAccountHarness.resetPasswordAndLogout({
    tokenHash: "recovery-hash-for-a",
    matKhauMoi: "NewPass123!",
  });
  assert.equal(otherOutcome.logoutAttempted, false);
  assert.equal(otherOutcome.logoutSucceeded, true);
  assert.equal(otherOutcome.sessionCleared, false);
  assert.equal(otherAccountHarness.getCounts().logoutCalls, 0);

  const sameAccountHarness = createHarness({
    authState: { isAuthenticated: true, userEmail: "user.a@example.com" },
    probeResult: "unauthorized",
  });
  const sameOutcome = await sameAccountHarness.resetPasswordAndLogout({
    tokenHash: "recovery-hash-for-a",
    matKhauMoi: "NewPass123!",
  });
  assert.equal(sameOutcome.logoutAttempted, true);
  assert.equal(sameOutcome.logoutSucceeded, true);
  assert.equal(sameOutcome.sessionCleared, true);
  assert.equal(sameAccountHarness.getCounts().logoutCalls, 1);
  assert.equal(sameAccountHarness.getCounts().clearAuthCalls, 1);
});

test("runWithAuthCookieLock tuần tự hóa các thao tác đồng thời kể cả khi task trước lỗi", async () => {
  const events: string[] = [];

  const first = runWithAuthCookieLock(async () => {
    events.push("t1:start");
    await new Promise((resolve) => setTimeout(resolve, 25));
    events.push("t1:fail");
    throw new Error("boom");
  }).catch(() => "caught");

  const second = runWithAuthCookieLock(async () => {
    events.push("t2:start");
    events.push("t2:end");
    return "ok";
  });

  const [r1, r2] = await Promise.all([first, second]);
  assert.equal(r1, "caught");
  assert.equal(r2, "ok");
  assert.deepEqual(events, ["t1:start", "t1:fail", "t2:start", "t2:end"]);
});
