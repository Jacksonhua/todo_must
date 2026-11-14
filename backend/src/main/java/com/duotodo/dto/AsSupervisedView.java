package com.duotodo.dto;

/**
 * 我作为**被监督者**的关系项。
 *
 * @param supervisorId       监督者 id
 * @param supervisorNickname 监督者昵称
 * @param supervisorAvatarUrl 监督者头像
 * @param currentGoal        我的当前目标；链断过时为 null
 */
public record AsSupervisedView(Long supervisorId, String supervisorNickname, String supervisorAvatarUrl,
                               GoalView currentGoal) {
}
