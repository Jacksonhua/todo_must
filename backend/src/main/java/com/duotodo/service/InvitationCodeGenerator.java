package com.duotodo.service;

import java.security.SecureRandom;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/**
 * 邀请码生成器。
 *
 * <p>邀请码是**唯一**的对外凭据 —— 拿到它就能加入别人的关系。
 * 因此必须用 {@link SecureRandom} 生成，熵要足够大，
 * **禁止**用自增 id、时间戳、{@code UUID.randomUUID()} 截断这类可预测序列。
 */
@Component
public class InvitationCodeGenerator {

    /** 12 字节 = 96 位熵，穷举不可行。 */
    private static final int CODE_BYTES = 12;

    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * 生成一个邀请码：24 个十六进制字符。
     */
    public String generate() {
        byte[] bytes = new byte[CODE_BYTES];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
