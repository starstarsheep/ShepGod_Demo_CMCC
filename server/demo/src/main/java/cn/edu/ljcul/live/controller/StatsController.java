package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.vo.StatsVO;
import cn.edu.ljcul.live.service.StatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@Tag(name = "后台-数据统计", description = "平台概览、弹幕趋势、治理效果、热门直播间")
@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    @Operation(summary = "平台数据概览")
    @GetMapping("/overview")
    public R<StatsVO> overview() {
        return R.ok(statsService.overview());
    }

    @Operation(summary = "近 N 日弹幕趋势")
    @GetMapping("/danmaku-trend")
    public R<List<Map<String, Object>>> trend(@RequestParam(defaultValue = "7") int days) {
        return R.ok(statsService.trend(days));
    }

    @Operation(summary = "治理效果统计（通过率、各规则拦截占比）")
    @GetMapping("/governance")
    public R<Map<String, Object>> governance(@RequestParam(defaultValue = "7") int days) {
        return R.ok(statsService.governance(days));
    }

    @Operation(summary = "弹幕量最高的直播间")
    @GetMapping("/top-rooms")
    public R<List<Map<String, Object>>> topRooms(@RequestParam(defaultValue = "5") int limit) {
        return R.ok(statsService.topRooms(limit));
    }
}
