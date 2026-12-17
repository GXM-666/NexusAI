package com.jarytech.nexus.modelgateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * NexusAI 模型网关启动类。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ModelGatewayApplication {

    /**
     * 应用入口。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(ModelGatewayApplication.class, args);
    }
}