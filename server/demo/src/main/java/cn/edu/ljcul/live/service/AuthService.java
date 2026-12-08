package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.common.ResultCode;
import cn.edu.ljcul.live.dto.request.ChangePasswordRequest;
import cn.edu.ljcul.live.dto.request.LoginRequest;
import cn.edu.ljcul.live.dto.request.ProfileUpdateRequest;
import cn.edu.ljcul.live.dto.request.RegisterRequest;
import cn.edu.ljcul.live.dto.vo.LoginVO;
import cn.edu.ljcul.live.dto.vo.UserVO;
import cn.edu.ljcul.live.entity.SysUser;
import cn.edu.ljcul.live.mapper.SysUserMapper;
import cn.edu.ljcul.live.security.JwtTokenProvider;
import cn.edu.ljcul.live.security.SecurityUtils;
import cn.edu.ljcul.live.util.RedisKeys;
import cn.edu.ljcul.live.util.TimeUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MAX_LOGIN_FAILURES = 5;
    private static final long LOGIN_LOCK_SECONDS = 900L;

    /** 与 BCrypt 同耗时的哑哈希，避免用户名不存在时响应明显更快（账号枚举） */
    private static final String DUMMY_HASH =
            "$2a$10$dHy/w5UNWYdqzbmVSp0hT.jsaWt7yWqRx/V2bo5mDyZjgdMt5tZoA";

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final StringRedisTemplate redisTemplate;

    public UserVO register(RegisterRequest req) {
        String role = normalizeRegisterRole(req.getRole());

        Long count = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, req.getUsername()));
        if (count != null && count > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "用户名已存在");
        }
        Long phoneCount = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getPhone, req.getPhone()));
        if (phoneCount != null && phoneCount > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该手机号已注册");
        }

        // 唯一键冲突兜底，避免并发注册返回 500
        SysUser user = new SysUser();
        user.setUsername(req.getUsername());
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setNickname(req.getNickname());
        user.setPhone(req.getPhone());
        user.setRole(role);
        user.setStatus(1);
        user.setDeleted(0);
        user.setCreatedAt(TimeUtil.now());
        user.setUpdatedAt(TimeUtil.now());
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ResultCode.CONFLICT, "用户名或手机号已存在");
        }

        return toVO(user);
    }

    /** 角色白名单：公开注册只允许普通用户与主播，管理员不可注册 */
    private String normalizeRegisterRole(String role) {
        String r = StringUtils.hasText(role) ? role : "USER";
        if (!List.of("USER", "STREAMER").contains(r)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "注册角色只能是 USER 或 STREAMER");
        }
        return r;
    }

    public LoginVO login(LoginRequest req, String clientIp) {
        String failKey = RedisKeys.loginFail(clientIp,
                req.getUsername().toLowerCase(Locale.ROOT));
        ensureNotLocked(failKey);

        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, req.getUsername()));
        // 无论用户是否存在都执行一次 BCrypt 比对，避免通过响应时间枚举账号
        String hash = user == null ? DUMMY_HASH : user.getPassword();
        boolean matched = passwordEncoder.matches(req.getPassword(), hash);
        if (user == null || !matched) {
            recordLoginFailure(failKey);
            throw new BusinessException(ResultCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BusinessException(ResultCode.FORBIDDEN, "账号已被禁用，请联系管理员");
        }
        clearLoginFailure(failKey);

        String token = tokenProvider.createToken(
                user.getId(), user.getUsername(), user.getNickname(), user.getRole());
        LoginVO vo = new LoginVO();
        vo.setToken(token);
        vo.setExpiresIn(tokenProvider.expirationMs());
        vo.setUser(toVO(user));
        return vo;
    }

    public UserVO me() {
        Long id = SecurityUtils.requireUserId();
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        return toVO(user);
    }

    public UserVO updateProfile(ProfileUpdateRequest req) {
        Long userId = SecurityUtils.requireUserId();
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        if (req.getNickname() != null) {
            String nickname = req.getNickname().trim();
            if (nickname.isEmpty()) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "昵称不能为空");
            }
            user.setNickname(nickname);
        }
        if (req.getAvatar() != null) {
            String avatar = req.getAvatar().trim();
            user.setAvatar(avatar.isEmpty() ? null : avatar);
        }
        user.setUpdatedAt(TimeUtil.now());
        userMapper.updateById(user);
        return toVO(user);
    }

    public void logout(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return;
        }
        try {
            Claims claims = tokenProvider.parse(authorizationHeader.substring(7));
            String jti = claims.getId();
            long remain = tokenProvider.remainingMs(claims);
            if (jti != null && remain > 0) {
                redisTemplate.opsForValue().set(RedisKeys.tokenBlacklist(jti), "1",
                        Duration.ofMillis(remain));
            }
        } catch (Exception ignored) {
            // token 已失效，无需加入黑名单
        }
    }

    public void changePassword(ChangePasswordRequest req) {
        Long userId = SecurityUtils.requireUserId();
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        if (!passwordEncoder.matches(req.getOldPassword(), user.getPassword())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "原密码不正确");
        }
        if (req.getOldPassword().equals(req.getNewPassword())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "新密码不能与原密码相同");
        }
        user.setPassword(passwordEncoder.encode(req.getNewPassword()));
        user.setUpdatedAt(TimeUtil.now());
        userMapper.updateById(user);
        invalidateTokens(userId);
    }

    /**
     * 使指定用户在此时间点之前签发的 token 全部失效。
     * Redis 不可用时仅记录告警，不影响业务主流程。
     */
    public void invalidateTokens(Long userId) {
        if (userId == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(RedisKeys.tokenInvalidBefore(userId),
                    String.valueOf(System.currentTimeMillis()),
                    Duration.ofMillis(tokenProvider.expirationMs() + 60_000L));
        } catch (Exception e) {
            log.warn("token 失效标记写入失败 userId={}：{}", userId, e.getMessage());
        }
    }

    public UserVO toVO(SysUser u) {
        UserVO vo = new UserVO();
        vo.setId(u.getId());
        vo.setUsername(u.getUsername());
        vo.setNickname(u.getNickname());
        vo.setAvatar(u.getAvatar());
        vo.setRole(u.getRole());
        vo.setStatus(u.getStatus());
        vo.setCreatedAt(TimeUtil.fmt(u.getCreatedAt()));
        return vo;
    }

    private void ensureNotLocked(String failKey) {
        String value;
        try {
            value = redisTemplate.opsForValue().get(failKey);
        } catch (Exception e) {
            log.warn("登录限流查询失败，按未锁定处理：{}", e.getMessage());
            return;
        }
        if (value == null) {
            return;
        }
        try {
            if (Integer.parseInt(value) >= MAX_LOGIN_FAILURES) {
                long seconds = LOGIN_LOCK_SECONDS;
                try {
                    Long ttl = redisTemplate.getExpire(failKey);
                    if (ttl != null && ttl > 0) {
                        seconds = ttl;
                    }
                } catch (Exception e) {
                    log.warn("登录锁定时长查询失败，按默认值处理：{}", e.getMessage());
                }
                throw new BusinessException(ResultCode.RATE_LIMITED,
                        "登录失败次数过多，请 " + Math.max(1, seconds / 60) + " 分钟后再试");
            }
        } catch (NumberFormatException ignored) {
            // 脏数据按未锁定处理
        }
    }

    private void recordLoginFailure(String failKey) {
        Long fails;
        try {
            fails = redisTemplate.opsForValue().increment(failKey);
            redisTemplate.expire(failKey, Duration.ofSeconds(LOGIN_LOCK_SECONDS));
        } catch (Exception e) {
            log.warn("登录失败计数写入失败：{}", e.getMessage());
            return;
        }
        if (fails != null && fails >= MAX_LOGIN_FAILURES) {
            throw new BusinessException(ResultCode.RATE_LIMITED,
                    "登录失败次数过多，请 15 分钟后再试");
        }
    }

    private void clearLoginFailure(String failKey) {
        try {
            redisTemplate.delete(failKey);
        } catch (Exception e) {
            log.warn("登录失败计数清理失败：{}", e.getMessage());
        }
    }
}
