package com.duotodo.mapper;

import com.duotodo.common.PushTemplate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 推送额度（按用户 + 模板）。
 *
 * <p>为什么不按关系：微信的一次性订阅授权是「用户 + 模板」维度，一个人监督三个人，
 * 微信侧也只有一份授权。按关系各记一份，加起来必然超过真实值，于是开始命中 43101 死循环。
 *
 * <p>扣减**必须**用带条件的原子 SQL（{@code remaining_count > 0}），不靠先查后写。
 */
@Mapper
public interface UserPushQuotaMapper {

    /**
     * 授权成功：对应模板 +1。
     *
     * <p>一条语句搞定「没有行就插入、有行就累加」—— 这是原子操作，
     * 不会出现两个请求同时插同一行的竞争。
     */
    int increment(@Param("userId") Long userId, @Param("templateId") String templateId);

    /**
     * 推送尝试：对应模板 -1。
     *
     * @return 扣减成功返回 1；额度不足返回 0
     */
    int decrement(@Param("userId") Long userId, @Param("templateId") String templateId);

    /**
     * 当前额度。没有这一行时返回 {@code null}，用 {@link #countOrZero} 取 0。
     */
    Integer selectCount(@Param("userId") Long userId, @Param("templateId") String templateId);

    /**
     * 当前额度，没有就按 0 算。
     *
     * <p>「还没授权过」和「额度用完」对调用方是一回事：都推不出去。
     */
    default int countOrZero(Long userId, PushTemplate template) {
        Integer count = selectCount(userId, template.getKey());
        return count == null ? 0 : count;
    }
}
