package com.jarytech.nexus.iam.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jarytech.nexus.audit.service.AuditService;
import com.jarytech.nexus.common.error.NexusErrorCode;
import com.jarytech.nexus.common.jwt.NexusJwtException;
import com.jarytech.nexus.common.jwt.NexusJwtService;
import com.jarytech.nexus.common.jwt.NexusTokenClaims;
import com.jarytech.nexus.iam.dto.AssignRolesRequest;
import com.jarytech.nexus.iam.dto.CreateRoleRequest;
import com.jarytech.nexus.iam.dto.CreateUserRequest;
import com.jarytech.nexus.iam.dto.LoginRequest;
import com.jarytech.nexus.iam.dto.PermissionView;
import com.jarytech.nexus.iam.dto.RefreshRequest;
import com.jarytech.nexus.iam.dto.RoleView;
import com.jarytech.nexus.iam.dto.TokenResponse;
import com.jarytech.nexus.iam.dto.UserView;
import com.jarytech.nexus.iam.entity.SysPermission;
import com.jarytech.nexus.iam.entity.SysRole;
import com.jarytech.nexus.iam.entity.SysTenant;
import com.jarytech.nexus.iam.entity.SysUser;
import com.jarytech.nexus.iam.mapper.SysPermissionMapper;
import com.jarytech.nexus.iam.mapper.SysRoleMapper;
import com.jarytech.nexus.iam.mapper.SysRolePermissionMapper;
import com.jarytech.nexus.iam.mapper.SysTenantMapper;
import com.jarytech.nexus.iam.mapper.SysUserMapper;
import com.jarytech.nexus.iam.mapper.SysUserRoleMapper;
import com.jarytech.nexus.iam.support.CoreException;
import com.jarytech.nexus.iam.support.NexusPrincipal;

