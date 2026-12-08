package cn.edu.ljcul.live.common;

import lombok.Getter;

@Getter
public enum ResultCode {

    SUCCESS(0, "success"),
    PARAM_ERROR(40001, "参数校验失败"),
    UNAUTHORIZED(40101, "未登录或登录已过期"),
    FORBIDDEN(40301, "权限不足"),
    NOT_FOUND(40401, "资源不存在"),
    CONFLICT(40901, "业务状态冲突"),
    DANMAKU_REJECTED(42201, "弹幕未通过治理规则"),
    RATE_LIMITED(42901, "系统繁忙，请稍后再试"),
    INTERNAL_ERROR(50001, "服务端内部错误");

    private final int code;
    private final String message;

    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
