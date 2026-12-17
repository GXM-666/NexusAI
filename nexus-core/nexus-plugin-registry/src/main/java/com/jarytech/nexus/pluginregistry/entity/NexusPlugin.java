package com.jarytech.nexus.pluginregistry.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 插件注册实体，对应表 nexus_plugin。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Getter
@Setter
@TableName("nexus_plugin")
public class NexusPlugin {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String pluginKey;

    private String name;

    private String version;

    private String type;

    private String category;

    private String manifestJson;

    private String status;

    private String baseUrl;

    private String healthUrl;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}