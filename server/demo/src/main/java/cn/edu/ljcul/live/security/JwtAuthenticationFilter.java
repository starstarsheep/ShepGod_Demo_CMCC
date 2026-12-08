package cn.edu.ljcul.live.security;

import cn.edu.ljcul.live.entity.SysUser;
import cn.edu.ljcul.live.mapper.SysUserMapper;
import cn.edu.ljcul.live.util.RedisKeys;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Date;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider tokenProvider;
    private final StringRedisTemplate redisTemplate;
    private final SysUserMapper userMapper;

    /**
     * Redis 故障熔断窗口：避免 Redis 抖动时每个请求都等待连接超时导致接口整体变慢。
     * 窗口内跳过吊销检查（JWT 签名与过期仍已校验），30 秒后自动重试。
     */
    private volatile long revocationCheckDisabledUntil = 0L;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);
            return;
        }

        Claims claims;
        try {
            claims = tokenProvider.parse(header.substring(7));
        } catch (Exception ex) {
            log.debug("无效 JWT：{}", ex.getMessage());
            SecurityContextHolder.clearContext();
            chain.doFilter(request, response);
            return;
        }

        Object uid = claims.get("userId");
        if (!(uid instanceof Number)) {
            chain.doFilter(request, response);
            return;
        }
        long userId = ((Number) uid).longValue();

        if (System.currentTimeMillis() >= revocationCheckDisabledUntil) {
            try {
                if (isRevoked(claims, userId)) {
                    writeUnauthorized(response);
                    return;
                }
            } catch (Exception redisEx) {
                // Redis 故障时不能让所有已登录用户失效，也不能让每个请求都卡在连接超时上
                revocationCheckDisabledUntil = System.currentTimeMillis() + 30_000L;
                log.warn("JWT 吊销状态查询失败，30 秒内跳过吊销检查：{}", redisEx.getMessage());
            }
        }

        // 账号状态与角色以数据库为准：token 有效期内被禁用/改角色也能立即生效，无需重新登录
        SysUser user = userMapper.selectById(userId);
        if (user == null || (user.getStatus() != null && user.getStatus() == 0)) {
            log.debug("JWT 对应用户不存在或已被禁用，userId={}", userId);
            writeUnauthorized(response);
            return;
        }

        String role = user.getRole();
        String username = user.getUsername();
        if (role != null && username != null) {
            LoginUser principal = new LoginUser(userId, username, role);
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(
                            principal, null,
                            List.of(new SimpleGrantedAuthority("ROLE_" + role)));
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }
        chain.doFilter(request, response);
    }

    private boolean isRevoked(Claims claims, long userId) {
        String jti = claims.getId();
        if (jti != null && Boolean.TRUE.equals(redisTemplate.hasKey(RedisKeys.tokenBlacklist(jti)))) {
            log.debug("已登出的 JWT 尝试访问，jti={}", jti);
            return true;
        }
        String invalidBefore = redisTemplate.opsForValue().get(RedisKeys.tokenInvalidBefore(userId));
        if (invalidBefore == null) {
            return false;
        }
        try {
            Date issuedAt = claims.getIssuedAt();
            long iat = issuedAt == null ? 0L : issuedAt.getTime();
            if (iat < Long.parseLong(invalidBefore)) {
                log.debug("用户 {} 的旧 JWT 已被吊销", userId);
                return true;
            }
        } catch (NumberFormatException ignored) {
            // 脏数据按未吊销处理
        }
        return false;
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        SecurityContextHolder.clearContext();
        response.setStatus(401);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(
                "{\"code\":40101,\"message\":\"登录已过期，请重新登录\",\"data\":null,\"timestamp\":"
                        + System.currentTimeMillis() + "}");
    }
}
