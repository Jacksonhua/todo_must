package com.duotodo.dto;

import com.duotodo.entity.EventType;
import java.time.LocalDateTime;

/**
 * 收件箱里的一条事件摘要。
 *
 * <p>「对方」是相对**收件人**说的：监督者看到的对方是被监督者，被监督者收到的提醒里
 * 对方是监督者。所以字段叫 counterpart 而不是 supervised —— 一行只有一个收件人，
 * 谁看这条，对方就是另一个人。
 *
 * @param id                   事件 id
 * @param type                 事件类型
 * @param goalTitle            目标标题
 * @param note                 打卡心得（只有「完成」事件有）
 * @param createdAt            事件发生时间
 * @param readAt               已读时间；null = 未读
 * @param confirmedAt          确认时间；null = 还没确认
 * @param counterpartNickname  对方的昵称
 * @param counterpartAvatarUrl 对方的头像
 * @param goalCompletedAt      这条目标最终完成的时刻，null = 没完成
 *                             （「未完成」事件非空 = 21:00 之后补上了）
 * @param lateCompletion       这条完成事件是不是补打卡（完成时刻晚于当日 21:00）
 * @param receiverId           收件人
 * @param reason               纯告知类事件的一句话说明（断卡原因），普通事件为 null
 * @param actionable           这条是不是「等我处理」的 —— 只有发给监督者的行才算；
 *                             发给被监督者自己的提醒是消息，不是待办
 */
public record EventSummaryView(Long id, EventType type, String goalTitle, String note,
                               LocalDateTime createdAt, LocalDateTime readAt, LocalDateTime confirmedAt,
                               String counterpartNickname, String counterpartAvatarUrl,
                               LocalDateTime goalCompletedAt, boolean lateCompletion,
                               Long receiverId, boolean actionable, String reason) {
}
