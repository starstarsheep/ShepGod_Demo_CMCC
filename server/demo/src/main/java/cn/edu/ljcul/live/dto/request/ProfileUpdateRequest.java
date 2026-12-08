package cn.edu.ljcul.live.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ProfileUpdateRequest {

    @Size(max = 64, message = "昵称最长 64 字符")
    private String nickname;

    @Size(max = 255, message = "头像地址最长 255 字符")
    @Pattern(regexp = "^$|^https?://\\S+$|^/\\S*$", message = "头像地址必须是 http/https URL 或以 / 开头的相对路径")
    private String avatar;
}
