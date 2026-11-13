package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 用户。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("sys_user")
public class SysUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 微信 OpenID。 */
    private String openid;

    /** 昵称。 */
    private String nickname;

    /** 头像链接。 */
    private String avatarUrl;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
