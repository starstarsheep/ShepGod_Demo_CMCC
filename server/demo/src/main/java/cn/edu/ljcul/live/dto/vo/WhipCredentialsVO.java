package cn.edu.ljcul.live.dto.vo;

import lombok.Data;

@Data
public class WhipCredentialsVO {
    private String whipUrl;
    private String app;
    private String stream;
    private long expiresIn;
}
