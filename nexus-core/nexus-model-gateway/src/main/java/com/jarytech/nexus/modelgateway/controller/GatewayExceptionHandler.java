package com.jarytech.nexus.modelgateway.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.jarytech.nexus.common.error.ApiErrorResponse;
import com.jarytech.nexus.common.error.NexusErrorCode;

/**
 * 网关统一错误响应处理。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestControllerAdvice
public class GatewayExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GatewayExceptionHandler.class);

    /**
     * 处理网关业务异常。
     *
     * @param ex 网关异常
     * @return 统一错误响应
     */
    @ExceptionHandler(GatewayRequestException.class)
    public ResponseEntity<ApiErrorResponse> handleGatewayRequest(GatewayRequestException ex) {
        ApiErrorResponse body = new ApiErrorResponse(ex.getErrorCode().code(), ex.getMessage(), ex.getDetail());
        return ResponseEntity.status(ex.getErrorCode().httpStatus()).body(body);
    }

    /**
     * 处理不可解析的 JSON 请求体。
     *
     * @param ex 解析异常
     * @return 400 统一错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        LOG.debug("Unreadable request body: {}", ex.getMessage());
        ApiErrorResponse body = ApiErrorResponse.of(NexusErrorCode.INVALID_ARGUMENT, "request body must be valid JSON");
        return ResponseEntity.status(NexusErrorCode.INVALID_ARGUMENT.httpStatus()).body(body);
    }

    /**
     * 兜底异常处理。
     *
     * @param ex 未预期异常
     * @return 500 统一错误响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex) {
        LOG.error("Unexpected model gateway error", ex);
        ApiErrorResponse body = ApiErrorResponse.of(NexusErrorCode.INTERNAL_ERROR, "internal server error");
        return ResponseEntity.status(NexusErrorCode.INTERNAL_ERROR.httpStatus()).body(body);
    }
}