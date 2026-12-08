package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.PageResult;
import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.vo.AuditLogVO;
import cn.edu.ljcul.live.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "后台-治理审计日志")
@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
public class AdminLogController {

    private final AdminService adminService;

    @Operation(summary = "治理决策日志分页")
    @GetMapping
    public R<PageResult<AuditLogVO>> logs(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size,
                                          @RequestParam(required = false) Long roomId,
                                          @RequestParam(required = false) String action) {
        return R.ok(adminService.logs(page, size, roomId, action));
    }
}
