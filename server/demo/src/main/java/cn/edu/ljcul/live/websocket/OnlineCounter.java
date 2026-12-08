package cn.edu.ljcul.live.websocket;

import cn.edu.ljcul.live.util.RedisKeys;
import cn.edu.ljcul.live.util.RedisScanUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class OnlineCounter {

    @Value("${live.danmaku.heartbeat-timeout:60}")
    private long heartbeatTimeoutSeconds;

    private final StringRedisTemplate redisTemplate;

    private long timeoutMs() {
        return Math.max(1L, heartbeatTimeoutSeconds) * 1000L;
    }

    public void join(long roomId, String sessionId) {
        heartbeat(roomId, sessionId);
    }

    public void heartbeat(long roomId, String sessionId) {
        redisTemplate.opsForZSet().add(RedisKeys.online(roomId), sessionId, System.currentTimeMillis());
    }

    public void leave(long roomId, String sessionId) {
        redisTemplate.opsForZSet().remove(RedisKeys.online(roomId), sessionId);
    }

    public long count(long roomId) {
        try {
            String key = RedisKeys.online(roomId);
            redisTemplate.opsForZSet().removeRangeByScore(key, 0,
                    (double) (System.currentTimeMillis() - timeoutMs()));
            Long size = redisTemplate.opsForZSet().size(key);
            return size == null ? 0L : size;
        } catch (Exception e) {
            log.warn("在线人数查询失败 room={}：{}", roomId, e.getMessage());
            return 0L;
        }
    }

    public long totalOnline() {
        try {
            Set<String> keys = RedisScanUtil.scan(redisTemplate, "live:room:*:online");
            if (keys.isEmpty()) {
                return 0L;
            }
            long total = 0L;
            for (String key : keys) {
                try {
                    redisTemplate.opsForZSet().removeRangeByScore(key, 0,
                            (double) (System.currentTimeMillis() - timeoutMs()));
                    Long size = redisTemplate.opsForZSet().size(key);
                    total += size == null ? 0L : size;
                } catch (Exception e) {
                    log.warn("在线人数汇总跳过 {}：{}", key, e.getMessage());
                }
            }
            return total;
        } catch (Exception e) {
            log.warn("在线人数汇总失败：{}", e.getMessage());
            return 0L;
        }
    }

    @Scheduled(fixedDelay = 60_000L)
    public void cleanupExpiredSessions() {
        try {
            Set<String> keys = RedisScanUtil.scan(redisTemplate, "live:room:*:online");
            for (String key : keys) {
                redisTemplate.opsForZSet().removeRangeByScore(key, 0,
                        (double) (System.currentTimeMillis() - timeoutMs()));
            }
        } catch (Exception e) {
            log.warn("在线会话清理失败：{}", e.getMessage());
        }
    }
}
