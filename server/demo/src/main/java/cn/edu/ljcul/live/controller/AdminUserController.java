package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.PageResult;
import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.request.RoleRequest;
import cn.edu.ljcul.live.dto.request.StatusRequest;
import cn.edu.ljcul.live.dto.vo.UserVO;
import cn.edu.ljcul.live.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "后台-用户管理")
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminService adminService;

    @Operation(summary = "用户分页列表")
    @GetMapping
    public R<PageResult<UserVO>> users(@RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "10") int size,
                                       @RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) String role) {
        return R.ok(adminService.users(page, size, keyword, role));
    }

    @Operation(summary = "启用/禁用用户")
    @PutMapping("/{id}/status")
    public R<Object> status(@PathVariable Long id, @Valid @RequestBody StatusRequest req) {
        adminService.updateUserStatus(id, req.getStatus());
        return R.ok();
    }

    @Operation(summary = "调整用户角色")
    @PutMapping("/{id}/role")
    public R<Object> role(@PathVariable Long id, @Valid @RequestBody RoleRequest req) {
        adminService.updateUserRole(id, req.getRole());
        return R.ok();
    }

    @Operation(summary = "删除用户")
    @DeleteMapping("/{id}")
    public R<Object> delete(@PathVariable Long id) {
        adminService.deleteUser(id);
        return R.ok();
    }
}