/**
 * IAM 核心服务：登录/刷新、用户、角色、权限与初始化。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Service
public class IamService {

    private static final String STATUS_ENABLED = "ENABLED";

    private static final String ACTION_LOGIN_SUCCESS = "LOGIN_SUCCESS";

    private static final String ACTION_LOGIN_FAILED = "LOGIN_FAILED";

    private final SysTenantMapper tenantMapper;

    private final SysUserMapper userMapper;

    private final SysRoleMapper roleMapper;

    private final SysPermissionMapper permissionMapper;

    private final SysUserRoleMapper userRoleMapper;

    private final SysRolePermissionMapper rolePermissionMapper;

    private final NexusJwtService jwtService;

    private final AuditService auditService;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private volatile Long defaultTenantId;

    /**
     * 构造 IAM 服务。
     *
     * @param tenantMapper 租户 Mapper
     * @param userMapper 用户 Mapper
     * @param roleMapper 角色 Mapper
     * @param permissionMapper 权限 Mapper
     * @param userRoleMapper 用户角色 Mapper
     * @param rolePermissionMapper 角色权限 Mapper
     * @param jwtService JWT 服务
     * @param auditService 审计服务
     */
    public IamService(
            SysTenantMapper tenantMapper, SysUserMapper userMapper, SysRoleMapper roleMapper,
            SysPermissionMapper permissionMapper, SysUserRoleMapper userRoleMapper,
            SysRolePermissionMapper rolePermissionMapper, NexusJwtService jwtService,
            AuditService auditService) {
        this.tenantMapper = tenantMapper;
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.permissionMapper = permissionMapper;
        this.userRoleMapper = userRoleMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    /**
     * 登录并签发令牌；失败记录审计。
     *
     * @param request 登录请求
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @return 令牌响应
     */
    public TokenResponse login(LoginRequest request, String traceId, String ip) {
        if (request == null || isBlank(request.username()) || isBlank(request.password())) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "username and password are required");
        }
        SysUser user = findByUsername(request.username().trim());
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            auditService.record(null, null, ACTION_LOGIN_FAILED, "auth",
                    Map.of("username", request.username()), traceId, ip);
            throw new CoreException(NexusErrorCode.UNAUTHORIZED, "invalid username or password");
        }
        if (!STATUS_ENABLED.equals(user.getStatus())) {
            auditService.record(String.valueOf(user.getTenantId()), String.valueOf(user.getId()),
                    ACTION_LOGIN_FAILED, "auth", Map.of("username", user.getUsername(), "reason", "disabled"),
                    traceId, ip);
            throw new CoreException(NexusErrorCode.FORBIDDEN, "user is disabled");
        }
        NexusPrincipal principal = loadPrincipal(user);
        auditService.record(String.valueOf(user.getTenantId()), String.valueOf(user.getId()),
                ACTION_LOGIN_SUCCESS, "auth", Map.of("username", user.getUsername()), traceId, ip);
        return buildTokenResponse(user, principal);
    }

    /**
     * 使用 refresh token 换取新令牌。
     *
     * @param request 刷新请求
     * @return 令牌响应
     */
    public TokenResponse refresh(RefreshRequest request) {
        if (request == null || isBlank(request.refreshToken())) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "refreshToken is required");
        }
        NexusTokenClaims claims;
        try {
            claims = jwtService.parseToken(request.refreshToken(), NexusTokenClaims.TYPE_REFRESH);
        } catch (NexusJwtException ex) {
            throw new CoreException(NexusErrorCode.UNAUTHORIZED, "invalid refresh token");
        }
        SysUser user = userMapper.selectById(claims.userId());
        if (user == null || user.getTenantId() != claims.tenantId() || !STATUS_ENABLED.equals(user.getStatus())) {
            throw new CoreException(NexusErrorCode.UNAUTHORIZED, "invalid refresh token");
        }
        return buildTokenResponse(user, loadPrincipal(user));
    }

    /**
     * 获取当前用户信息。
     *
     * @param principal 当前用户主体
     * @return 用户视图
     */
    public UserView me(NexusPrincipal principal) {
        SysUser user = userMapper.selectById(principal.userId());
        if (user == null) {
            throw new CoreException(NexusErrorCode.UNAUTHORIZED, "user not found");
        }
        return buildUserView(user);
    }

    /**
     * 根据用户实体加载角色与权限（管理角色拥有全部权限）。
     *
     * @param user 用户实体
     * @return 用户主体
     */
    public NexusPrincipal loadPrincipal(SysUser user) {
        List<Long> roleIds = userRoleMapper.selectRoleIdsByUserId(user.getId());
        List<SysRole> roles = roleIds.isEmpty() ? List.of() : roleMapper.selectBatchIds(roleIds);
        Set<String> roleCodes = new LinkedHashSet<>();
        for (SysRole role : roles) {
            roleCodes.add(role.getCode());
        }
        Set<String> permissionCodes = new LinkedHashSet<>();
        if (roleCodes.contains(NexusPrincipal.ADMIN_ROLE)) {
            for (SysPermission permission : permissionMapper.selectList(null)) {
                permissionCodes.add(permission.getCode());
            }
        } else {
            Set<Long> permissionIds = new LinkedHashSet<>();
            for (SysRole role : roles) {
                permissionIds.addAll(rolePermissionMapper.selectPermissionIdsByRoleId(role.getId()));
            }
            if (!permissionIds.isEmpty()) {
                for (SysPermission permission : permissionMapper.selectBatchIds(permissionIds)) {
                    permissionCodes.add(permission.getCode());
                }
            }
        }
        return new NexusPrincipal(user.getId(), user.getTenantId(), user.getUsername(), user.getNickname(),
                roleCodes, permissionCodes);
    }

    /**
     * 初始化默认租户、ADMIN 角色与管理员账号（幂等）。
     *
     * @param adminUsername 管理员用户名
     * @param adminPassword 管理员初始密码
     */
    @Transactional
    public void ensureDefaults(String adminUsername, String adminPassword) {
        Long tenantId = resolveDefaultTenantId();
        SysRole adminRole = findRoleByCode(tenantId, NexusPrincipal.ADMIN_ROLE);
        if (adminRole == null) {
            adminRole = new SysRole();
            adminRole.setTenantId(tenantId);
            adminRole.setCode(NexusPrincipal.ADMIN_ROLE);
            adminRole.setName("管理员");
            adminRole.setDescription("平台管理员");
            roleMapper.insert(adminRole);
        }
        SysUser existing = findByUsername(adminUsername);
        if (existing == null) {
            SysUser admin = new SysUser();
            admin.setTenantId(tenantId);
            admin.setUsername(adminUsername);
            admin.setPasswordHash(passwordEncoder.encode(adminPassword));
            admin.setNickname("管理员");
            admin.setStatus(STATUS_ENABLED);
            userMapper.insert(admin);
            userRoleMapper.insertRow(admin.getId(), adminRole.getId());
        }
    }

    /**
     * 同步插件权限点到 sys_permission，并自动授予 ADMIN 角色。
     *
     * @param code 权限点编码
     * @param name 权限名称
     * @param pluginKey 所属插件
     */
    @Transactional
    public void registerPermission(String code, String name, String pluginKey) {
        if (isBlank(code)) {
            return;
        }
        SysPermission permission = permissionMapper.selectOne(
                new LambdaQueryWrapper<SysPermission>().eq(SysPermission::getCode, code).last("LIMIT 1"));
        if (permission == null) {
            permission = new SysPermission();
            permission.setCode(code);
            permission.setName(isBlank(name) ? code : name);
            permission.setPluginKey(pluginKey);
            permissionMapper.insert(permission);
        } else if ((isBlank(permission.getPluginKey()) && !isBlank(pluginKey))
                || (!isBlank(name) && !name.equals(permission.getName()))) {
            permission.setName(isBlank(name) ? permission.getName() : name);
            permission.setPluginKey(pluginKey);
            permissionMapper.updateById(permission);
        }
        grantPermissionToAdmin(permission.getId());
    }

    /**
     * 把当前全部权限点授予 ADMIN 角色。
     */
    @Transactional
    public void grantAllPermissionsToAdmin() {
        for (SysPermission permission : permissionMapper.selectList(null)) {
            grantPermissionToAdmin(permission.getId());
        }
    }

    /**
     * 列出权限点。
     *
     * @return 权限点列表
     */
    public List<PermissionView> listPermissions() {
        List<SysPermission> list = permissionMapper.selectList(
                new LambdaQueryWrapper<SysPermission>().orderByAsc(SysPermission::getId));
        List<PermissionView> views = new ArrayList<>();
        for (SysPermission item : list) {
            views.add(new PermissionView(item.getId(), item.getCode(), item.getName(), item.getPluginKey()));
        }
        return views;
    }

    /**
     * 列出角色。
     *
     * @return 角色列表
     */
    public List<RoleView> listRoles() {
        List<SysRole> roles = roleMapper.selectList(
                new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
        List<RoleView> views = new ArrayList<>();
        for (SysRole role : roles) {
            views.add(buildRoleView(role));
        }
        return views;
    }

    /**
     * 创建角色并分配权限点。
     *
     * @param request 创建请求
     * @param principal 操作人
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @return 角色视图
     */
    @Transactional
    public RoleView createRole(CreateRoleRequest request, NexusPrincipal principal, String traceId, String ip) {
        if (request == null || isBlank(request.code()) || isBlank(request.name())) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "code and name are required");
        }
        Long tenantId = resolveDefaultTenantId();
        String code = request.code().trim();
        if (findRoleByCode(tenantId, code) != null) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "role code already exists: " + code);
        }
        SysRole role = new SysRole();
        role.setTenantId(tenantId);
        role.setCode(code);
        role.setName(request.name().trim());
        role.setDescription(request.description());
        roleMapper.insert(role);
        replaceRolePermissions(role.getId(), request.permissionCodes());
        auditService.record(String.valueOf(principal.tenantId()), String.valueOf(principal.userId()),
                "ROLE_CREATE", "role:" + code, Map.of("code", code), traceId, ip);
        return buildRoleView(role);
    }

    /**
     * 列出用户。
     *
     * @return 用户列表
     */
    public List<UserView> listUsers() {
        List<SysUser> users = userMapper.selectList(
                new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId));
        List<UserView> views = new ArrayList<>();
        for (SysUser user : users) {
            views.add(buildUserView(user));
        }
        return views;
    }

    /**
     * 创建用户并分配角色。
     *
     * @param request 创建请求
     * @param principal 操作人
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @return 用户视图
     */
    @Transactional
    public UserView createUser(CreateUserRequest request, NexusPrincipal principal, String traceId, String ip) {
        if (request == null || isBlank(request.username()) || isBlank(request.password())) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "username and password are required");
        }
        if (request.password().length() < 6) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "password must be at least 6 characters");
        }
        String username = request.username().trim();
        if (findByUsername(username) != null) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "username already exists: " + username);
        }
        Long tenantId = resolveDefaultTenantId();
        SysUser user = new SysUser();
        user.setTenantId(tenantId);
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setNickname(isBlank(request.nickname()) ? username : request.nickname().trim());
        user.setStatus(STATUS_ENABLED);
        userMapper.insert(user);
        replaceUserRoles(user.getId(), request.roleCodes());
        auditService.record(String.valueOf(principal.tenantId()), String.valueOf(principal.userId()),
                "USER_CREATE", "user:" + username,
                Map.of("username", username), traceId, ip);
        return buildUserView(user);
    }

    /**
     * 覆盖式分配用户角色。
     *
     * @param userId 用户 ID
     * @param request 角色编码列表
     * @param principal 操作人
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @return 用户视图
     */
    @Transactional
    public UserView assignRoles(long userId, AssignRolesRequest request, NexusPrincipal principal,
            String traceId, String ip) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "user not found: " + userId);
        }
        replaceUserRoles(userId, request == null ? null : request.roleCodes());
        auditService.record(String.valueOf(principal.tenantId()), String.valueOf(principal.userId()),
                "USER_ROLE_ASSIGN", "user:" + user.getUsername(),
                Map.of("userId", userId, "roleCodes", request == null ? List.of() : request.roleCodes()),
                traceId, ip);
        return buildUserView(user);
    }

    /**
     * 解析默认租户 ID。
     *
     * @return 默认租户 ID
     */
    public Long resolveDefaultTenantId() {
        Long cached = defaultTenantId;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (defaultTenantId != null) {
                return defaultTenantId;
            }
            SysTenant tenant = tenantMapper.selectOne(
                    new LambdaQueryWrapper<SysTenant>().orderByAsc(SysTenant::getId).last("LIMIT 1"));
            if (tenant == null) {
                tenant = new SysTenant();
                tenant.setName("default");
                tenant.setStatus(STATUS_ENABLED);
                tenantMapper.insert(tenant);
            }
            defaultTenantId = tenant.getId();
            return defaultTenantId;
        }
    }

    private void grantPermissionToAdmin(Long permissionId) {
        SysRole adminRole = findRoleByCode(resolveDefaultTenantId(), NexusPrincipal.ADMIN_ROLE);
        if (adminRole == null) {
            return;
        }
        List<Long> existing = rolePermissionMapper.selectPermissionIdsByRoleId(adminRole.getId());
        if (!existing.contains(permissionId)) {
            rolePermissionMapper.insertRow(adminRole.getId(), permissionId);
        }
    }

    private void replaceUserRoles(Long userId, List<String> roleCodes) {
        userRoleMapper.deleteByUserId(userId);
        if (roleCodes == null) {
            return;
        }
        Long tenantId = resolveDefaultTenantId();
        Set<String> uniqueCodes = new LinkedHashSet<>(roleCodes);
        for (String code : uniqueCodes) {
            if (isBlank(code)) {
                continue;
            }
            SysRole role = findRoleByCode(tenantId, code.trim());
            if (role == null) {
                throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "role not found: " + code);
            }
            userRoleMapper.insertRow(userId, role.getId());
        }
    }

    private void replaceRolePermissions(Long roleId, List<String> permissionCodes) {
        rolePermissionMapper.deleteByRoleId(roleId);
        if (permissionCodes == null) {
            return;
        }
        for (String code : new LinkedHashSet<>(permissionCodes)) {
            if (isBlank(code)) {
                continue;
            }
            SysPermission permission = permissionMapper.selectOne(
                    new LambdaQueryWrapper<SysPermission>().eq(SysPermission::getCode, code.trim()).last("LIMIT 1"));
            if (permission == null) {
                throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "permission not found: " + code);
            }
            rolePermissionMapper.insertRow(roleId, permission.getId());
        }
    }

    private RoleView buildRoleView(SysRole role) {
        List<Long> permissionIds = rolePermissionMapper.selectPermissionIdsByRoleId(role.getId());
        List<String> codes = new ArrayList<>();
        if (!permissionIds.isEmpty()) {
            List<SysPermission> permissions = permissionMapper.selectBatchIds(permissionIds);
            permissions.sort(Comparator.comparing(SysPermission::getCode));
            for (SysPermission permission : permissions) {
                codes.add(permission.getCode());
            }
        }
        return new RoleView(role.getId(), role.getCode(), role.getName(), role.getDescription(), codes);
    }

    private UserView buildUserView(SysUser user) {
        NexusPrincipal principal = loadPrincipal(user);
        List<String> roles = new ArrayList<>(principal.roles());
        roles.sort(String::compareTo);
        List<String> permissions = new ArrayList<>(principal.permissions());
        permissions.sort(String::compareTo);
        return new UserView(user.getId(), user.getUsername(), user.getNickname(), user.getTenantId(),
                roles, permissions);
    }

    private TokenResponse buildTokenResponse(SysUser user, NexusPrincipal principal) {
        String accessToken = jwtService.createAccessToken(user.getId(), user.getTenantId(), user.getUsername());
        String refreshToken = jwtService.createRefreshToken(user.getId(), user.getTenantId(), user.getUsername());
        List<String> roles = new ArrayList<>(principal.roles());
        roles.sort(String::compareTo);
        List<String> permissions = new ArrayList<>(principal.permissions());
        permissions.sort(String::compareTo);
        UserView view = new UserView(user.getId(), user.getUsername(), user.getNickname(), user.getTenantId(),
                roles, permissions);
        return new TokenResponse(accessToken, refreshToken, "Bearer",
                jwtService.getAccessTtlSeconds(), view);
    }

    private SysUser findByUsername(String username) {
        return userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username).last("LIMIT 1"));
    }

    private SysRole findRoleByCode(Long tenantId, String code) {
        return roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getTenantId, tenantId).eq(SysRole::getCode, code).last("LIMIT 1"));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}