package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.request.ChangePasswordRequest;
import cn.edu.ljcul.live.dto.request.LoginRequest;
import cn.edu.ljcul.live.dto.request.ProfileUpdateRequest;
import cn.edu.ljcul.live.dto.request.RegisterRequest;
import cn.edu.ljcul.live.dto.vo.LoginVO;
import cn.edu.ljcul.live.dto.vo.UserVO;
import cn.edu.ljcul.live.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "认证模块", description = "注册、登录、当前用户、登出、修改密码")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "用户注册")
    @PostMapping("/register")
    public R<UserVO> register(@Valid @RequestBody RegisterRequest req) {
        return R.ok(authService.register(req));
    }

    @Operation(summary = "用户登录，返回 JWT")
    @PostMapping("/login")
    public R<LoginVO> login(@Valid @RequestBody LoginRequest req, HttpServletRequest request) {
        return R.ok(authService.login(req, clientIp(request)));
    }

    @Operation(summary = "获取当前登录用户")
    @GetMapping("/me")
    public R<UserVO> me() {
        return R.ok(authService.me());
    }

    @Operation(summary = "修改个人资料（昵称、头像）")
    @PutMapping("/profile")
    public R<UserVO> updateProfile(@Valid @RequestBody ProfileUpdateRequest req) {
        return R.ok(authService.updateProfile(req));
    }

    @Operation(summary = "修改密码（成功后旧 token 全部失效）")
    @PutMapping("/password")
    public R<Object> changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        authService.changePassword(req);
        return R.ok();
    }

    @Operation(summary = "退出登录（Token 加入黑名单）")
    @PostMapping("/logout")
    public R<Object> logout(@RequestHeader(value = "Authorization", required = false) String auth) {
        authService.logout(auth);
        return R.ok();
    }

    private String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
