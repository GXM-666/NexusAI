package com.jarytech.nexus.iam.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.jarytech.nexus.common.error.ApiErrorResponse;
import com.jarytech.nexus.common.error.NexusErrorCode;

/**
 * 核心服务统一异常响应处理。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestControllerAdvice
public class CoreExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(CoreExceptionHandler.class);

    /**
     * 处理业务异常。
     *
     * @param ex 业务异常
     * @return 统一错误响应
     */
    @ExceptionHandler(CoreException.class)
    public ResponseEntity<ApiErrorResponse> handleCore(CoreException ex) {
        ApiErrorResponse body = new ApiErrorResponse(ex.getErrorCode().code(), ex.getMessage(), ex.getDetail());
        return ResponseEntity.status(ex.getErrorCode().httpStatus()).body(body);
    }

    /**
     * 处理请求体解析失败。
     *
     * @param ex 解析异常
     * @return 400 统一错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        LOG.debug("Unreadable request body: {}", ex.getMessage());
        return badRequest("request body must be valid JSON");
    }

    /**
     * 处理缺少参数/类型错误。
     *
     * @param ex 参数异常
     * @return 400 统一错误响应
     */
    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiErrorResponse> handleBadParameter(Exception ex) {
        return badRequest("invalid request parameter");
    }

    /**
     * 兜底异常处理。
     *
     * @param ex 未预期异常
     * @return 500 统一错误响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex) {
        LOG.error("Unexpected core service error", ex);
        ApiErrorResponse body = ApiErrorResponse.of(NexusErrorCode.INTERNAL_ERROR, "internal server error");
        return ResponseEntity.status(NexusErrorCode.INTERNAL_ERROR.httpStatus()).body(body);
    }

    private ResponseEntity<ApiErrorResponse> badRequest(String message) {
        ApiErrorResponse body = ApiErrorResponse.of(NexusErrorCode.INVALID_ARGUMENT, message);
        return ResponseEntity.status(NexusErrorCode.INVALID_ARGUMENT.httpStatus()).body(body);
    }
}
