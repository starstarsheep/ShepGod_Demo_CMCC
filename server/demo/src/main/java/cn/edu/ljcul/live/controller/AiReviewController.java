package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.engine.AiModerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "AI 弹幕审核", description = "AI 审核开关、当日调用量与命中统计")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/ai")
public class AiReviewController {

    private final AiModerator aiModerator;

    @Operation(summary = "AI 审核运行状态与当日指标")
    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(aiModerator.stats());
    }
}
