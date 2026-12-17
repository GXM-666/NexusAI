package com.jarytech.nexus.core.system;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jarytech.nexus.audit.entity.AuditLog;
import com.jarytech.nexus.audit.service.AuditService;
import com.jarytech.nexus.iam.support.NexusPrincipal;
import com.jarytech.nexus.iam.support.PrincipalResolver;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 审计日志查询接口（ADMIN）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditLogController {

    private final AuditService auditService;

    private final PrincipalResolver principalResolver;

    /**
     * 构造控制器。
     *
     * @param auditService 审计服务
     * @param principalResolver 主体解析器
     */
    public AuditLogController(AuditService auditService, PrincipalResolver principalResolver) {
        this.auditService = auditService;
        this.principalResolver = principalResolver;
    }

    /**
     * 查询审计日志（按 traceId/action 过滤）。
     *
     * @param traceId 链路 ID（可选）
     * @param action 动作（可选）
     * @param limit 返回条数（默认 100）
     * @param request HTTP 请求
     * @return 审计日志列表
     */
    @GetMapping
    public List<AuditLog> list(
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "100") int limit,
            HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        return auditService.query(traceId, action, null, limit);
    }
}