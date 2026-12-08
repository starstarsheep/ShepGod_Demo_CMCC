package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.entity.AuditLog;
import cn.edu.ljcul.live.entity.DanmakuConfig;
import cn.edu.ljcul.live.mapper.AuditLogMapper;
import cn.edu.ljcul.live.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 数据保留清理：每天凌晨按治理策略中的保留天数删除过期弹幕与审计日志。
 * 启动时补跑一次，避免服务器在凌晨停机导致当天漏清理。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetentionService {

    private static final int BATCH_SIZE = 1000;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ConfigService configService;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate redisTemplate;
    private final AuditLogMapper auditLogMapper;

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Shanghai")
    public void scheduledCleanup() {
        runOnce("schedule");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void cleanupOnStartup() {
        runOnce("startup");
    }

    private void runOnce(String trigger) {
        String day = LocalDate.now(ZONE).toString();
        String lockKey = "live:retention:done:" + day;
        try {
            Boolean first = redisTemplate.opsForValue()
                    .setIfAbsent(lockKey, trigger, Duration.ofHours(25));
            if (!Boolean.TRUE.equals(first)) {
                return;
            }
        } catch (Exception e) {
            // Redis 不可用时仍执行清理，删除操作本身幂等
            log.debug("数据保留清理日期锁获取失败，继续执行：{}", e.getMessage());
        }

        DanmakuConfig cfg = configService.getConfig(0L);
        int danmakuDays = cfg.getDanmakuRetentionDays() == null ? 7 : cfg.getDanmakuRetentionDays();
        int auditDays = cfg.getAuditRetentionDays() == null ? 30 : cfg.getAuditRetentionDays();

        int danmakuDeleted = cleanup("danmaku", "sent_at", danmakuDays);
        int auditDeleted = cleanup("audit_log", "created_at", auditDays);
        if (danmakuDeleted == 0 && auditDeleted == 0) {
            return;
        }
        log.info("数据保留清理完成 trigger={} danmakuDays={} danmakuDeleted={} auditDays={} auditDeleted={}",
                trigger, danmakuDays, danmakuDeleted, auditDays, auditDeleted);
        writeAudit(danmakuDays, auditDays, danmakuDeleted, auditDeleted);
    }

    private int cleanup(String table, String timeColumn, int retentionDays) {
        if (retentionDays <= 0) {
            return 0;
        }
        LocalDateTime cutoff = LocalDateTime.now(ZONE).minusDays(retentionDays);
        Timestamp ts = Timestamp.valueOf(cutoff);
        int total = 0;
        while (true) {
            // 分批删除，避免一次性大事务长时间锁表
            int deleted = jdbcTemplate.update(
                    "DELETE FROM " + table + " WHERE " + timeColumn + " < ? LIMIT " + BATCH_SIZE, ts);
            total += deleted;
            if (deleted < BATCH_SIZE) {
                break;
            }
            try {
                Thread.sleep(50L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return total;
    }

    private void writeAudit(int danmakuDays, int auditDays, int danmakuDeleted, int auditDeleted) {
        try {
            AuditLog entry = new AuditLog();
            entry.setAction("RETENTION_CLEAN");
            entry.setRuleValue("danmakuDays=" + danmakuDays + ",auditDays=" + auditDays);
            String reason = "清理弹幕 " + danmakuDeleted + " 条，审计日志 " + auditDeleted + " 条";
            entry.setReason(reason.length() > 255 ? reason.substring(0, 255) : reason);
            entry.setCreatedAt(TimeUtil.now());
            auditLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("数据保留清理审计写入失败：{}", e.getMessage());
        }
    }
}
