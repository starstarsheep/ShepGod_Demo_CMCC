package cn.edu.ljcul.live.common;

import lombok.Getter;

@Getter
public class BusinessException extends RuntimeException {

    private final int code;
    private final transient Object data;

    public BusinessException(int code, String message, Object data) {
        super(message);
        this.code = code;
        this.data = data;
    }

    public BusinessException(ResultCode rc) {
        this(rc.getCode(), rc.getMessage(), null);
    }

    public BusinessException(ResultCode rc, String message) {
        this(rc.getCode(), message, null);
    }

    public static BusinessException of(ResultCode rc, String message) {
        return new BusinessException(rc, message);
    }
}
