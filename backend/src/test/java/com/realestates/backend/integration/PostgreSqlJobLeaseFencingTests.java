package com.realestates.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.realestates.backend.database.TestDatabaseSettings;
import com.realestates.backend.recommendation.domain.DiemGoiY;
import com.realestates.backend.recommendation.domain.DiemGoiYRepository;
import com.realestates.backend.recommendation.domain.JobLeaseRepository;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {"app.repository.type=postgres", "spring.task.scheduling.enabled=false"})
@ContextConfiguration(initializers = TestDatabaseSettings.SpringInitializer.class)
class PostgreSqlJobLeaseFencingTests {

    @Autowired JobLeaseRepository leaseRepository;
    @Autowired DiemGoiYRepository diemGoiYRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void twoConnectionsContendForLeaseAndOnlyOneWins() throws Exception {
        String job = "test-contend-" + UUID.randomUUID();
        Instant now = Instant.parse("2026-11-28T10:00:00Z");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger(0);
        AtomicReference<Throwable> failure = new AtomicReference<>();

        Runnable contend = () -> {
            try {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to contend");
                }
                Optional<String> token = leaseRepository.acquireLeaseToken(
                        job, "worker-" + Thread.currentThread().getName(), Duration.ofMinutes(2), now);
                if (token.isPresent()) {
                    winners.incrementAndGet();
                }
            } catch (Throwable ex) {
                failure.set(ex);
            }
        };

        Thread t1 = new Thread(contend, "1");
        Thread t2 = new Thread(contend, "2");
        try {
            t1.start();
            t2.start();
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            t1.join(10000);
            t2.join(10000);
            if (failure.get() != null) {
                throw new AssertionError("Lease contention test failed", failure.get());
            }
            assertThat(winners.get()).isEqualTo(1);
        } finally {
            jdbc.update("DELETE FROM se214.job_lease WHERE job_name = ?", job);
        }
    }

    @Test
    void staleWorkerCannotWriteScoresOrAdvanceCheckpointAfterTakeover() throws Exception {
        String job = "test-fencing-" + UUID.randomUUID();
        UUID userId = insertAccount("fencing-user");
        UUID tinId = insertListing(userId);
        Instant start = Instant.parse("2026-11-28T10:00:00Z");
        Instant takeover = start.plus(Duration.ofMinutes(3));
        String tokenA = leaseRepository.acquireLeaseToken(job, "worker-a", Duration.ofMinutes(2), start).orElseThrow();

        CountDownLatch aPaused = new CountDownLatch(1);
        CountDownLatch bCommitted = new CountDownLatch(1);
        AtomicReference<Integer> pidA = new AtomicReference<>();
        AtomicReference<Integer> pidB = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();

        Thread workerA = new Thread(() -> {
            try {
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    pidA.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    aPaused.countDown();
                    try {
                        if (!bCommitted.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("worker B timed out");
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                });
                boolean wrote = leaseRepository.executeWithValidLease(job, tokenA, takeover, () -> {
                    diemGoiYRepository.saveAll(List.of(
                            new DiemGoiY(userId, tinId, new BigDecimal("12.0000"), takeover.plusSeconds(10))));
                    leaseRepository.updateLastProcessedAtWithToken(job, tokenA, takeover.plusSeconds(10));
                });
                assertThat(wrote).isFalse();
            } catch (Throwable ex) {
                failure.set(ex);
            }
        });

        Thread workerB = new Thread(() -> {
            try {
                if (!aPaused.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("worker A timed out");
                }
                String tokenB = leaseRepository.acquireLeaseToken(job, "worker-b", Duration.ofMinutes(2), takeover).orElseThrow();
                boolean wrote = leaseRepository.executeWithValidLease(job, tokenB, takeover, () -> {
                    pidB.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    diemGoiYRepository.saveAll(List.of(
                            new DiemGoiY(userId, tinId, new BigDecimal("88.5000"), takeover)));
                    assertThat(leaseRepository.updateLastProcessedAtWithToken(job, tokenB, takeover)).isTrue();
                });
                assertThat(wrote).isTrue();
                bCommitted.countDown();
            } catch (Throwable ex) {
                failure.set(ex);
                bCommitted.countDown();
            }
        });

        try {
            workerA.start();
            workerB.start();
            workerA.join(15000);
            workerB.join(15000);
            if (failure.get() != null) {
                throw new AssertionError("Fencing test failed", failure.get());
            }
            assertThat(pidA.get()).isNotNull();
            assertThat(pidB.get()).isNotNull().isNotEqualTo(pidA.get());
            var savedScore = diemGoiYRepository.findByTaiKhoanIdAndTinId(userId, tinId).orElseThrow();
            assertThat(savedScore.diem()).isEqualByComparingTo("88.5000");
            assertThat(leaseRepository.findLastProcessedAt(job)).contains(takeover);
        } finally {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbc.update("DELETE FROM se214.diem_goi_y WHERE tai_khoan_id = ?", userId);
                jdbc.update("DELETE FROM se214.job_lease WHERE job_name = ?", job);
                jdbc.update("UPDATE se214.tin_bat_dong_san SET phien_ban_hien_tai_id = NULL, phien_ban_da_duyet_id = NULL WHERE id = ?", tinId);
                jdbc.update("DELETE FROM se214.phien_ban_tin WHERE tin_id = ?", tinId);
                jdbc.update("DELETE FROM se214.tin_bat_dong_san WHERE id = ?", tinId);
                jdbc.update("DELETE FROM se214.tai_khoan WHERE id = ?", userId);
            });
        }
    }

    private UUID insertAccount(String prefix) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO se214.tai_khoan (id, supabase_auth_user_id, email, ho_ten, vai_tro, trang_thai, email_da_xac_minh)
                VALUES (?, ?, ?, 'Nguoi dung test', 'nguoi_dung', 'hoat_dong', true)
                """, id, UUID.randomUUID(), prefix + "+" + id + "@example.test");
        return id;
    }

    private UUID insertListing(UUID ownerId) {
        UUID tinId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbc.update("""
                    INSERT INTO se214.tin_bat_dong_san
                        (id, chu_id, trang_thai, ngay_dang, phien_ban_hien_tai_id, phien_ban_da_duyet_id)
                    VALUES (?, ?, 'da_duyet', ?, ?, ?)
                    """, tinId, ownerId, Timestamp.from(Instant.parse("2026-11-28T09:00:00Z")), versionId, versionId);
            jdbc.update("""
                    INSERT INTO se214.phien_ban_tin
                        (id, tin_id, so_phien_ban, tieu_de, mo_ta, loai_giao_dich, loai_bds,
                         gia_goc, don_vi_gia, dien_tich_m2, dia_chi, khu_vuc, vi_do, kinh_do, ket_qua_so_bo)
                    VALUES (?, ?, 1, 'Tin test', 'Mô tả test', 'ban', 'can_ho', 1000000000, 'vnd_tong', 50,
                            'Địa chỉ', 'quan_1', 10.7, 106.7, 'hop_le')
                    """, versionId, tinId);
        });
        return tinId;
    }
}
