package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.PageResult;
import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.vo.RoomVO;
import cn.edu.ljcul.live.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "后台-直播间管理")
@RestController
@RequestMapping("/api/admin/rooms")
@RequiredArgsConstructor
public class AdminRoomController {

    private final AdminService adminService;

    @Operation(summary = "全量直播间分页")
    @GetMapping
    public R<PageResult<RoomVO>> rooms(@RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "10") int size,
                                       @RequestParam(required = false) String status) {
        return R.ok(adminService.rooms(page, size, status));
    }

    @Operation(summary = "强制关播")
    @PostMapping("/{id}/close")
    public R<Object> close(@PathVariable Long id) {
        adminService.forceClose(id);
        return R.ok();
    }

    @Operation(summary = "删除直播间")
    @DeleteMapping("/{id}")
    public R<Object> delete(@PathVariable Long id) {
        adminService.deleteRoom(id);
        return R.ok();
    }
}
