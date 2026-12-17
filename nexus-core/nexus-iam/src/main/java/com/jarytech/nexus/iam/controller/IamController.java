package com.jarytech.nexus.iam.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jarytech.nexus.iam.dto.AssignRolesRequest;
import com.jarytech.nexus.iam.dto.CreateRoleRequest;
import com.jarytech.nexus.iam.dto.CreateUserRequest;
import com.jarytech.nexus.iam.dto.PermissionView;
import com.jarytech.nexus.iam.dto.RoleView;
import com.jarytech.nexus.iam.dto.UserView;
import com.jarytech.nexus.iam.service.IamService;
import com.jarytech.nexus.iam.support.NexusPrincipal;
import com.jarytech.nexus.iam.support.PrincipalResolver;

import jakarta.servlet.http.HttpServletRequest;

/**
 * IAM 管理接口（仅 ADMIN）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestController
@RequestMapping("/api/v1")
public class IamController {

    private final IamService iamService;

    private final PrincipalResolver principalResolver;

    /**
     * 构造 IAM 控制器。
     *
     * @param iamService IAM 服务
     * @param principalResolver 主体解析器
     */
    public IamController(IamService iamService, PrincipalResolver principalResolver) {
        this.iamService = iamService;
        this.principalResolver = principalResolver;
    }

    /**
     * 权限点列表。
     *
     * @param request HTTP 请求
     * @return 权限点列表
     */
    @GetMapping("/permissions")
    public List<PermissionView> listPermissions(HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        return iamService.listPermissions();
    }

    /**
     * 角色列表。
     *
     * @param request HTTP 请求
     * @return 角色列表
     */
    @GetMapping("/roles")
    public List<RoleView> listRoles(HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        return iamService.listRoles();
    }

    /**
     * 创建角色。
     *
     * @param body 创建请求
     * @param request HTTP 请求
     * @return 角色视图
     */
    @PostMapping("/roles")
    public RoleView createRole(@RequestBody CreateRoleRequest body, HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.requireAdmin(request);
        return iamService.createRole(body, principal, principalResolver.traceId(request),
                principalResolver.clientIp(request));
    }

    /**
     * 用户列表。
     *
     * @param request HTTP 请求
     * @return 用户列表
     */
    @GetMapping("/users")
    public List<UserView> listUsers(HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        return iamService.listUsers();
    }

    /**
     * 创建用户。
     *
     * @param body 创建请求
     * @param request HTTP 请求
     * @return 用户视图
     */
    @PostMapping("/users")
    public UserView createUser(@RequestBody CreateUserRequest body, HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.requireAdmin(request);
        return iamService.createUser(body, principal, principalResolver.traceId(request),
                principalResolver.clientIp(request));
    }

    /**
     * 覆盖式分配用户角色。
     *
     * @param userId 用户 ID
     * @param body 角色请求
     * @param request HTTP 请求
     * @return 用户视图
     */
    @PutMapping("/users/{userId}/roles")
    public UserView assignRoles(@PathVariable long userId, @RequestBody AssignRolesRequest body,
            HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.requireAdmin(request);
        return iamService.assignRoles(userId, body, principal, principalResolver.traceId(request),
                principalResolver.clientIp(request));
    }
}