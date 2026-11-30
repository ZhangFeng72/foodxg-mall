package com.sky.handler;

import com.sky.constant.MessageConstant;
import com.sky.exception.BaseException;
import com.sky.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import javax.servlet.http.HttpServletRequest;
import java.sql.SQLIntegrityConstraintViolationException;

/**
 * 全局异常处理器，处理项目中抛出的业务异常
 * <p>
 * 约定：业务异常返回其自身提示；参数类异常返回可读的校验提示；
 * 其余未预期异常只在服务端记录堆栈，对客户端返回统一提示，避免把
 * 内部实现细节（SQL、堆栈、类名）暴露到公网。
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    private static final String BAD_REQUEST = "请求参数有误";

    /**
     * 捕获业务异常
     */
    @ExceptionHandler(BaseException.class)
    public Result<Void> exceptionHandler(BaseException ex) {
        log.warn("业务异常：{}", ex.getMessage());
        return Result.error(ex.getMessage());
    }

    /**
     * 捕获数据库唯一约束异常
     */
    @ExceptionHandler(SQLIntegrityConstraintViolationException.class)
    public Result<Void> exceptionHandler(SQLIntegrityConstraintViolationException ex) {
        log.error("数据库约束异常：{}", ex.getMessage());
        String message = ex.getMessage();
        if (message != null && message.contains("Duplicate entry")) {
            String[] split = message.split(" ");
            if (split.length > 2) {
                return Result.error(split[2] + MessageConstant.ALREADY_EXISTS);
            }
            return Result.error(MessageConstant.ALREADY_EXISTS);
        }
        return Result.error(MessageConstant.UNKNOWN_ERROR);
    }

    /**
     * @RequestBody 上的 @Valid 校验失败
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        return Result.error(firstFieldMessage(ex.getBindingResult().getFieldError()));
    }

    /**
     * 表单/查询参数绑定校验失败
     */
    @ExceptionHandler(BindException.class)
    public Result<Void> handleBindException(BindException ex) {
        return Result.error(firstFieldMessage(ex.getBindingResult().getFieldError()));
    }

    /**
     * 请求体不是合法 JSON、日期格式不匹配等
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> handleNotReadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        log.warn("请求体解析失败 {}：{}", request.getRequestURI(), ex.getMessage());
        return Result.error(BAD_REQUEST);
    }

    /**
     * 缺少必填参数 / 参数类型不匹配
     */
    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public Result<Void> handleBadRequest(Exception ex) {
        log.warn("参数异常：{}", ex.getMessage());
        return Result.error(BAD_REQUEST);
    }

    /**
     * 请求方法不支持（例如把 GET 接口用 POST 调用）
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<Void> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.warn("请求方法不支持：{}", ex.getMessage());
        return Result.error("请求方法不支持");
    }

    /**
     * Content-Type 不被支持（例如该传 JSON 却提交了表单）
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public Result<Void> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        log.warn("请求 Content-Type 不支持：{}", ex.getMessage());
        return Result.error("请求格式不正确，请使用 application/json");
    }

    /**
     * 上传文件超过大小限制
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Void> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        log.warn("上传文件超过限制：{}", ex.getMessage());
        return Result.error("上传文件超过 20MB 限制");
    }

    /**
     * 兜底：未预期异常。对外统一提示，避免泄露堆栈与实现细节。
     */
    @ExceptionHandler(Exception.class)
    public Result<Void> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("未处理异常 {}：", request.getRequestURI(), ex);
        return Result.error(MessageConstant.UNKNOWN_ERROR);
    }

    private String firstFieldMessage(FieldError fieldError) {
        if (fieldError == null || fieldError.getDefaultMessage() == null) {
            return BAD_REQUEST;
        }
        return fieldError.getDefaultMessage();
    }
}
