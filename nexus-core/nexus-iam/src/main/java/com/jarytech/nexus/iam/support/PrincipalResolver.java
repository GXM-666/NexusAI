package com.jarytech.nexus.iam.support;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.jarytech.nexus.common.error.NexusErrorCode;
import com.jarytech.nexus.iam.entity.SysUser;
import com.jarytech.nexus.iam.mapper.SysUserMapper;
import com.jarytech.nexus.iam.service.IamService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 从网关透传的 X-Nexus-* 请求头解析当前用户主体。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Component
public class PrincipalResolver {

    public static final String HEADER_TENANT_ID = "X-Nexus-Tenant-Id";

    public static final String HEADER_USER_ID = "X-Nexus-User-Id";

    public static final String HEADER_USER_NAME = "X-Nexus-User-Name";

    public static final String HEADER_TRACE_ID = "X-Nexus-Trace-Id";

    private static final String STATUS_ENABLED = "ENABLED";

    private final IamService iamService;

    private final SysUserMapper userMapper;

    /**
     * 构造解析器。
     *
     * @param iamService IAM 服务
     * @param userMapper 用户 Mapper
     */
    public PrincipalResolver(IamService iamService, SysUserMapper userMapper) {
        this.iamService = iamService;
        this.userMapper = userMapper;
    }

    /**
     * 要求存在合法的网关注入上下文，并加载权限。
     *
     * @param request HTTP 请求
     * @return 用户主体
     */
    public NexusPrincipal require(HttpServletRequest request) {
        long userId = parseLong(request.getHeader(HEADER_USER_ID), HEADER_USER_ID);
        long tenantId = parseLong(request.getHeader(HEADER_TENANT_ID), HEADER_TENANT_ID);
        SysUser user = userMapper.selectById(userId);
        if (user == null || user.getTenantId() != tenantId || !STATUS_ENABLED.equals(user.getStatus())) {
            throw new CoreException(NexusErrorCode.UNAUTHORIZED, "invalid user context");
        }
        return iamService.loadPrincipal(user);
    }

    /**
     * 要求管理员角色。
     *
     * @param request HTTP 请求
     * @return 管理员主体
     */
    public NexusPrincipal requireAdmin(HttpServletRequest request) {
        NexusPrincipal principal = require(request);
        if (!principal.isAdmin()) {
            throw new CoreException(NexusErrorCode.FORBIDDEN, "admin role required");
        }
        return principal;
    }

    /**
     * 获取链路 ID；缺失时生成。
     *
     * @param request HTTP 请求
     * @return traceId
     */
    public String traceId(HttpServletRequest request) {
        String traceId = request.getHeader(HEADER_TRACE_ID);
        if (traceId != null && !traceId.isBlank()) {
            return traceId.trim();
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 获取客户端 IP。
     *
     * @param request HTTP 请求
     * @return IP
     */
    public String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private long parseLong(String value, String header) {
        if (value == null || value.isBlank()) {
            throw new CoreException(NexusErrorCode.UNAUTHORIZED, "missing gateway header: " + header);
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            throw new CoreException(NexusErrorCode.UNAUTHORIZED, "invalid gateway header: " + header);
        }
    }
}