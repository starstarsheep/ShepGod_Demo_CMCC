package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.common.ResultCode;
import cn.edu.ljcul.live.dto.request.DanmakuConfigRequest;
import cn.edu.ljcul.live.dto.vo.DanmakuConfigVO;
import cn.edu.ljcul.live.engine.QualityScorer;
import cn.edu.ljcul.live.engine.SensitiveWordFilter;
import cn.edu.ljcul.live.entity.AuditLog;
import cn.edu.ljcul.live.entity.DanmakuConfig;
import cn.edu.ljcul.live.mapper.AuditLogMapper;
import cn.edu.ljcul.live.mapper.DanmakuConfigMapper;
import cn.edu.ljcul.live.util.RedisKeys;
import cn.edu.ljcul.live.util.RedisScanUtil;
import cn.edu.ljcul.live.util.TimeUtil;
import cn.edu.ljcul.live.websocket.DanmakuBroadcaster;
import cn.edu.ljcul.live.websocket.WsMessage;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigService {

    private final DanmakuConfigMapper configMapper;
    private final AuditLogMapper auditLogMapper;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final DanmakuBroadcaster broadcaster;
    private final QualityScorer qualityScorer;
    private final SensitiveWordFilter sensitiveWordFilter;

    public DanmakuConfig getConfig(Long roomId) {
        long rid = roomId == null ? 0L : roomId;
        String key = RedisKeys.config(rid);
        try {
            String cached = redisTemplate.opsForValue().get(key);
            if (cached != null) {
                return normalize(objectMapper.readValue(cached, DanmakuConfig.class));
            }
        } catch (Exception e) {
            log.debug("配置缓存读取失败，回退数据库：{}", e.getMessage());
        }

        DanmakuConfig cfg = configMapper.selectOne(new LambdaQueryWrapper<DanmakuConfig>()
                .eq(DanmakuConfig::getRoomId, rid));
        if (cfg == null && rid != 0L) {
            cfg = configMapper.selectOne(new LambdaQueryWrapper<DanmakuConfig>()
                    .eq(DanmakuConfig::getRoomId, 0L));
        }
        if (cfg == null) {
            cfg = defaults(0L);
            try {
                configMapper.insert(cfg);
            } catch (DuplicateKeyException e) {
                // 多实例并发回填：唯一键 uk_room 冲突后重查一次
                cfg = configMapper.selectOne(new LambdaQueryWrapper<DanmakuConfig>()
                        .eq(DanmakuConfig::getRoomId, 0L));
                if (cfg == null) {
                    cfg = defaults(0L);
                }
            }
        }
        cfg = normalize(cfg);
        try {
            redisTemplate.opsForValue().set(key,
                    objectMapper.writeValueAsString(cfg), Duration.ofMinutes(10));
        } catch (Exception ignored) {
            // 缓存不可用不影响主流程
        }
        return cfg;
    }

    /** 兼容旧缓存/旧数据：新字段为空时回填默认值，避免鉴权链路出现 null */
    private DanmakuConfig normalize(DanmakuConfig cfg) {
        if (cfg.getBlockThreshold() == null) {
            cfg.setBlockThreshold(new BigDecimal("20.00"));
        }
        if (cfg.getReviewThreshold() == null) {
            cfg.setReviewThreshold(new BigDecimal("45.00"));
        }
        if (cfg.getFoldThreshold() == null) {
            cfg.setFoldThreshold(new BigDecimal("70.00"));
        }
        if (cfg.getWeightAd() == null) {
            cfg.setWeightAd(40);
        }
        if (cfg.getWeightRepeat() == null) {
            cfg.setWeightRepeat(20);
        }
        if (cfg.getWeightLowQuality() == null) {
            cfg.setWeightLowQuality(20);
        }
        if (cfg.getWeightSensitive() == null) {
            cfg.setWeightSensitive(10);
        }
        if (cfg.getEnableFold() == null) {
            cfg.setEnableFold(1);
        }
        if (cfg.getAiWindowSeconds() == null) {
            cfg.setAiWindowSeconds(10);
        }
        if (cfg.getAiWindowLimit() == null) {
            cfg.setAiWindowLimit(30);
        }
        if (cfg.getRealtimeTtlSeconds() == null) {
            cfg.setRealtimeTtlSeconds(5);
        }
        if (cfg.getDanmakuRetentionDays() == null) {
            cfg.setDanmakuRetentionDays(7);
        }
        if (cfg.getAuditRetentionDays() == null) {
            cfg.setAuditRetentionDays(30);
        }
        return cfg;
    }

    public DanmakuConfigVO getConfigVO(Long roomId) {
        return toVO(getConfig(roomId));
    }

    @Transactional(rollbackFor = Exception.class)
    public DanmakuConfigVO update(DanmakuConfigRequest req, Long operatorId) {
        long rid = req.getRoomId() == null ? 0L : req.getRoomId();
        DanmakuConfig cfg = configMapper.selectOne(new LambdaQueryWrapper<DanmakuConfig>()
                .eq(DanmakuConfig::getRoomId, rid));
        if (cfg == null) {
            cfg = defaults(rid);
        }
        cfg = normalize(cfg);
        Map<String, Object> before = snapshot(cfg);
        if (req.getDensityLimit() != null) {
            cfg.setDensityLimit(req.getDensityLimit());
        }
        if (req.getWindowSeconds() != null) {
            cfg.setWindowSeconds(req.getWindowSeconds());
        }
        if (req.getPaceIntervalMs() != null) {
            cfg.setPaceIntervalMs(req.getPaceIntervalMs());
        }
        if (req.getOverloadThreshold() != null) {
            cfg.setOverloadThreshold(req.getOverloadThreshold());
        }
        if (req.getQualityThreshold() != null) {
            cfg.setQualityThreshold(req.getQualityThreshold());
        }
        if (req.getMaxLength() != null) {
            cfg.setMaxLength(req.getMaxLength());
        }
        if (req.getLowQualityAction() != null) {
            cfg.setLowQualityAction(req.getLowQualityAction());
        }
        if (req.getEnableSensitiveFilter() != null) {
            cfg.setEnableSensitiveFilter(req.getEnableSensitiveFilter());
        }
        if (req.getEnableManualAudit() != null) {
            cfg.setEnableManualAudit(req.getEnableManualAudit());
        }
        if (req.getAiWindowSeconds() != null) {
            cfg.setAiWindowSeconds(req.getAiWindowSeconds());
        }
        if (req.getAiWindowLimit() != null) {
            cfg.setAiWindowLimit(req.getAiWindowLimit());
        }
        if (req.getRealtimeTtlSeconds() != null) {
            cfg.setRealtimeTtlSeconds(req.getRealtimeTtlSeconds());
        }
        if (req.getDanmakuRetentionDays() != null) {
            cfg.setDanmakuRetentionDays(req.getDanmakuRetentionDays());
        }
        if (req.getAuditRetentionDays() != null) {
            cfg.setAuditRetentionDays(req.getAuditRetentionDays());
        }
        if (req.getBlockThreshold() != null) {
            cfg.setBlockThreshold(req.getBlockThreshold());
        }
        if (req.getReviewThreshold() != null) {
            cfg.setReviewThreshold(req.getReviewThreshold());
        }
        if (req.getFoldThreshold() != null) {
            cfg.setFoldThreshold(req.getFoldThreshold());
        }
        if (req.getWeightAd() != null) {
            cfg.setWeightAd(req.getWeightAd());
        }
        if (req.getWeightRepeat() != null) {
            cfg.setWeightRepeat(req.getWeightRepeat());
        }
        if (req.getWeightLowQuality() != null) {
            cfg.setWeightLowQuality(req.getWeightLowQuality());
        }
        if (req.getWeightSensitive() != null) {
            cfg.setWeightSensitive(req.getWeightSensitive());
        }
        if (req.getEnableFold() != null) {
            cfg.setEnableFold(req.getEnableFold());
        }
        checkThresholdOrder(cfg);
        if (req.getDisplayDurationMs() != null) {
            cfg.setDisplayDurationMs(req.getDisplayDurationMs());
        }
        if (req.getMaxTracks() != null) {
            cfg.setMaxTracks(req.getMaxTracks());
        }
        if (req.getOpacity() != null) {
            cfg.setOpacity(req.getOpacity());
        }
        if (req.getFontSize() != null) {
            cfg.setFontSize(req.getFontSize());
        }
        cfg.setUpdatedBy(operatorId);
        cfg.setUpdatedAt(TimeUtil.now());
        if (cfg.getId() == null) {
            try {
                configMapper.insert(cfg);
            } catch (DuplicateKeyException e) {
                DanmakuConfig existing = configMapper.selectOne(
                        new LambdaQueryWrapper<DanmakuConfig>().eq(DanmakuConfig::getRoomId, rid));
                if (existing == null) {
                    throw e;
                }
                cfg.setId(existing.getId());
                configMapper.updateById(cfg);
            }
        } else {
            configMapper.updateById(cfg);
        }
        evictAll();
        writeConfigAudit(before, snapshot(cfg), rid, operatorId);

        // 参数热更新：通知所有在线客户端即时生效
        DanmakuConfigVO vo = toVO(cfg);
        if (rid == 0L) {
            Set<String> keys = RedisScanUtil.scan(redisTemplate, "live:room:*:online");
            for (String k : keys) {
                Long id = extractRoomId(k);
                if (id != null) {
                    broadcaster.publish(WsMessage.of("CONFIG_CHANGED", id, vo));
                }
            }
        } else {
            broadcaster.publish(WsMessage.of("CONFIG_CHANGED", rid, vo));
        }
        return vo;
    }

    public void evictAll() {
        Set<String> keys = RedisScanUtil.scan(redisTemplate, "live:danmaku:config:*");
        if (!keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    public DanmakuConfig defaults(long roomId) {
        DanmakuConfig c = new DanmakuConfig();
        c.setRoomId(roomId);
        c.setDensityLimit(60);
        c.setWindowSeconds(10);
        c.setPaceIntervalMs(800);
        c.setOverloadThreshold(90);
        c.setQualityThreshold(new BigDecimal("40.00"));
        c.setMaxLength(60);
        c.setLowQualityAction("REVIEW");
        c.setBlockThreshold(new BigDecimal("20.00"));
        c.setReviewThreshold(new BigDecimal("45.00"));
        c.setFoldThreshold(new BigDecimal("70.00"));
        c.setWeightAd(40);
        c.setWeightRepeat(20);
        c.setWeightLowQuality(20);
        c.setWeightSensitive(10);
        c.setEnableFold(1);
        c.setEnableSensitiveFilter(1);
        c.setEnableManualAudit(0);
        c.setAiWindowSeconds(10);
        c.setAiWindowLimit(30);
        c.setRealtimeTtlSeconds(5);
        c.setDanmakuRetentionDays(7);
        c.setAuditRetentionDays(30);
        c.setDisplayDurationMs(8000);
        c.setMaxTracks(12);
        c.setOpacity(new BigDecimal("0.85"));
        c.setFontSize(20);
        c.setCreatedAt(TimeUtil.now());
        c.setUpdatedAt(TimeUtil.now());
        return c;
    }

    public DanmakuConfigVO toVO(DanmakuConfig c) {
        DanmakuConfigVO vo = new DanmakuConfigVO();
        vo.setId(c.getId());
        vo.setRoomId(c.getRoomId());
        vo.setDensityLimit(c.getDensityLimit());
        vo.setWindowSeconds(c.getWindowSeconds());
        vo.setPaceIntervalMs(c.getPaceIntervalMs());
        vo.setOverloadThreshold(c.getOverloadThreshold());
        vo.setQualityThreshold(c.getQualityThreshold());
        vo.setMaxLength(c.getMaxLength());
        vo.setLowQualityAction(c.getLowQualityAction());
        vo.setBlockThreshold(c.getBlockThreshold());
        vo.setReviewThreshold(c.getReviewThreshold());
        vo.setFoldThreshold(c.getFoldThreshold());
        vo.setWeightAd(c.getWeightAd());
        vo.setWeightRepeat(c.getWeightRepeat());
        vo.setWeightLowQuality(c.getWeightLowQuality());
        vo.setWeightSensitive(c.getWeightSensitive());
        vo.setEnableFold(c.getEnableFold());
        vo.setEnableSensitiveFilter(c.getEnableSensitiveFilter());
        vo.setEnableManualAudit(c.getEnableManualAudit());
        vo.setAiWindowSeconds(c.getAiWindowSeconds());
        vo.setAiWindowLimit(c.getAiWindowLimit());
        vo.setRealtimeTtlSeconds(c.getRealtimeTtlSeconds());
        vo.setDanmakuRetentionDays(c.getDanmakuRetentionDays());
        vo.setAuditRetentionDays(c.getAuditRetentionDays());
        vo.setDisplayDurationMs(c.getDisplayDurationMs());
        vo.setMaxTracks(c.getMaxTracks());
        vo.setOpacity(c.getOpacity());
        vo.setFontSize(c.getFontSize());
        vo.setUpdatedBy(c.getUpdatedBy());
        vo.setUpdatedAt(TimeUtil.fmt(c.getUpdatedAt()));
        return vo;
    }

    /** 策略预览：不落库、不广播，仅返回评分与档位，便于管理员调参时即时验证 */
    public Map<String, Object> previewQuality(String content, Long roomId) {
        DanmakuConfig cfg = getConfig(roomId == null ? 0L : roomId);
        String normalized = QualityScorer.normalize(content);
        SensitiveWordFilter.FilterResult filtered = sensitiveWordFilter.apply(normalized, cfg);
        // 用原文评分，避免 "***" 掩码被误判成低质符号/重复字符
        QualityScorer.ScoreResult scored = qualityScorer.score(
                normalized, cfg, filtered.replaced(), false);
        String tier = qualityScorer.tier(scored.score(), cfg);
        if ("SENSITIVE_BLOCK".equals(filtered.action())) {
            tier = "BLOCK";
        } else if ("SENSITIVE_REVIEW".equals(filtered.action()) && !"BLOCK".equals(tier)) {
            tier = "REVIEW";
        }
        boolean manualAudit = cfg.getEnableManualAudit() != null && cfg.getEnableManualAudit() == 1;
        if (manualAudit && !"BLOCK".equals(tier)) {
            tier = "REVIEW";
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", filtered.content());
        result.put("score", scored.score());
        result.put("tier", tier);
        result.put("reasons", scored.reasons());
        result.put("sensitiveAction", filtered.action());
        result.put("hitWord", filtered.hitWord());
        result.put("manualAudit", manualAudit);
        result.put("blockThreshold", cfg.getBlockThreshold());
        result.put("reviewThreshold", cfg.getReviewThreshold());
        result.put("foldThreshold", cfg.getFoldThreshold());
        return result;
    }

    private void checkThresholdOrder(DanmakuConfig cfg) {
        BigDecimal block = cfg.getBlockThreshold();
        BigDecimal review = cfg.getReviewThreshold();
        BigDecimal fold = cfg.getFoldThreshold();
        if (block.compareTo(review) >= 0 || review.compareTo(fold) >= 0) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "阈值需满足：拦截线 < 复核线 < 折叠线（当前 " + block + " / " + review + " / " + fold + "）");
        }
    }

    private Map<String, Object> snapshot(DanmakuConfig cfg) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("拦截线", cfg.getBlockThreshold());
        m.put("复核线", cfg.getReviewThreshold());
        m.put("折叠线", cfg.getFoldThreshold());
        m.put("广告扣分", cfg.getWeightAd());
        m.put("重复扣分", cfg.getWeightRepeat());
        m.put("低质扣分", cfg.getWeightLowQuality());
        m.put("敏感词扣分", cfg.getWeightSensitive());
        m.put("折叠开关", cfg.getEnableFold());
        m.put("敏感词过滤", cfg.getEnableSensitiveFilter());
        m.put("先审后发", cfg.getEnableManualAudit());
        m.put("AI审核窗口秒数", cfg.getAiWindowSeconds());
        m.put("AI审核窗口条数", cfg.getAiWindowLimit());
        m.put("实时弹幕停留秒数", cfg.getRealtimeTtlSeconds());
        m.put("弹幕保留天数", cfg.getDanmakuRetentionDays());
        m.put("审计保留天数", cfg.getAuditRetentionDays());
        m.put("密度上限", cfg.getDensityLimit());
        m.put("发送间隔", cfg.getPaceIntervalMs());
        return m;
    }

    /** 阈值变更留痕：写 audit_log，管理员可在治理日志里追溯 */
    private void writeConfigAudit(Map<String, Object> before, Map<String, Object> after,
                                  long roomId, Long operatorId) {
        List<String> changes = new ArrayList<>();
        for (Map.Entry<String, Object> entry : before.entrySet()) {
            Object now = after.get(entry.getKey());
            if (!Objects.equals(entry.getValue(), now)) {
                changes.add(entry.getKey() + " " + entry.getValue() + "→" + now);
            }
        }
        if (changes.isEmpty()) {
            return;
        }
        String summary = String.join("；", changes);
        AuditLog entry = new AuditLog();
        entry.setRoomId(roomId);
        entry.setUserId(operatorId);
        entry.setAction("CONFIG_UPDATE");
        entry.setRuleValue("room=" + roomId);
        entry.setReason(summary.length() > 255 ? summary.substring(0, 255) : summary);
        entry.setCreatedAt(TimeUtil.now());
        try {
            auditLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("策略变更日志写入失败：{}", e.getMessage());
        }
    }

    private Long extractRoomId(String key) {
        try {
            String[] parts = key.split(":");
            return Long.valueOf(parts[2]);
        } catch (Exception e) {
            return null;
        }
    }
}
