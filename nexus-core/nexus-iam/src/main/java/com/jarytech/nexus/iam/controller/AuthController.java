package com.jarytech.nexus.iam.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jarytech.nexus.iam.dto.LoginRequest;
import com.jarytech.nexus.iam.dto.RefreshRequest;
import com.jarytech.nexus.iam.dto.TokenResponse;
import com.jarytech.nexus.iam.dto.UserView;
import com.jarytech.nexus.iam.service.IamService;
import com.jarytech.nexus.iam.support.PrincipalResolver;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 认证接口：登录、刷新令牌、当前用户。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final IamService iamService;

    private final PrincipalResolver principalResolver;

    /**
     * 构造认证控制器。
     *
     * @param iamService IAM 服务
     * @param principalResolver 主体解析器
     */
    public AuthController(IamService iamService, PrincipalResolver principalResolver) {
        this.iamService = iamService;
        this.principalResolver = principalResolver;
    }

    /**
     * 登录。
     *
     * @param request 登录请求
     * @param httpRequest HTTP 请求
     * @return 令牌响应
     */
    @PostMapping("/login")
    public TokenResponse login(@RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return iamService.login(request, principalResolver.traceId(httpRequest),
                principalResolver.clientIp(httpRequest));
    }

    /**
     * 刷新令牌。
     *
     * @param request 刷新请求
     * @return 新令牌响应
     */
    @PostMapping("/refresh")
    public TokenResponse refresh(@RequestBody RefreshRequest request) {
        return iamService.refresh(request);
    }

    /**
     * 当前用户信息。
     *
     * @param request HTTP 请求
     * @return 用户视图
     */
    @GetMapping("/me")
    public UserView me(HttpServletRequest request) {
        return iamService.me(principalResolver.require(request));
    }
}