package com.jarytech.nexus.iam.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/**
 * SysUser 实体，对应表 sys_user。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Getter
@Setter
@TableName("sys_user")
public class SysUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long tenantId;

    private String username;

    private String passwordHash;

    private String nickname;

    private String status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
