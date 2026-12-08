package cn.edu.ljcul.live.websocket;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 所有会话都用 {@link ConcurrentWebSocketSessionDecorator} 包装：
 * 限制单次发送耗时与缓冲上限，慢客户端不会阻塞整个房间的广播线程。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RoomSessionRegistry {

    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int BUFFER_SIZE_LIMIT = 512 * 1024;

    private final Map<Long, Map<String, WebSocketSession>> rooms = new ConcurrentHashMap<>();
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;

    public void add(Long roomId, WebSocketSession session) {
        WebSocketSession decorated = new ConcurrentWebSocketSessionDecorator(
                session, SEND_TIME_LIMIT_MS, BUFFER_SIZE_LIMIT);
        sessions.put(session.getId(), decorated);
        rooms.computeIfAbsent(roomId, k -> new ConcurrentHashMap<>())
                .put(session.getId(), decorated);
    }

    public void remove(Long roomId, WebSocketSession session) {
        String sessionId = session.getId();
        sessions.remove(sessionId);
        Map<String, WebSocketSession> roomSessions = rooms.get(roomId);
        if (roomSessions != null) {
            roomSessions.remove(sessionId);
            if (roomSessions.isEmpty()) {
                rooms.remove(roomId, roomSessions);
            }
        }
    }

    public int localCount(Long roomId) {
        Map<String, WebSocketSession> roomSessions = rooms.get(roomId);
        return roomSessions == null ? 0 : roomSessions.size();
    }

    public void closeRoom(Long roomId, String reason) {
        Map<String, WebSocketSession> roomSessions = rooms.get(roomId);
        if (roomSessions == null || roomSessions.isEmpty()) {
            return;
        }
        TextMessage text = toTextMessage(WsMessage.of("SYSTEM", roomId,
                Map.of("message", reason == null ? "直播间已结束" : reason)));
        for (WebSocketSession session : new ArrayList<>(roomSessions.values())) {
            try {
                if (text != null && session.isOpen()) {
                    session.sendMessage(text);
                }
                if (session.isOpen()) {
                    session.close(CloseStatus.POLICY_VIOLATION);
                }
            } catch (Exception e) {
                log.warn("关闭房间会话失败 session={}：{}", session.getId(), e.getMessage());
            }
        }
    }

    public void broadcast(Long roomId, WsMessage message) {
        Map<String, WebSocketSession> roomSessions = rooms.get(roomId);
        if (roomSessions == null || roomSessions.isEmpty()) {
            return;
        }
        TextMessage text = toTextMessage(message);
        if (text == null) {
            return;
        }
        for (WebSocketSession session : roomSessions.values()) {
            if (!session.isOpen()) {
                continue;
            }
            try {
                session.sendMessage(text);
            } catch (Exception e) {
                log.warn("WS 推送失败，session={}：{}", session.getId(), e.getMessage());
            }
        }
    }

    public void sendTo(WebSocketSession session, WsMessage message) {
        if (session == null || !session.isOpen()) {
            return;
        }
        TextMessage text = toTextMessage(message);
        if (text == null) {
            return;
        }
        WebSocketSession target = sessions.get(session.getId());
        try {
            if (target != null) {
                if (target.isOpen()) {
                    target.sendMessage(text);
                }
                return;
            }
            synchronized (session) {
                session.sendMessage(text);
            }
        } catch (Exception e) {
            log.warn("WS 单播失败：{}", e.getMessage());
        }
    }

    private TextMessage toTextMessage(WsMessage message) {
        try {
            return new TextMessage(objectMapper.writeValueAsString(message));
        } catch (Exception e) {
            log.error("WS 消息序列化失败", e);
            return null;
        }
    }
}
