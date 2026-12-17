package com.jarytech.nexus.core.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import com.jarytech.nexus.iam.service.IamService;
import com.jarytech.nexus.pluginregistry.service.PluginRegistryService;

/**
 * 启动初始化：默认租户/管理员账号、加载插件 manifest 并同步权限点。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(DataInitializer.class);

    private final IamService iamService;

    private final PluginRegistryService pluginRegistryService;

    private final String adminUsername;

    private final String adminPassword;

    /**
     * 构造初始化器。
     *
     * @param iamService IAM 服务
     * @param pluginRegistryService 插件注册中心服务
     * @param adminUsername 管理员用户名
     * @param adminPassword 管理员初始密码
     */
    public DataInitializer(
            IamService iamService, PluginRegistryService pluginRegistryService,
            @Value("${nexus.admin.username:admin}") String adminUsername,
            @Value("${nexus.admin.password:admin123}") String adminPassword) {
        this.iamService = iamService;
        this.pluginRegistryService = pluginRegistryService;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        iamService.ensureDefaults(adminUsername, adminPassword);
        int loaded = pluginRegistryService.reloadManifests();
        LOG.info("Core bootstrap finished: admin={}, manifestsLoaded={}", adminUsername, loaded);
    }
}