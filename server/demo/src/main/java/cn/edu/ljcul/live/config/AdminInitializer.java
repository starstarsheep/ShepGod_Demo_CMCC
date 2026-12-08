package cn.edu.ljcul.live.config;

import cn.edu.ljcul.live.entity.SysUser;
import cn.edu.ljcul.live.mapper.SysUserMapper;
import cn.edu.ljcul.live.util.TimeUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{12,64}$");

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Value("${live.admin.username:admin}")
    private String username;

    @Value("${live.admin.initial-password:}")
    private String initialPassword;

    @Override
    public void run(ApplicationArguments args) {
        Long admins = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, "ADMIN"));
        if (admins != null && admins > 0) {
            log.info("系统管理员已存在，跳过初始化");
            return;
        }
        if (initialPassword == null || !PASSWORD_PATTERN.matcher(initialPassword).matches()) {
            throw new IllegalStateException(
                    "数据库不存在管理员，且 ADMIN_INITIAL_PASSWORD 未配置或强度不足："
                            + "至少 12 位且同时包含字母和数字");
        }
        String adminName = username == null || username.isBlank() ? "admin" : username.trim();
        if (!adminName.matches("^[A-Za-z0-9_]{3,32}$")) {
            throw new IllegalStateException(
                    "ADMIN_USERNAME 非法：只能包含字母、数字和下划线，长度 3~32");
        }

        SysUser admin = new SysUser();
        admin.setUsername(adminName);
        admin.setPassword(passwordEncoder.encode(initialPassword));
        admin.setNickname("系统管理员");
        admin.setRole("ADMIN");
        admin.setStatus(1);
        admin.setDeleted(0);
        admin.setCreatedAt(TimeUtil.now());
        admin.setUpdatedAt(TimeUtil.now());
        try {
            userMapper.insert(admin);
            log.warn("已根据环境变量创建初始管理员 [{}]，请登录后立即修改密码", adminName);
        } catch (DuplicateKeyException e) {
            // 多实例同时启动时由唯一索引兜底
            log.info("管理员已被其他实例创建，跳过初始化");
        }
    }
}
