package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.request.DanmakuSendRequest;
import cn.edu.ljcul.live.dto.vo.DanmakuVO;
import cn.edu.ljcul.live.service.DanmakuService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "弹幕模块", description = "历史弹幕、HTTP 发送弹幕（与 WebSocket 共用治理引擎）")
@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class DanmakuController {

    private final DanmakuService danmakuService;

    @Operation(summary = "获取历史弹幕（仅已通过）")
    @GetMapping("/{id}/danmaku")
    public R<List<DanmakuVO>> history(@PathVariable Long id,
                                      @RequestParam(defaultValue = "50") int limit,
                                      @RequestParam(required = false) Long beforeId) {
        return R.ok(danmakuService.history(id, limit, beforeId));
    }

    @Operation(summary = "发送弹幕，经过密度/节奏/过载/质量阈值治理")
    @PostMapping("/{id}/danmaku")
    public R<DanmakuVO> send(@PathVariable Long id,
                             @Valid @RequestBody DanmakuSendRequest req) {
        return R.ok(danmakuService.send(id, req));
    }
}
