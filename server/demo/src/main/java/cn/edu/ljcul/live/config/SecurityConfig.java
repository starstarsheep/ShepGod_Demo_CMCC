package cn.edu.ljcul.live.config;

import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.common.ResultCode;
import cn.edu.ljcul.live.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ObjectMapper objectMapper;

    @Value("${live.cors.allowed-origins:}")
    private String allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, resp, e) -> writeError(resp, 401,
                                ResultCode.UNAUTHORIZED.getCode(), "未登录或登录已过期"))
                        .accessDeniedHandler((req, resp, e) -> writeError(resp, 403,
                                ResultCode.FORBIDDEN.getCode(), "权限不足")))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/auth/login", "/api/auth/register",
                                "/api/srs/hooks/**",
                                "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**",
                                "/actuator/health", "/actuator/health/**", "/actuator/info",
                                "/error").permitAll()
                        // 精确规则放在通配之前：这些是登录用户专属，不能被 /api/rooms/* 匿名放行
                        .requestMatchers(HttpMethod.GET, "/api/rooms/my",
                                "/api/rooms/history").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/api/rooms", "/api/rooms/*",
                                "/api/rooms/*/danmaku", "/api/rooms/*/like-count",
                                "/api/rooms/*/online", "/api/rooms/*/danmaku-config").permitAll()
                        .requestMatchers("/ws/**").permitAll()
                        .requestMatchers("/api/admin/**", "/actuator/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private void writeError(jakarta.servlet.http.HttpServletResponse resp,
                            int status, int code, String message) throws java.io.IOException {
        resp.setStatus(status);
        resp.setContentType("application/json;charset=UTF-8");
        resp.getWriter().write(objectMapper.writeValueAsString(R.fail(code, message)));
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        List<String> configuredOrigins = allowedOriginList();
        return request -> {
            CorsConfiguration config = new CorsConfiguration();
            List<String> origins = new ArrayList<>(configuredOrigins);
            String origin = request.getHeader("Origin");
            // 白名单未配置时仍放行同源请求：浏览器对同源 POST 也会携带 Origin
            if (origin != null && isSameOrigin(request, origin) && !origins.contains(origin)) {
                origins.add(origin);
            }
            config.setAllowedOrigins(origins);
            config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
            config.setAllowedHeaders(List.of("*"));
            config.setExposedHeaders(List.of("Authorization"));
            config.setAllowCredentials(!origins.isEmpty());
            config.setMaxAge(3600L);
            return config;
        };
    }

    private List<String> allowedOriginList() {
        if (allowedOrigins == null || allowedOrigins.isBlank()) {
            return List.of();
        }
        return Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private boolean isSameOrigin(HttpServletRequest request, String origin) {
        String scheme = request.getScheme();
        int port = request.getServerPort();
        boolean defaultPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        StringBuilder expected = new StringBuilder(scheme)
                .append("://").append(request.getServerName());
        if (!defaultPort && port > 0) {
            expected.append(':').append(port);
        }
        return expected.toString().equalsIgnoreCase(origin);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
