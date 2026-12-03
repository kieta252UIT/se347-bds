package com.realestates.backend.recommendation.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

public interface JobLeaseRepository {

    /**
     * Cố gắng giành quyền sở hữu hoặc gia hạn lease theo phương thức nguyên tử CAS (Compare-And-Swap).
     * @return true nếu giành được lease hoặc gia hạn thành công; false nếu tiến trình khác đang giữ lease còn hiệu lực.
     */
    boolean acquireOrRenewLease(String jobName, String instanceId, Duration duration, Instant now);

    /**
     * Giải phóng lease khi job kết thúc.
     */
    boolean releaseLease(String jobName, String instanceId, Instant now);

    Optional<JobLease> findByName(String jobName);

    default boolean isLeaseHeldBy(String jobName, String instanceId, Instant now) {
        return findByName(jobName)
                .filter(lease -> lease.thuocVe(instanceId) && lease.conHieuLuc(now))
                .isPresent();
    }

    default Optional<String> acquireLeaseToken(String jobName, String instanceId, Duration duration, Instant now) {
        return acquireOrRenewLease(jobName, instanceId, duration, now)
                ? Optional.of(instanceId)
                : Optional.empty();
    }

    default boolean renewLeaseWithToken(String jobName, String leaseToken, Duration duration, Instant now) {
        return true;
    }

    default boolean executeWithValidLease(String jobName, String leaseToken, Instant now, Runnable action) {
        action.run();
        return true;
    }

    default boolean updateLastProcessedAtWithToken(String jobName, String leaseToken, Instant lastProcessedAt) {
        return true;
    }

    default boolean releaseLeaseWithToken(String jobName, String leaseToken, Instant now) {
        return releaseLease(jobName, leaseToken, now);
    }

    default Optional<Instant> findLastProcessedAt(String jobName) {
        return Optional.empty();
    }

    default Optional<Instant> findLastFailedAt(String jobName) {
        return Optional.empty();
    }

    default boolean recordFailure(String jobName, String leaseToken, Instant failedAt) {
        return false;
    }

    default boolean recordAcquireFailure(String jobName, String instanceId, Instant failedAt) {
        return false;
    }

    default boolean isFallbackActive(String jobName) {
        Optional<Instant> failedAt = findLastFailedAt(jobName);
        if (failedAt.isEmpty()) {
            return false;
        }
        Optional<Instant> processedAt = findLastProcessedAt(jobName);
        return processedAt.isEmpty() || failedAt.get().isAfter(processedAt.get());
    }
}
