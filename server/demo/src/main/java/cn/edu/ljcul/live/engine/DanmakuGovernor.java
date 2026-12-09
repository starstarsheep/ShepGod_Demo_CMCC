package cn.edu.ljcul.live.engine;

import cn.edu.ljcul.live.dto.request.DanmakuSendRequest;
import cn.edu.ljcul.live.dto.vo.DanmakuVO;
import cn.edu.ljcul.live.entity.AuditLog;
import cn.edu.ljcul.live.entity.Danmaku;
import cn.edu.ljcul.live.entity.DanmakuConfig;
import cn.edu.ljcul.live.mapper.DanmakuDailyStatMapper;
import cn.edu.ljcul.live.mapper.DanmakuMapper;
import cn.edu.ljcul.live.service.ConfigService;
import cn.edu.ljcul.live.util.RedisKeys;
import cn.edu.ljcul.live.util.TimeUtil;
import cn.edu.ljcul.live.websocket.DanmakuBroadcaster;
import cn.edu.ljcul.live.websocket.WsMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DanmakuGovernor {

    /**
     * 原子完成「清理过期成员 + 统计尝试数与通过数 + 过载/密度判断 + 写入放行记录」。
     * 过载按“窗口内发送尝试数（含被拒）”判断，密度按“窗口内已通过数”判断，
     * 两者分开计数，避免过载阈值因密度拒绝而永远无法达到。
     */
    private static final String WINDOW_LUA = """
            local acceptKey = KEYS[1]
            local attemptKey = KEYS[2]
            local now = tonumber(ARGV[1])
            local windowStart = tonumber(ARGV[2])
            local densityLimit = tonumber(ARGV[3])
            local overloadThreshold = tonumber(ARGV[4])
            local member = ARGV[5]
            local ttlMs = tonumber(ARGV[6])
            redis.call('ZREMRANGEBYSCORE', acceptKey, 0, windowStart)
            redis.call('ZREMRANGEBYSCORE', attemptKey, 0, windowStart)
            local attempts = redis.call('ZCARD', attemptKey)
            if attempts >= overloadThreshold then
                return {0, attempts, 2}
            end
            redis.call('ZADD', attemptKey, now, member)
            redis.call('PEXPIRE', attemptKey, ttlMs)
            local count = redis.call('ZCARD', acceptKey)
            if count >= densityLimit then
                return {0, count, 1}
            end
            redis.call('ZADD', acceptKey, now, member)
            redis.call('PEXPIRE', acceptKey, ttlMs)
            return {1, count + 1, 0}
            """;

    private static final DefaultRedisScript<List> WINDOW_SCRIPT =
            new DefaultRedisScript<>(WINDOW_LUA, List.class);

    /**
     * AI 审核前的房间准入窗口：窗口内只放行固定条数进入 AI，超出直接丢弃，
     * 用于在调用云端模型前约束弹幕频率、保护预算。
     */
    private static final String ADMISSION_LUA = """
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local windowStart = tonumber(ARGV[2])
            local limit = tonumber(ARGV[3])
            local member = ARGV[4]
            local ttlMs = tonumber(ARGV[5])
            redis.call('ZREMRANGEBYSCORE', key, 0, windowStart)
            local count = redis.call('ZCARD', key)
            if count >= limit then
                return {0, count}
            end
            redis.call('ZADD', key, now, member)
            redis.call('PEXPIRE', key, ttlMs)
            return {1, count + 1}
            """;

    private static final DefaultRedisScript<List> ADMISSION_SCRIPT =
            new DefaultRedisScript<>(ADMISSION_LUA, List.class);

    private final ConfigService configService;
    private final SensitiveWordFilter sensitiveWordFilter;
    private final QualityScorer qualityScorer;
    private final AiModerator aiModerator;
    private final DanmakuMapper danmakuMapper;
    private final DanmakuDailyStatMapper dailyStatMapper;
    private final AuditLogWriter auditLogWriter;
    private final DanmakuBroadcaster broadcaster;
    private final StringRedisTemplate redisTemplate;

    public Decision submit(Long roomId, Long userId, String nickname, DanmakuSendRequest req) {
        DanmakuConfig cfg = configService.getConfig(roomId);
        String raw = req.getContent() == null ? "" : req.getContent().trim();

        int maxLength = Math.min(defaultInt(cfg.getMaxLength(), 60), 200);
        if (raw.isEmpty()) {
            return Decision.reject("PARAM_ERROR", "content", "", "弹幕内容不能为空", 0);
        }
        if (raw.length() > maxLength) {
            writeLog(roomId, userId, null, "LENGTH_DROP", "maxLength=" + maxLength,
                    "弹幕长度超过上限", raw);
            return Decision.reject("LENGTH_DROP", "maxLength", String.valueOf(maxLength),
                    "弹幕长度不能超过 " + maxLength + " 个字符", 0);
        }

        long now = System.currentTimeMillis();

        // 采用原子占位，避免并发下同时通过节奏校验
        int pace = defaultInt(cfg.getPaceIntervalMs(), 800);
        String paceKey = RedisKeys.pace(roomId, userId);
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(paceKey, String.valueOf(now), Duration.ofMillis(pace));
        if (!Boolean.TRUE.equals(acquired)) {
            // 占位失败说明 pace 窗口内已发送过，估算剩余等待时间返回给客户端
            String last = redisTemplate.opsForValue().get(paceKey);
            long elapsed = 0L;
            try {
                if (last != null) {
                    elapsed = now - Long.parseLong(last);
                }
            } catch (NumberFormatException ignored) {
                // 脏数据，按刚发送处理
            }
            long retry = Math.max(0L, pace - elapsed);
            writeLog(roomId, userId, null, "PACE_DROP", "paceIntervalMs=" + pace,
                    "发送间隔 " + elapsed + "ms 小于阈值", raw);
            return Decision.reject("PACE_DROP", "paceIntervalMs", String.valueOf(pace),
                    "弹幕发送过快，请稍后再试", retry);
        }

        SensitiveWordFilter.FilterResult filtered = sensitiveWordFilter.apply(raw, cfg);
        String content = QualityScorer.normalize(filtered.content());
        String normalizedRaw = QualityScorer.normalize(raw);
        if ("SENSITIVE_BLOCK".equals(filtered.action())) {
            writeLog(roomId, userId, null, "SENSITIVE_BLOCK", "word=" + filtered.hitWord(),
                    "命中敏感词，直接拦截", raw);
            return Decision.reject("SENSITIVE_BLOCK", "sensitiveWord", filtered.hitWord(),
                    "弹幕包含不适宜内容，已被拦截", 0);
        }

        // AI 语义审核：命中需人工复核的敏感词时直接走规则，避免无效调用
        boolean aiSuggestReview = false;
        if (!"SENSITIVE_REVIEW".equals(filtered.action())) {
            if (aiWindowEnabled(cfg) && aiModerator.isEnabled()) {
                int seconds = cfg.getAiWindowSeconds();
                long gateNow = System.currentTimeMillis();
                List<?> admitted = redisTemplate.execute(ADMISSION_SCRIPT,
                        List.of(RedisKeys.aiAdmission(roomId)),
                        String.valueOf(gateNow),
                        String.valueOf(gateNow - seconds * 1000L),
                        String.valueOf(cfg.getAiWindowLimit()),
                        UUID.randomUUID().toString(),
                        String.valueOf(seconds * 1000L + 1000L));
                if (admitted != null && !admitted.isEmpty()
                        && ((Number) admitted.get(0)).longValue() == 0L) {
                    writeLog(roomId, userId, null, "AI_RATE_DROP",
                            "window=" + seconds + "s,limit=" + cfg.getAiWindowLimit(),
                            "AI 审核前窗口已满", raw);
                    return Decision.reject("AI_RATE_DROP", "aiWindowLimit",
                            String.valueOf(cfg.getAiWindowLimit()),
                            "当前互动过于频繁，请稍后再试", 1000);
                }
            }
            AiModerator.Result ai = aiModerator.review(roomId, normalizedRaw);
            if (!ai.skipped()) {
                boolean confidentBlock = "block".equals(ai.decision())
                        && ai.confidence() >= aiModerator.minConfidence();
                if (confidentBlock) {
                    writeLog(roomId, userId, null, "AI_BLOCK",
                            "confidence=" + ai.confidence(),
                            "AI 审核未通过：" + (ai.reason() == null ? "" : ai.reason()), raw);
                    return Decision.reject("AI_BLOCK", "aiReview",
                            String.format("%.2f", ai.confidence()),
                            "弹幕未通过内容审核，请文明发言", 0);
                }
                if ("review".equals(ai.decision()) || ai.confidence() < aiModerator.minConfidence()) {
                    aiSuggestReview = true;
                }
            }
        }

        boolean repeated = isRepeated(roomId, userId, content);
        // 评分基于原文，敏感词替换只作为单独维度扣分，避免 "***" 掩码干扰其他维度
        QualityScorer.ScoreResult scored = qualityScorer.score(
                normalizedRaw, cfg, filtered.replaced(), repeated);
        BigDecimal quality = scored.score();
        String tier = qualityScorer.tier(quality, cfg);
        if ("SENSITIVE_REVIEW".equals(filtered.action()) && !"BLOCK".equals(tier)) {
            tier = "REVIEW";
        }
        boolean manualAudit = cfg.getEnableManualAudit() != null && cfg.getEnableManualAudit() == 1;
        if (manualAudit && !"BLOCK".equals(tier)) {
            tier = "REVIEW";
        }
        // AI 不确定/低置信度时只把“规则本会放行”的消息升级为人工复核，不覆盖拦截与折叠结论
        if (aiSuggestReview && "PASS".equals(tier)) {
            tier = "REVIEW";
        }
        List<String> reasonList = new java.util.ArrayList<>(scored.reasons());
        if (aiSuggestReview && "REVIEW".equals(tier)) {
            reasonList.add("AI 建议人工复核");
        }
        String reasons = reasonList.isEmpty()
                ? "通过全部评分维度" : String.join("；", reasonList);

        if ("BLOCK".equals(tier)) {
            writeLog(roomId, userId, null, "QUALITY_BLOCK",
                    "score=" + quality + ",block=" + cfg.getBlockThreshold(), reasons, raw);
            return Decision.reject("QUALITY_BLOCK", "blockThreshold",
                    String.valueOf(cfg.getBlockThreshold()),
                    "弹幕质量分 " + quality + " 低于拦截线，已被拦截", 0);
        }

        int windowSeconds = defaultInt(cfg.getWindowSeconds(), 10);
        int densityLimit = defaultInt(cfg.getDensityLimit(), 60);
        int overloadThreshold = defaultInt(cfg.getOverloadThreshold(), 90);
        String windowKey = RedisKeys.danmakuWindow(roomId);
        long windowStart = now - windowSeconds * 1000L;
        long windowTtlMs = (windowSeconds + 60L) * 1000L;

        @SuppressWarnings("unchecked")
        List<Long> windowResult = redisTemplate.execute(WINDOW_SCRIPT,
                List.of(windowKey, RedisKeys.danmakuAttemptWindow(roomId)),
                String.valueOf(now),
                String.valueOf(windowStart),
                String.valueOf(densityLimit),
                String.valueOf(overloadThreshold),
                UUID.randomUUID().toString(),
                String.valueOf(windowTtlMs));
        if (windowResult == null || windowResult.size() < 3) {
            throw new IllegalStateException("弹幕密度滑窗脚本返回异常");
        }
        long windowCount = windowResult.get(1);
        int windowCode = windowResult.get(2).intValue();

        if (windowCode == 2) {
            Map<String, Object> overload = new LinkedHashMap<>();
            overload.put("windowCount", windowCount);
            overload.put("overloadThreshold", overloadThreshold);
            overload.put("message", "弹幕过于密集，系统已进入过载保护");
            notifyOverloadOnce(roomId, overload);
            writeLog(roomId, userId, null, "OVERLOAD_DROP", "overloadThreshold=" + overloadThreshold,
                    "窗口尝试数 " + windowCount + " 超过过载阈值", raw);
            return Decision.reject("OVERLOAD_DROP", "overloadThreshold", String.valueOf(overloadThreshold),
                    "当前弹幕过于密集，请稍后再试", 1000);
        }
        if (windowCode == 1) {
            writeLog(roomId, userId, null, "DENSITY_DROP", "densityLimit=" + densityLimit,
                    "窗口通过数 " + windowCount + " 达到密度上限", raw);
            return Decision.reject("DENSITY_DROP", "densityLimit", String.valueOf(densityLimit),
                    "弹幕密度已达上限，请稍后再试", 1000);
        }

        boolean pending = "REVIEW".equals(tier);
        boolean folded = "FOLD".equals(tier);
        Danmaku entity = new Danmaku();
        entity.setRoomId(roomId);
        entity.setUserId(userId);
        entity.setContent(content);
        entity.setRawContent(raw);
        entity.setColor(normalizeColor(req.getColor()));
        entity.setFontSize(clamp(req.getFontSize() == null ? 18 : req.getFontSize(), 12, 48));
        entity.setMode(clamp(req.getMode() == null ? 1 : req.getMode(), 1, 3));
        entity.setQualityScore(quality);
        entity.setFolded(folded ? 1 : 0);
        entity.setStatus(pending ? "PENDING" : "APPROVED");
        entity.setSentAt(TimeUtil.now());
        entity.setCreatedAt(TimeUtil.now());
        if (pending) {
            String why = "质量分 " + quality + " 低于复核线";
            if ("SENSITIVE_REVIEW".equals(filtered.action())) {
                why = "命中需审核敏感词";
            } else if (manualAudit) {
                why = "已开启先审后发";
            } else if (aiSuggestReview) {
                why = "AI 建议人工复核";
            }
            entity.setRejectReason(why);
            danmakuMapper.insert(entity);
        } else {
            // 审核通过后不保存弹幕内容，只累计数量；实体仅用于本次广播
            try {
                dailyStatMapper.addApproved(roomId, LocalDate.now(), 1L);
            } catch (Exception e) {
                log.warn("弹幕通过计数写入失败：{}", e.getMessage());
            }
        }

        DanmakuVO vo = toVO(entity, nickname);
        if (pending) {
            writeLog(roomId, userId, entity.getId(), "PENDING",
                    "score=" + quality + ",review=" + cfg.getReviewThreshold(),
                    "转入人工复核：" + reasons, raw);
            return Decision.pending(vo, "弹幕已提交，等待管理员审核");
        }

        writeLog(roomId, userId, entity.getId(), folded ? "FOLD" : "PASS",
                "score=" + quality + ",fold=" + cfg.getFoldThreshold(), reasons, content);
        broadcaster.publish(WsMessage.of("DANMAKU", roomId, vo));
        return Decision.ok(vo);
    }

    /** 同一用户 60 秒内重复发送相同内容，参与重复维度扣分 */
    private boolean isRepeated(Long roomId, Long userId, String content) {
        if (content.isEmpty()) {
            return false;
        }
        try {
            String key = RedisKeys.danmakuLast(roomId, userId);
            String last = redisTemplate.opsForValue().get(key);
            redisTemplate.opsForValue().set(key, content, Duration.ofSeconds(60));
            return last != null && last.equals(content);
        } catch (Exception e) {
            return false;
        }
    }

    public void writeLog(Long roomId, Long userId, Long danmakuId, String action,
                         String ruleValue, String reason, String content) {
        try {
            AuditLog logEntity = new AuditLog();
            logEntity.setRoomId(roomId);
            logEntity.setUserId(userId);
            logEntity.setDanmakuId(danmakuId);
            logEntity.setAction(action);
            logEntity.setRuleValue(ruleValue);
            logEntity.setReason(reason);
            // 审计日志不再保存弹幕原文，只记录动作、规则与原因，避免内容长期留存
            logEntity.setContent(null);
            logEntity.setCreatedAt(TimeUtil.now());
            auditLogWriter.write(logEntity);
        } catch (Exception e) {
            log.warn("治理日志写入失败：{}", e.getMessage());
        }
    }

    public DanmakuVO toVO(Danmaku d, String nickname) {
        DanmakuVO vo = new DanmakuVO();
        vo.setId(d.getId());
        vo.setRoomId(d.getRoomId());
        vo.setUserId(d.getUserId());
        vo.setNickname(nickname);
        vo.setContent(d.getContent());
        vo.setColor(d.getColor());
        vo.setFontSize(d.getFontSize());
        vo.setMode(d.getMode());
        vo.setQualityScore(d.getQualityScore());
        vo.setFolded(d.getFolded() != null && d.getFolded() == 1);
        vo.setStatus(d.getStatus());
        vo.setSentAt(TimeUtil.fmt(d.getSentAt()));
        return vo;
    }

    /** 过载通知 5 秒内只广播一次，避免被拒请求反向放大流量 */
    private void notifyOverloadOnce(Long roomId, Map<String, Object> overload) {
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(
                    RedisKeys.overloadNotify(roomId), "1", Duration.ofSeconds(5));
            if (Boolean.TRUE.equals(acquired)) {
                broadcaster.publish(WsMessage.of("OVERLOAD", roomId, overload));
            }
        } catch (Exception e) {
            log.warn("过载通知发送失败 room={}：{}", roomId, e.getMessage());
        }
    }

    private String normalizeColor(String color) {
        return color != null && color.matches("^#[0-9A-Fa-f]{6}$")
                ? color.toUpperCase() : "#FFFFFF";
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private int defaultInt(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private boolean aiWindowEnabled(DanmakuConfig cfg) {
        return cfg.getAiWindowSeconds() != null && cfg.getAiWindowSeconds() > 0
                && cfg.getAiWindowLimit() != null && cfg.getAiWindowLimit() > 0;
    }
}
