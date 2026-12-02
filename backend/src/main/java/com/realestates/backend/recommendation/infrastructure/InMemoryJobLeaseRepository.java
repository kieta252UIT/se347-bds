package com.realestates.backend.recommendation.infrastructure;

import com.realestates.backend.recommendation.domain.JobLease;
import com.realestates.backend.recommendation.domain.JobLeaseRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

@Repository
@ConditionalOnProperty(name = "app.repository.type", havingValue = "in-memory", matchIfMissing = true)
public class InMemoryJobLeaseRepository implements JobLeaseRepository {

    private final ConcurrentHashMap<String, JobLease> store = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> tokens = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> lastProcessedAts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> lastFailedAts = new ConcurrentHashMap<>();

    @Override
    public synchronized boolean acquireOrRenewLease(String jobName, String instanceId, Duration duration, Instant now) {
        JobLease current = store.get(jobName);

        if (current == null || !current.conHieuLuc(now) || current.thuocVe(instanceId)) {
            JobLease updated = new JobLease(
                    jobName,
                    instanceId,
                    now.plus(duration),
                    now
            );
            store.put(jobName, updated);
            return true;
        }

        return false;
    }

    @Override
    public synchronized Optional<String> acquireLeaseToken(String jobName, String instanceId, Duration duration, Instant now) {
        JobLease current = store.get(jobName);
        if (current == null || !current.conHieuLuc(now)) {
            String token = UUID.randomUUID().toString();
            store.put(jobName, new JobLease(jobName, instanceId, now.plus(duration), now));
            tokens.put(jobName, token);
            return Optional.of(token);
        }
        return Optional.empty();
    }

    @Override
    public synchronized boolean renewLeaseWithToken(String jobName, String leaseToken, Duration duration, Instant now) {
        JobLease current = store.get(jobName);
        String activeToken = tokens.get(jobName);
        if (current != null && current.conHieuLuc(now) && leaseToken != null && leaseToken.equals(activeToken)) {
            store.put(jobName, new JobLease(jobName, current.instanceId(), now.plus(duration), now));
            return true;
        }
        return false;
    }

    @Override
    public synchronized boolean executeWithValidLease(String jobName, String leaseToken, Instant now, Runnable action) {
        JobLease current = store.get(jobName);
        String activeToken = tokens.get(jobName);
        if (current == null || !current.conHieuLuc(now) || leaseToken == null || !leaseToken.equals(activeToken)) {
            return false;
        }
        action.run();
        return true;
    }

    @Override
    public synchronized boolean updateLastProcessedAtWithToken(String jobName, String leaseToken, Instant lastProcessedAt) {
        String activeToken = tokens.get(jobName);
        if (leaseToken == null || !leaseToken.equals(activeToken)) {
            return false;
        }
        lastProcessedAts.put(jobName, lastProcessedAt);
        lastFailedAts.remove(jobName);
        return true;
    }

    @Override
    public synchronized boolean releaseLease(String jobName, String instanceId, Instant now) {
        JobLease current = store.get(jobName);
        if (current != null && current.thuocVe(instanceId)) {
            store.put(jobName, new JobLease(jobName, instanceId, now, now));
            return true;
        }
        return false;
    }

    @Override
    public synchronized boolean releaseLeaseWithToken(String jobName, String leaseToken, Instant now) {
        JobLease current = store.get(jobName);
        String activeToken = tokens.get(jobName);
        if (current != null && leaseToken != null && leaseToken.equals(activeToken)) {
            store.put(jobName, new JobLease(jobName, current.instanceId(), now, now));
            return true;
        }
        return false;
    }

    @Override
    public Optional<Instant> findLastProcessedAt(String jobName) {
        return Optional.ofNullable(lastProcessedAts.get(jobName));
    }

    @Override
    public Optional<Instant> findLastFailedAt(String jobName) {
        return Optional.ofNullable(lastFailedAts.get(jobName));
    }

    @Override
    public synchronized boolean recordFailure(String jobName, String leaseToken, Instant failedAt) {
        String activeToken = tokens.get(jobName);
        if (leaseToken != null && leaseToken.equals(activeToken)) {
            lastFailedAts.put(jobName, failedAt);
            return true;
        }
        return false;
    }

    @Override
    public synchronized boolean recordAcquireFailure(String jobName, String instanceId, Instant failedAt) {
        lastFailedAts.put(jobName, failedAt);
        return true;
    }

    @Override
    public Optional<JobLease> findByName(String jobName) {
        return Optional.ofNullable(store.get(jobName));
    }

    public void clear() {
        store.clear();
        tokens.clear();
        lastProcessedAts.clear();
        lastFailedAts.clear();
    }
}
