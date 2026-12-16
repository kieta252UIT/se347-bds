package com.realestates.backend.wallet.infrastructure.payment;

import com.realestates.backend.wallet.application.payment.CongThanhToanPort;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Cấu hình dự phòng fail-closed và kiểm tra an toàn khởi động cho {@link CongThanhToanPort}:
 * 1. Khi không chạy chế độ {@code mo_phong} và chưa có adapter cổng thực tế nào đăng ký (OPEN-01),
 *    hệ thống nạp {@link CongThanhToanChuaCauHinhAdapter} thay vì âm thầm giả lập tiền thật.
 * 2. Chặn khởi động nếu phát hiện sử dụng {@link CongThanhToanProperties#DEFAULT_SIMULATOR_WEBHOOK_SECRET}
 *    ngoài các profile phát triển/kiểm thử ({@code local}, {@code dev}, {@code test}) hoặc khi có profile triển khai.
 * 3. Chặn khởi động nếu bật {@code mode=mo_phong} nhưng khóa webhook hiện tại ({@code webhook-secret})
 *    thiếu, rỗng hoặc chỉ gồm khoảng trắng (kể cả khi đã cấu hình {@code previous-webhook-secret}).
 */
@Configuration
@EnableConfigurationProperties
public class CongThanhToanFallbackConfig {

    private static final Set<String> PROFILE_PHAT_TRIEN = Set.of("local", "dev", "test");
    private static final Set<String> PROFILE_TRIEN_KHAI = Set.of("prod", "production", "staging", "stage");

    @Bean
    @ConditionalOnMissingBean(CongThanhToanPort.class)
    public CongThanhToanPort congThanhToanChuaCauHinhAdapter(CongThanhToanProperties properties) {
        return new CongThanhToanChuaCauHinhAdapter(properties);
    }

    @Bean
    public SmartInitializingSingleton kiemTraBaoMatCauHinhCongThanhToan(
            CongThanhToanProperties properties,
            Environment environment
    ) {
        return () -> {
            if (!choPhepKhoaMacDinhMoPhong(environment) && properties.dangDungKhoaMacDinhMoPhong()) {
                throw new IllegalStateException(
                        "Không được phép sử dụng khóa webhook mặc định của cổng mô phỏng "
                                + "(CongThanhToanProperties.DEFAULT_SIMULATOR_WEBHOOK_SECRET) "
                                + "ngoài các profile phát triển/kiểm thử (local, dev, test). "
                                + "Hãy cấu hình PAYMENT_WEBHOOK_SECRET riêng hoặc giữ PAYMENT_GATEWAY_MODE=unconfigured."
                );
            }
            if (CongThanhToanProperties.MODE_MO_PHONG.equals(properties.getNormalizedMode())
                    && properties.thieuKhoaWebhookHienTai()) {
                throw new IllegalStateException(
                        "Chế độ cổng thanh toán mô phỏng (app.payment.mode=mo_phong) yêu cầu khóa webhook hiện tại "
                                + "(app.payment.webhook-secret / PAYMENT_WEBHOOK_SECRET) không được thiếu, rỗng hoặc chỉ chứa khoảng trắng "
                                + "(kể cả khi đã cấu hình previous-webhook-secret). "
                                + "Hãy cấu hình PAYMENT_WEBHOOK_SECRET hợp lệ hoặc giữ PAYMENT_GATEWAY_MODE=unconfigured."
                );
            }
        };
    }

    private static boolean choPhepKhoaMacDinhMoPhong(Environment environment) {
        List<String> activeProfiles = Arrays.stream(environment.getActiveProfiles())
                .filter(Objects::nonNull)
                .map(profile -> profile.trim().toLowerCase(Locale.ROOT))
                .filter(profile -> !profile.isEmpty())
                .toList();
        if (activeProfiles.isEmpty()) {
            return false;
        }
        boolean coProfileTrienKhai = activeProfiles.stream().anyMatch(PROFILE_TRIEN_KHAI::contains);
        boolean coProfilePhatTrien = activeProfiles.stream().anyMatch(PROFILE_PHAT_TRIEN::contains);
        return coProfilePhatTrien && !coProfileTrienKhai;
    }
}
