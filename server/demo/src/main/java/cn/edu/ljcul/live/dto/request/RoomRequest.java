package cn.edu.ljcul.live.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RoomRequest {
    @NotBlank(message = "直播标题不能为空")
    @Size(max = 128, message = "标题最长 128 字符")
    private String title;

    @Size(max = 500, message = "简介最长 500 字符")
    private String description;

    @Size(max = 32, message = "分类最长 32 字符")
    private String category;

    @Size(max = 255, message = "封面地址最长 255 字符")
    @Pattern(regexp = "^$|^https?://\\S+$|^/\\S*$", message = "封面地址必须是 http/https URL 或以 / 开头的相对路径")
    private String coverUrl;

    @Size(max = 255, message = "播放地址最长 255 字符")
    @Pattern(regexp = "^$|^https?://\\S+$", message = "播放地址必须是 http/https URL")
    private String playUrl;
}
