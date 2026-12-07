let cookieLockTail: Promise<void> = Promise.resolve();

/**
 * Tuần tự hóa các thao tác đọc/ghi cookie phiên và CSRF trên trình duyệt
 * (login, logout, checkSession, resetPasswordAndLogout) để tránh race condition
 * giữa các request đồng thời.
 */
export function runWithAuthCookieLock<T>(task: () => Promise<T>): Promise<T> {
  const current = cookieLockTail.then(task, task);
  cookieLockTail = current.then(
    () => undefined,
    () => undefined
  );
  return current;
}
