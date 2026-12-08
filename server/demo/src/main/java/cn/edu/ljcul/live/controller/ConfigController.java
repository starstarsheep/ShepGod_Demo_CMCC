package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.request.DanmakuConfigRequest;
import cn.edu.ljcul.live.dto.request.QualityPreviewRequest;
import cn.edu.ljcul.live.dto.vo.DanmakuConfigVO;
import cn.edu.ljcul.live.entity.LiveRoom;
import cn.edu.ljcul.live.security.SecurityUtils;
import cn.edu.ljcul.live.service.ConfigService;
import cn.edu.ljcul.live.service.RoomService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "弹幕参数配置", description = "本课题核心：密度/节奏/过载/质量阈值可配置、热更新")
@RestController
@RequiredArgsConstructor
public class ConfigController {

    private final ConfigService configService;
    private final RoomService roomService;

    @Operation(summary = "读取房间弹幕配置（无房间配置时回退全局）")
    @GetMapping("/api/rooms/{id}/danmaku-config")
    public R<DanmakuConfigVO> roomConfig(@PathVariable Long id) {
        return R.ok(configService.getConfigVO(id));
    }

    @Operation(summary = "更新房间弹幕配置（主播本人/管理员）")
    @PutMapping("/api/rooms/{id}/danmaku-config")
    public R<DanmakuConfigVO> updateRoomConfig(@PathVariable Long id,
                                               @Valid @RequestBody DanmakuConfigRequest req) {
        LiveRoom room = roomService.requireRoom(id);
        roomService.checkOwner(room);
        req.setRoomId(id);
        return R.ok(configService.update(req, SecurityUtils.userId()));
    }

    @Operation(summary = "读取全局弹幕配置（管理员）")
    @GetMapping("/api/admin/danmaku-config")
    public R<DanmakuConfigVO> globalConfig(@RequestParam(defaultValue = "0") Long roomId) {
        return R.ok(configService.getConfigVO(roomId));
    }

    @Operation(summary = "热更新全局弹幕配置（管理员）")
    @PutMapping("/api/admin/danmaku-config")
    public R<DanmakuConfigVO> updateGlobalConfig(@Valid @RequestBody DanmakuConfigRequest req) {
        req.setRoomId(0L);
        return R.ok(configService.update(req, SecurityUtils.userId()));
    }

    @Operation(summary = "策略预览：按当前阈值与权重给出一条弹幕的分数与档位")
    @PostMapping("/api/admin/danmaku-quality/preview")
    public R<java.util.Map<String, Object>> previewQuality(
            @Valid @RequestBody QualityPreviewRequest req) {
        return R.ok(configService.previewQuality(req.getContent(), req.getRoomId()));
    }
}
