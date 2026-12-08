package cn.edu.ljcul.live.websocket;

import cn.edu.ljcul.live.entity.SysUser;
import cn.edu.ljcul.live.mapper.LiveRoomMapper;
import cn.edu.ljcul.live.mapper.SysUserMapper;
import cn.edu.ljcul.live.security.JwtTokenProvider;
import cn.edu.ljcul.live.util.RedisKeys;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.net.URI;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtHandshakeInterceptor implements HandshakeInterceptor {

    private final JwtTokenProvider tokenProvider;
    private final StringRedisTemplate redisTemplate;
    private final LiveRoomMapper roomMapper;
    private final SysUserMapper userMapper;

    @Value("${live.cors.allowed-origins:}")
    private String allowedOrigins;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        if (!(request instanceof ServletServerHttpRequest servletRequest)) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            return false;
        }
        if (!isOriginAllowed(request)) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }

        String token = servletRequest.getServletRequest().getParameter("token");
        String roomIdParam = servletRequest.getServletRequest().getParameter("roomId");
        if (roomIdParam == null) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        long roomId;
        try {
            roomId = Long.parseLong(roomIdParam);
        } catch (NumberFormatException e) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            return false;
        }
        if (roomId <= 0) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            return false;
        }
        try {
            if (roomMapper.selectById(roomId) == null) {
                response.setStatusCode(HttpStatus.NOT_FOUND);
                return false;
            }
        } catch (Exception e) {
            log.warn("WebSocket 握手校验房间失败 roomId={}：{}", roomId, e.getMessage());
            response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
            return false;
        }

        if (token == null || token.isBlank()) {
            attributes.put("roomId", roomId);
            return true;
        }

        try {
            Claims claims = tokenProvider.parse(token);
            if (isRevoked(claims)) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            Object uid = claims.get("userId");
            if (!(uid instanceof Number)) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            // 以数据库中的账号状态与角色为准，避免 24 小时有效期内沿用旧身份
            SysUser user = userMapper.selectById(((Number) uid).longValue());
            if (user == null || (user.getStatus() != null && user.getStatus() == 0)) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            attributes.put("userId", user.getId());
            attributes.put("username", user.getUsername());
            attributes.put("role", user.getRole());
            attributes.put("nickname", user.getNickname());
            attributes.put("roomId", roomId);
            return true;
        } catch (Exception e) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
    }

    /** Redis 故障时放行（JWT 签名与过期仍已校验），避免缓存抖动导致无法连接 */
    private boolean isRevoked(Claims claims) {
        try {
            String jti = claims.getId();
            if (jti != null && Boolean.TRUE.equals(
                    redisTemplate.hasKey(RedisKeys.tokenBlacklist(jti)))) {
                return true;
            }
            Object uid = claims.get("userId");
            if (!(uid instanceof Number)) {
                return false;
            }
            String invalidBefore = redisTemplate.opsForValue()
                    .get(RedisKeys.tokenInvalidBefore(((Number) uid).longValue()));
            if (invalidBefore == null) {
                return false;
            }
            Date issuedAt = claims.getIssuedAt();
            long iat = issuedAt == null ? 0L : issuedAt.getTime();
            return iat < Long.parseLong(invalidBefore);
        } catch (NumberFormatException e) {
            return false;
        } catch (Exception e) {
            log.warn("WebSocket 握手吊销状态查询失败，按放行处理：{}", e.getMessage());
            return false;
        }
    }

    /**
     * 浏览器一定会带 Origin：允许同源与配置白名单，其余拒绝。
     * 非浏览器客户端不带 Origin 时放行（仍需有效 JWT）。
     */
    private boolean isOriginAllowed(ServerHttpRequest request) {
        String origin = request.getHeaders().getOrigin();
        if (origin == null || origin.isBlank()) {
            return true;
        }
        if ("null".equalsIgnoreCase(origin)) {
            return false;
        }
        try {
            URI originUri = URI.create(origin);
            if (isSameOrigin(originUri, request.getURI())) {
                return true;
            }
            return allowedOriginSet().contains(origin);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private Set<String> allowedOriginSet() {
        Set<String> result = new HashSet<>();
        if (allowedOrigins == null || allowedOrigins.isBlank()) {
            return result;
        }
        Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(result::add);
        return result;
    }

    private boolean isSameOrigin(URI origin, URI request) {
        return equalsIgnoreCase(origin.getScheme(), request.getScheme())
                && equalsIgnoreCase(origin.getHost(), request.getHost())
                && normalizePort(origin) == normalizePort(request);
    }

    private boolean equalsIgnoreCase(String a, String b) {
        return a != null && b != null && a.equalsIgnoreCase(b);
    }

    private int normalizePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        return switch (scheme) {
            case "https", "wss" -> 443;
            case "http", "ws" -> 80;
            default -> -1;
        };
    }
}
