package cn.edu.ljcul.live.engine;

import cn.edu.ljcul.live.entity.AuditLog;
import cn.edu.ljcul.live.mapper.AuditLogMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 审计日志异步写入：拒绝类事件在高频刷屏时会产生大量记录，
 * 若在请求线程同步落库，会在系统最忙时放大数据库压力。
 * 这里用单线程 + 有界队列削峰，队列满时直接丢弃，保证业务线程不被拖慢。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogWriter {

    private static final int QUEUE_CAPACITY = 2048;

    private final AuditLogMapper auditLogMapper;

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY),
            runnable -> {
                Thread thread = new Thread(runnable, "audit-log-writer");
                thread.setDaemon(true);
                return thread;
            });

    public void write(AuditLog entry) {
        if (entry == null) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    auditLogMapper.insert(entry);
                } catch (Exception e) {
                    log.warn("审计日志写入失败：{}", e.getMessage());
                }
            });
        } catch (RejectedExecutionException e) {
            // 队列已满说明写入压力已超出承载体量，丢弃优于阻塞请求线程
            log.debug("审计日志队列已满，丢弃一条记录 action={}", entry.getAction());
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }
}
