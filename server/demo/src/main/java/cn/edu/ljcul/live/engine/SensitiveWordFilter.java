package cn.edu.ljcul.live.engine;

import cn.edu.ljcul.live.entity.DanmakuConfig;
import cn.edu.ljcul.live.entity.SensitiveWord;
import cn.edu.ljcul.live.mapper.SensitiveWordMapper;
import cn.edu.ljcul.live.util.RedisKeys;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 多实例一致性：管理端变更后递增 Redis 版本号，各实例定时比对版本并重载；
 * 启动时数据库加载失败不会被永久忽略，会在后续轮询中持续重试。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SensitiveWordFilter {

    private final SensitiveWordMapper mapper;
    private final StringRedisTemplate redisTemplate;

    private volatile List<SensitiveWord> cache = List.of();
    private volatile long loadedVersion = -1L;

    @PostConstruct
    public void init() {
        reload();
    }

    public synchronized void reload() {
        try {
            List<SensitiveWord> loaded = mapper.selectList(new LambdaQueryWrapper<SensitiveWord>()
                    .eq(SensitiveWord::getEnabled, 1));
            cache = loaded;
            loadedVersion = currentVersion();
            log.info("敏感词库已加载，共 {} 条，version={}", cache.size(), loadedVersion);
        } catch (Exception e) {
            log.warn("敏感词库加载失败，将在下一轮轮询重试：{}", e.getMessage());
        }
    }

    /** 管理端变更后调用：递增全局版本号并立即重载本实例 */
    public void notifyChanged() {
        try {
            redisTemplate.opsForValue().increment(RedisKeys.wordVersion());
        } catch (Exception e) {
            log.warn("敏感词版本号递增失败（本实例仍会重载）：{}", e.getMessage());
        }
        reload();
    }

    @Scheduled(fixedDelayString = "${live.danmaku.word-refresh-ms:60000}")
    public void refreshIfChanged() {
        long version = currentVersion();
        if (version < 0 || version != loadedVersion) {
            reload();
        }
    }

    public FilterResult apply(String content, DanmakuConfig cfg) {
        if (cfg.getEnableSensitiveFilter() != null && cfg.getEnableSensitiveFilter() == 0) {
            return new FilterResult(content, null, null, 0);
        }
        String text = content;
        int replaced = 0;
        for (SensitiveWord word : cache) {
            String w = word.getWord();
            if (w == null || w.isBlank() || !text.contains(w)) {
                continue;
            }
            String level = word.getLevel() == null ? "BLOCK" : word.getLevel();
            if ("BLOCK".equals(level)) {
                return new FilterResult(text, "SENSITIVE_BLOCK", w, replaced);
            }
            if ("REVIEW".equals(level)) {
                return new FilterResult(text, "SENSITIVE_REVIEW", w, replaced);
            }
            String replacement = word.getReplacement() == null ? "***" : word.getReplacement();
            text = text.replace(w, replacement);
            replaced++;
        }
        return new FilterResult(text, null, null, replaced);
    }

    private long currentVersion() {
        try {
            String value = redisTemplate.opsForValue().get(RedisKeys.wordVersion());
            return value == null ? 0L : Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0L;
        } catch (Exception e) {
            return -1L;
        }
    }

    public record FilterResult(String content, String action, String hitWord, int replaced) {
    }
}
