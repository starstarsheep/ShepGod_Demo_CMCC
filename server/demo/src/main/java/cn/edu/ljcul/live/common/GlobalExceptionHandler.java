package cn.edu.ljcul.live.common;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public R<Object> handleBusiness(BusinessException e) {
        return R.fail(e.getCode(), e.getMessage(), e.getData());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public R<Object> handleValid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining("；"));
        return R.fail(ResultCode.PARAM_ERROR.getCode(), msg.isEmpty() ? "参数校验失败" : msg);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public R<Object> handleConstraint(ConstraintViolationException e) {
        return R.fail(ResultCode.PARAM_ERROR.getCode(), e.getMessage());
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, HttpMessageNotReadableException.class})
    public R<Object> handleBadRequest(Exception e) {
        log.debug("请求参数解析失败：{}", e.getMessage());
        return R.fail(ResultCode.PARAM_ERROR.getCode(), "请求参数格式错误");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public R<Object> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.debug("请求参数类型不匹配：{}", e.getMessage());
        return R.fail(ResultCode.PARAM_ERROR.getCode(), "请求参数类型错误：" + e.getName());
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public R<Object> handleDuplicateKey(DuplicateKeyException e) {
        log.debug("唯一键冲突：{}", e.getMessage());
        return R.fail(ResultCode.CONFLICT.getCode(), "数据已存在，请勿重复提交");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public R<Object> handleDataIntegrity(DataIntegrityViolationException e) {
        log.warn("数据完整性校验失败：{}", e.getMessage());
        return R.fail(ResultCode.PARAM_ERROR.getCode(), "数据不符合约束，请检查后重试");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public R<Object> handleIllegal(IllegalArgumentException e) {
        return R.fail(ResultCode.PARAM_ERROR.getCode(), e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public R<Object> handleUnknown(Exception e) {
        log.error("未处理异常", e);
        return R.fail(ResultCode.INTERNAL_ERROR.getCode(), "服务端内部错误，请稍后重试");
    }
}
