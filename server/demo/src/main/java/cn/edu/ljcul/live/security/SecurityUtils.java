package cn.edu.ljcul.live.security;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.common.ResultCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Optional<LoginUser> current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }

    public static Long userId() {
        return current().map(LoginUser::getUserId).orElse(null);
    }

    public static String role() {
        return current().map(LoginUser::getRole).orElse(null);
    }

    public static String username() {
        return current().map(LoginUser::getUsername).orElse(null);
    }

    public static boolean isAdmin() {
        return "ADMIN".equals(role());
    }

    public static boolean isStreamer() {
        return "STREAMER".equals(role()) || isAdmin();
    }

    public static Long requireUserId() {
        Long id = userId();
        if (id == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "请先登录");
        }
        return id;
    }

    public static void requireAdmin() {
        if (!isAdmin()) {
            throw new BusinessException(ResultCode.FORBIDDEN, "需要管理员权限");
        }
    }
}
