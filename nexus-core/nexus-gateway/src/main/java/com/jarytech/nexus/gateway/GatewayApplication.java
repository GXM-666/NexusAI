package com.jarytech.nexus.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * NexusAI 网关启动类。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@SpringBootApplication
public class GatewayApplication {

    /**
     * 应用入口。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}