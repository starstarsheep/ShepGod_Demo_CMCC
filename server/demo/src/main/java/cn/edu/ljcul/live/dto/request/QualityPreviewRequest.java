package cn.edu.ljcul.live.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 策略预览请求：只做评分演示，不落库、不广播 */
@Data
public class QualityPreviewRequest {

    @NotBlank(message = "请输入待检测的弹幕内容")
    @Size(max = 200, message = "内容最长 200 字符")
    private String content;

    @Min(value = 0, message = "roomId 不能为负数")
    private Long roomId = 0L;
}
