package com.jarytech.nexus.core;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * NexusAI 核心服务启动类（聚合 IAM、插件注册中心、会话对话、审计）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@SpringBootApplication(scanBasePackages = "com.jarytech.nexus")
@MapperScan("com.jarytech.nexus")
@EnableScheduling
public class CoreApplication {

    /**
     * 应用入口。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(CoreApplication.class, args);
    }
}