package com.realestates.backend.auth.infrastructure;

import com.realestates.backend.auth.application.SupabaseAuthPort;
import com.realestates.backend.auth.application.SupabaseAuthenticatedSession;
import com.realestates.backend.auth.application.SupabaseRefreshedSession;
import com.realestates.backend.auth.application.SupabaseRegisteredUser;
import com.realestates.backend.auth.application.SupabaseVerifiedIdentity;
import com.realestates.backend.auth.exception.EmailAlreadyExistsException;
import com.realestates.backend.auth.exception.EmailNotVerifiedException;
import com.realestates.backend.auth.exception.InvalidCredentialsException;
import com.realestates.backend.auth.exception.InvalidVerificationLinkException;
import com.realestates.backend.auth.exception.UnauthenticatedSessionException;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Adapter Auth mô phỏng trong bộ nhớ dành riêng cho cấu hình demo không dùng Supabase ngoài (app.auth.provider=in-memory).
 * Hỗ trợ đăng ký, xác minh OTP/token mẫu ("123456"), đăng nhập, làm mới phiên và đặt lại mật khẩu.
 */
@Component
@ConditionalOnProperty(name = "app.auth.provider", havingValue = "in-memory")
public class InMemorySupabaseAuthAdapter implements SupabaseAuthPort {

    private static final Logger log = LoggerFactory.getLogger(InMemorySupabaseAuthAdapter.class);
    public static final String DEMO_OTP = "123456";

    private static final class StoredAuthUser {
        final UUID supabaseUserId;
        final String email;
        volatile String password;
        final String hoTen;
        final String soDienThoai;
        volatile boolean emailVerified;
        volatile String resetMarker;
        volatile String signupTokenHash;
        volatile String recoveryTokenHash;

        StoredAuthUser(
                UUID supabaseUserId,
                String email,
                String password,
                String hoTen,
                String soDienThoai,
                boolean emailVerified
        ) {
            this.supabaseUserId = supabaseUserId;
            this.email = email;
            this.password = password;
            this.hoTen = hoTen;
            this.soDienThoai = soDienThoai;
            this.emailVerified = emailVerified;
        }
    }

    private record RefreshEntry(UUID supabaseUserId, UUID supabaseSessionId) {
    }

    private final ConcurrentMap<String, StoredAuthUser> usersByEmail = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, StoredAuthUser> usersById = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, RefreshEntry> refreshTokens = new ConcurrentHashMap<>();

    public synchronized void seedVerifiedUser(
            UUID supabaseAuthUserId,
            String email,
            String rawPassword,
            String hoTen,
            String soDienThoai
    ) {
        String normalized = normalizeEmail(email);
        StoredAuthUser user = new StoredAuthUser(
                supabaseAuthUserId,
                normalized,
                rawPassword,
                hoTen,
                soDienThoai,
                true
        );
        user.signupTokenHash = "demo-signup-" + normalized;
        user.recoveryTokenHash = "demo-recovery-" + normalized;
        usersByEmail.put(normalized, user);
        usersById.put(supabaseAuthUserId, user);
    }

    @Override
    public synchronized SupabaseRegisteredUser registerUser(
            String normalizedEmail,
            String rawPassword,
            String normalizedHoTen,
            String normalizedSoDienThoai
    ) {
        String email = normalizeEmail(normalizedEmail);
        if (usersByEmail.containsKey(email)) {
            throw new EmailAlreadyExistsException();
        }
        UUID supabaseId = UUID.randomUUID();
        StoredAuthUser created = new StoredAuthUser(
                supabaseId,
                email,
                rawPassword,
                normalizedHoTen,
                normalizedSoDienThoai,
                false
        );
        created.signupTokenHash = "demo-signup-" + email;
        usersByEmail.put(email, created);
        usersById.put(supabaseId, created);
        log.info("[DEMO-AUTH] Đã tạo tài khoản mới {}: mã OTP xác minh là {}", email, DEMO_OTP);
        return new SupabaseRegisteredUser(supabaseId, email, true);
    }

    @Override
    public void sendSignupVerificationEmail(String normalizedEmail) {
        String email = normalizeEmail(normalizedEmail);
        StoredAuthUser user = usersByEmail.get(email);
        if (user != null) {
            user.signupTokenHash = "demo-signup-" + email;
            log.info("[DEMO-AUTH] Gửi lại OTP xác minh cho {}: {}", email, DEMO_OTP);
        }
    }

