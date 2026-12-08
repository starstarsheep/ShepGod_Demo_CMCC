package cn.edu.ljcul.live.websocket;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.dto.request.DanmakuSendRequest;
import cn.edu.ljcul.live.dto.vo.DanmakuConfigVO;
import cn.edu.ljcul.live.engine.Decision;
import cn.edu.ljcul.live.engine.DanmakuGovernor;
import cn.edu.ljcul.live.entity.LiveRoom;
import cn.edu.ljcul.live.entity.RoomVisit;
import cn.edu.ljcul.live.entity.SysUser;
import cn.edu.ljcul.live.mapper.LiveRoomMapper;
import cn.edu.ljcul.live.mapper.RoomVisitMapper;
import cn.edu.ljcul.live.mapper.SysUserMapper;
import cn.edu.ljcul.live.service.ConfigService;
import cn.edu.ljcul.live.service.LikeService;
import cn.edu.ljcul.live.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class DanmakuWebSocketHandler extends TextWebSocketHandler {

    private final RoomSessionRegistry registry;
    private final OnlineCounter onlineCounter;
    private final DanmakuBroadcaster broadcaster;
    private final DanmakuGovernor governor;
    private final ConfigService configService;
    private final LikeService likeService;
    private final RoomVisitMapper visitMapper;
    private final LiveRoomMapper roomMapper;
    private final SysUserMapper userMapper;
    private final ObjectMapper objectMapper;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long roomId = attr(session, "roomId");
        if (roomId == null) {
            return;
        }
        Long userId = attr(session, "userId");
        String nickname = resolveNickname(userId, session);
        if (nickname != null) {
            session.getAttributes().put("nickname", nickname);
        }
        boolean guest = userId == null;

        registry.add(roomId, session);
        onlineCounter.join(roomId, session.getId());
        increaseViewCount(roomId);

        if (!guest) {
            RoomVisit visit = new RoomVisit();
            visit.setRoomId(roomId);
            visit.setUserId(userId);
            visit.setJoinTime(TimeUtil.now());
            visit.setDurationSec(0);
            try {
                visitMapper.insert(visit);
                session.getAttributes().put("visitId", visit.getId());
            } catch (Exception e) {
                log.debug("观看记录写入失败：{}", e.getMessage());
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("sessionId", session.getId());
        data.put("userId", userId);
        data.put("nickname", nickname);
        data.put("guest", guest);
        data.put("roomId", roomId);
        DanmakuConfigVO config = configService.getConfigVO(roomId);
        data.put("config", config);
        registry.sendTo(session, WsMessage.of("CONNECTED", roomId, data));

        long count = onlineCounter.count(roomId);
        registry.sendTo(session, WsMessage.of("ONLINE", roomId, Map.of("onlineCount", count)));
        broadcaster.publish(WsMessage.of("ONLINE", roomId, Map.of("onlineCount", count)));
        log.info("WS 连接建立 room={} user={} session={}", roomId, userId, session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Long roomId = attr(session, "roomId");
        Long userId = attr(session, "userId");
        if (roomId == null) {
            return;
        }
        String nickname = (String) session.getAttributes().get("nickname");
        WsMessage req;
        try {
            req = objectMapper.readValue(message.getPayload(), WsMessage.class);
        } catch (Exception e) {
            registry.sendTo(session, WsMessage.of("ERROR", roomId,
                    Map.of("code", 40001, "message", "消息格式错误")));
            return;
        }
        String type = req.getType() == null ? "" : req.getType();
        switch (type) {
            case "PING" -> {
                onlineCounter.heartbeat(roomId, session.getId());
                registry.sendTo(session, WsMessage.of("PONG", roomId, Map.of()));
            }
            case "DANMAKU" -> {
                if (userId == null) {
                    registry.sendTo(session, WsMessage.of("ERROR", roomId,
                            Map.of("code", 40101, "message", "请先登录后互动")));
                    return;
                }
                if (!roomLive(roomId, session)) {
                    return;
                }
                Decision decision;
                try {
                    DanmakuSendRequest send = toSendRequest(req.getData());
                    decision = governor.submit(roomId, userId, nickname, send);
                } catch (Exception e) {
                    log.warn("弹幕处理失败 room={} user={}：{}", roomId, userId, e.getMessage());
                    registry.sendTo(session, WsMessage.of("ERROR", roomId,
                            Map.of("code", 50001, "message", "弹幕处理失败，请稍后重试")));
                    return;
                }
                if (!decision.isAccepted()) {
                    Map<String, Object> err = new LinkedHashMap<>();
                    err.put("code", 42201);
                    err.put("message", decision.getMessage());
                    err.put("decision", decision.getAction());
                    err.put("rule", decision.getRule());
                    err.put("ruleValue", decision.getRuleValue());
                    err.put("retryAfterMs", decision.getRetryAfterMs());
                    registry.sendTo(session, WsMessage.of("ERROR", roomId, err));
                } else if (decision.isPending()) {
                    registry.sendTo(session, WsMessage.of("SYSTEM", roomId,
                            Map.of("message", "弹幕已提交，等待管理员审核")));
                }
            }
            case "LIKE" -> {
                if (userId == null) {
                    registry.sendTo(session, WsMessage.of("ERROR", roomId,
                            Map.of("code", 40101, "message", "请先登录后互动")));
                    return;
                }
                if (!roomLive(roomId, session)) {
                    return;
                }
                try {
                    int amount = intFrom(req.getData(), "amount", 1);
                    long total = likeService.like(roomId, userId, amount);
                    broadcaster.publish(WsMessage.of("LIKE", roomId,
                            Map.of("likeCount", total, "userId", userId, "amount", amount)));
                } catch (BusinessException e) {
                    Map<String, Object> err = new LinkedHashMap<>();
                    err.put("code", e.getCode());
                    err.put("message", e.getMessage());
                    registry.sendTo(session, WsMessage.of("ERROR", roomId, err));
                } catch (Exception e) {
                    log.warn("点赞处理失败 room={} user={}：{}", roomId, userId, e.getMessage());
                    registry.sendTo(session, WsMessage.of("ERROR", roomId,
                            Map.of("code", 50001, "message", "点赞失败，请稍后重试")));
                }
            }
            case "CLIENT_METRIC" -> {
                log.debug("客户端渲染指标 room={} user={} data={}", roomId, userId, req.getData());
            }
            default -> registry.sendTo(session, WsMessage.of("ERROR", roomId,
                    Map.of("code", 40001, "message", "不支持的消息类型：" + type)));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long roomId = attr(session, "roomId");
        if (roomId == null) {
            return;
        }
        registry.remove(roomId, session);
        onlineCounter.leave(roomId, session.getId());
        Object visitId = session.getAttributes().get("visitId");
        if (visitId instanceof Number) {
            try {
                RoomVisit visit = visitMapper.selectById(((Number) visitId).longValue());
                if (visit != null) {
                    visit.setLeaveTime(TimeUtil.now());
                    visit.setDurationSec((int) Math.max(0,
                            java.time.Duration.between(visit.getJoinTime(), TimeUtil.now()).getSeconds()));
                    visitMapper.updateById(visit);
                }
            } catch (Exception e) {
                log.debug("观看记录更新失败：{}", e.getMessage());
            }
        }
        long count = onlineCounter.count(roomId);
        broadcaster.publish(WsMessage.of("ONLINE", roomId, Map.of("onlineCount", count)));
        log.info("WS 连接关闭 room={} session={}", roomId, session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("WS 传输异常 session={}：{}", session.getId(), exception.getMessage());
    }

    private void increaseViewCount(Long roomId) {
        try {
            LiveRoom room = roomMapper.selectById(roomId);
            if (room != null && "LIVE".equals(room.getStatus())) {
                roomMapper.increaseViewCount(roomId);
            }
        } catch (Exception e) {
            log.debug("观看数自增失败：{}", e.getMessage());
        }
    }

    private boolean roomLive(Long roomId, WebSocketSession session) {
        try {
            LiveRoom room = roomMapper.selectById(roomId);
            if (room == null) {
                registry.sendTo(session, WsMessage.of("ERROR", roomId,
                        Map.of("code", 40401, "message", "直播间不存在")));
                return false;
            }
            if (!"LIVE".equals(room.getStatus())) {
                registry.sendTo(session, WsMessage.of("ERROR", roomId,
                        Map.of("code", 40901, "message", "直播间未开播或已结束")));
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("WS 房间状态查询失败 room={}：{}", roomId, e.getMessage());
            registry.sendTo(session, WsMessage.of("ERROR", roomId,
                    Map.of("code", 50001, "message", "服务暂时不可用，请稍后重试")));
            return false;
        }
    }

    @Override
    public boolean supportsPartialMessages() {
        return false;
    }

    @SuppressWarnings("unchecked")
    private DanmakuSendRequest toSendRequest(Object data) {
        DanmakuSendRequest r = new DanmakuSendRequest();
        if (!(data instanceof Map<?, ?> map)) {
            r.setContent("");
            return r;
        }
        Map<String, Object> m = (Map<String, Object>) map;
        Object content = m.get("content");
        r.setContent(content == null ? "" : String.valueOf(content));
        r.setColor(m.get("color") == null ? "#FFFFFF" : String.valueOf(m.get("color")));
        r.setFontSize(intFrom(m, "fontSize", 18));
        r.setMode(intFrom(m, "mode", 1));
        return r;
    }

    @SuppressWarnings("unchecked")
    private int intFrom(Object data, String key, int defaultValue) {
        if (!(data instanceof Map<?, ?> map)) {
            return defaultValue;
        }
        Map<String, Object> m = (Map<String, Object>) map;
        Object v = m.get(key);
        return v instanceof Number ? ((Number) v).intValue() : defaultValue;
    }

    private Long attr(WebSocketSession session, String key) {
        Object v = session.getAttributes().get(key);
        return v instanceof Number ? ((Number) v).longValue() : null;
    }

    /** 昵称以数据库为准，避免改资料后 WebSocket 仍显示 token 里的旧昵称 */
    private String resolveNickname(Long userId, WebSocketSession session) {
        String fallback = (String) session.getAttributes().get("nickname");
        if (userId == null) {
            return fallback;
        }
        try {
            SysUser user = userMapper.selectById(userId);
            if (user != null && user.getNickname() != null && !user.getNickname().isBlank()) {
                return user.getNickname();
            }
        } catch (Exception e) {
            log.debug("读取用户昵称失败 userId={}：{}", userId, e.getMessage());
        }
        return fallback;
    }
}
