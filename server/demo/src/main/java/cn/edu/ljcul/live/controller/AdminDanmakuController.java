package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.PageResult;
import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.request.RejectRequest;
import cn.edu.ljcul.live.dto.vo.DanmakuVO;
import cn.edu.ljcul.live.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "后台-弹幕审核")
@RestController
@RequestMapping("/api/admin/danmaku")
@RequiredArgsConstructor
public class AdminDanmakuController {

    private final AdminService adminService;

    @Operation(summary = "弹幕分页（支持按状态/房间/关键词筛选）")
    @GetMapping
    public R<PageResult<DanmakuVO>> list(@RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "20") int size,
                                         @RequestParam(required = false) String status,
                                         @RequestParam(required = false) Long roomId,
                                         @RequestParam(required = false) String keyword) {
        return R.ok(adminService.danmakuList(page, size, status, roomId, keyword));
    }

    @Operation(summary = "审核通过并立即广播")
    @PostMapping("/{id}/approve")
    public R<DanmakuVO> approve(@PathVariable Long id) {
        return R.ok(adminService.approve(id));
    }

    @Operation(summary = "拒绝弹幕")
    @PostMapping("/{id}/reject")
    public R<Object> reject(@PathVariable Long id,
                            @Valid @RequestBody(required = false) RejectRequest req) {
        adminService.reject(id, req);
        return R.ok();
    }

    @Operation(summary = "删除弹幕")
    @DeleteMapping("/{id}")
    public R<Object> delete(@PathVariable Long id) {
        adminService.deleteDanmaku(id);
        return R.ok();
    }
}