    @Override
    public synchronized SupabaseVerifiedIdentity verifySignupEmailTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.isBlank()) {
            throw new InvalidVerificationLinkException("Liên kết xác minh không hợp lệ.");
        }
        String trimmed = tokenHash.trim();
        for (StoredAuthUser user : usersByEmail.values()) {
            if (trimmed.equals(user.signupTokenHash)) {
                user.emailVerified = true;
                return toVerifiedIdentity(user);
            }
        }
        throw new InvalidVerificationLinkException("Liên kết xác minh đã hết hạn hoặc không hợp lệ.");
    }

    @Override
    public synchronized SupabaseVerifiedIdentity verifySignupEmailOtp(String normalizedEmail, String sixDigitOtp) {
        String email = normalizeEmail(normalizedEmail);
        StoredAuthUser user = usersByEmail.get(email);
        if (user == null || sixDigitOtp == null) {
            throw new InvalidVerificationLinkException("Mã OTP xác minh không hợp lệ.");
        }
        String code = sixDigitOtp.trim();
        if (!DEMO_OTP.equals(code) && !code.equals(user.signupTokenHash)) {
            throw new InvalidVerificationLinkException("Mã OTP xác minh không hợp lệ. Demo chấp nhận OTP 123456.");
        }
        user.emailVerified = true;
        return toVerifiedIdentity(user);
    }

    @Override
    public Optional<SupabaseVerifiedIdentity> findProviderUserByEmail(String normalizedEmail) {
        if (normalizedEmail == null) {
            return Optional.empty();
        }
        StoredAuthUser user = usersByEmail.get(normalizeEmail(normalizedEmail));
        return user == null ? Optional.empty() : Optional.of(toVerifiedIdentity(user));
    }

    @Override
    public synchronized void deleteUserOnCompensation(UUID supabaseAuthUserId) {
        if (supabaseAuthUserId == null) {
            return;
        }
        StoredAuthUser removed = usersById.remove(supabaseAuthUserId);
        if (removed != null) {
            usersByEmail.remove(removed.email);
        }
    }

    @Override
    public synchronized SupabaseAuthenticatedSession authenticateWithPassword(String normalizedEmail, String rawPassword) {
        String email = normalizeEmail(normalizedEmail);
        StoredAuthUser user = usersByEmail.get(email);
        if (user == null || !user.password.equals(rawPassword)) {
            throw new InvalidCredentialsException();
        }
        if (!user.emailVerified) {
            throw new EmailNotVerifiedException();
        }
        UUID sessionId = UUID.randomUUID();
        String accessToken = buildDemoJwt(user.supabaseUserId, sessionId);
        String refreshToken = "demo-refresh-" + UUID.randomUUID();
        refreshTokens.put(refreshToken, new RefreshEntry(user.supabaseUserId, sessionId));
        return new SupabaseAuthenticatedSession(
                user.supabaseUserId,
                user.email,
                true,
                sessionId,
                accessToken,
                refreshToken,
                Instant.now().plusSeconds(3600),
                user.hoTen,
                user.soDienThoai
        );
    }

    @Override
    public synchronized SupabaseRefreshedSession refreshSessionToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new UnauthenticatedSessionException("Refresh token không hợp lệ.");
        }
        RefreshEntry existing = refreshTokens.remove(rawRefreshToken);
        if (existing == null) {
            throw new UnauthenticatedSessionException("Phiên làm mới không tồn tại hoặc đã thu hồi.");
        }
        String nextAccess = buildDemoJwt(existing.supabaseUserId(), existing.supabaseSessionId());
        String nextRefresh = "demo-refresh-" + UUID.randomUUID();
        refreshTokens.put(nextRefresh, existing);
        return new SupabaseRefreshedSession(
                nextAccess,
                nextRefresh,
                3600L,
                existing.supabaseSessionId(),
                existing.supabaseUserId()
        );
    }

    @Override
    public void revokeProviderSessionLocal(String accessToken) {
        // Không cần thao tác ngoài trong chế độ in-memory.
    }

    @Override
    public void sendPasswordRecoveryEmail(String normalizedEmail) {
        String email = normalizeEmail(normalizedEmail);
        StoredAuthUser user = usersByEmail.get(email);
        if (user != null) {
            user.recoveryTokenHash = "demo-recovery-" + email;
            log.info("[DEMO-AUTH] Mã OTP đặt lại mật khẩu cho {}: {}", email, DEMO_OTP);
        }
    }

    @Override
    public synchronized SupabaseVerifiedIdentity verifyPasswordRecoveryTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.isBlank()) {
            throw new InvalidVerificationLinkException("Liên kết khôi phục không hợp lệ.");
        }
        String trimmed = tokenHash.trim();
        for (StoredAuthUser user : usersByEmail.values()) {
            if (trimmed.equals(user.recoveryTokenHash)) {
                return toVerifiedIdentity(user);
            }
        }
        throw new InvalidVerificationLinkException("Liên kết khôi phục không hợp lệ hoặc đã hết hạn.");
    }

    @Override
    public synchronized SupabaseVerifiedIdentity verifyPasswordRecoveryOtp(String email, String otp) {
        String normalized = normalizeEmail(email);
        StoredAuthUser user = usersByEmail.get(normalized);
        if (user == null || otp == null) {
            throw new InvalidVerificationLinkException("Mã OTP khôi phục không hợp lệ.");
        }
        String code = otp.trim();
        if (!DEMO_OTP.equals(code) && !code.equals(user.recoveryTokenHash)) {
            throw new InvalidVerificationLinkException("Mã OTP khôi phục không hợp lệ. Demo chấp nhận OTP 123456.");
        }
        return toVerifiedIdentity(user);
    }

    @Override
    public synchronized void updatePasswordWithResetMarker(UUID supabaseAuthUserId, String rawPassword, UUID operationId) {
        StoredAuthUser user = usersById.get(supabaseAuthUserId);
        if (user == null) {
            throw new InvalidVerificationLinkException("Không tìm thấy tài khoản trong Auth demo.");
        }
        user.password = rawPassword;
        user.resetMarker = operationId != null ? operationId.toString() : null;
        refreshTokens.entrySet().removeIf(entry -> entry.getValue().supabaseUserId().equals(supabaseAuthUserId));
    }

    @Override
    public Optional<String> getPasswordResetMarker(UUID supabaseAuthUserId) {
        StoredAuthUser user = usersById.get(supabaseAuthUserId);
        return user == null ? Optional.empty() : Optional.ofNullable(user.resetMarker);
    }

    private static SupabaseVerifiedIdentity toVerifiedIdentity(StoredAuthUser user) {
        return new SupabaseVerifiedIdentity(
                user.supabaseUserId,
                user.email,
                user.emailVerified,
                user.hoTen,
                user.soDienThoai
        );
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String buildDemoJwt(UUID userId, UUID sessionId) {
        return "eyJhbGciOiJub25lIn0.eyJzdWIiOiI" + userId + "Iiwic2Vzc2lvbl9pZCI6Ii" + sessionId + "In0.demo";
    }
}
