package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.PageResult;
import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.request.RoomRequest;
import cn.edu.ljcul.live.dto.vo.RoomVO;
import cn.edu.ljcul.live.dto.vo.WhipCredentialsVO;
import cn.edu.ljcul.live.security.SecurityUtils;
import cn.edu.ljcul.live.service.RoomService;
import cn.edu.ljcul.live.service.WebRtcService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "直播间模块", description = "直播间浏览、创建、开播关播、推流信息")
@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;
    private final WebRtcService webRtcService;

    @Operation(summary = "直播间分页列表（支持排序：latest/hot/view，可按主播筛选）")
    @GetMapping
    public R<PageResult<RoomVO>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "latest") String sort,
            @RequestParam(required = false) Long streamerId) {
        return R.ok(roomService.list(page, size, status, category, keyword, sort, streamerId));
    }

    @Operation(summary = "我的观看历史（最近观看的直播间）")
    @GetMapping("/history")
    public R<List<RoomVO>> history(@RequestParam(defaultValue = "10") int limit) {
        return R.ok(roomService.history(limit));
    }

    @Operation(summary = "直播间分类及数量统计")
    @GetMapping("/categories")
    public R<List<Map<String, Object>>> categories() {
        return R.ok(roomService.categories());
    }

    @Operation(summary = "我的直播间")
    @GetMapping("/my")
    public R<List<RoomVO>> my() {
        return R.ok(roomService.my());
    }

    @Operation(summary = "直播间详情")
    @GetMapping("/{id}")
    public R<RoomVO> detail(@PathVariable Long id) {
        return R.ok(roomService.detail(id));
    }

    @Operation(summary = "创建直播间（主播/管理员）")
    @PostMapping
    public R<RoomVO> create(@Valid @RequestBody RoomRequest req) {
        return R.ok(roomService.create(req, SecurityUtils.requireUserId()));
    }

    @Operation(summary = "修改直播间")
    @PutMapping("/{id}")
    public R<RoomVO> update(@PathVariable Long id, @Valid @RequestBody RoomRequest req) {
        return R.ok(roomService.update(id, req));
    }

    @Operation(summary = "开播")
    @PostMapping("/{id}/open")
    public R<RoomVO> open(@PathVariable Long id) {
        return R.ok(roomService.open(id));
    }

    @Operation(summary = "关播")
    @PostMapping("/{id}/close")
    public R<RoomVO> close(@PathVariable Long id) {
        return R.ok(roomService.close(id));
    }

    @Operation(summary = "删除直播间（管理员）")
    @DeleteMapping("/{id}")
    public R<Object> delete(@PathVariable Long id) {
        roomService.delete(id);
        return R.ok();
    }

    @Operation(summary = "获取 WHIP 推流地址（主播本人/管理员，浏览器可直接调摄像头开播）")
    @GetMapping("/{id}/whip")
    public R<WhipCredentialsVO> whip(@PathVariable Long id) {
        return R.ok(webRtcService.credentials(id));
    }

    @Operation(summary = "实时在线人数")
    @GetMapping("/{id}/online")
    public R<Map<String, Object>> online(@PathVariable Long id) {
        return R.ok(roomService.online(id));
    }
}
