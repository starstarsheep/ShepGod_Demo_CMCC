package cn.edu.ljcul.live.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class DanmakuSendRequest {
    @NotBlank(message = "弹幕内容不能为空")
    @Size(max = 200, message = "弹幕内容过长")
    private String content;

    @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "颜色格式需为 #RRGGBB")
    private String color = "#FFFFFF";

    @Min(value = 12, message = "字号不能小于 12")
    @Max(value = 48, message = "字号不能大于 48")
    private Integer fontSize = 18;

    @Min(value = 1, message = "弹幕模式不合法")
    @Max(value = 3, message = "弹幕模式不合法")
    private Integer mode = 1;
}
