// 测试用例数据（纯 JSON，改了直接生效；也可以在页面里用「导入 JSON」覆盖）
//
// deps 取值：templates（需要模板 id）/ two-accounts（需要两个微信号）/ cron（需要改定时任务）/
//            sql（需要造数据）/ device（必须真机）/ network（需要断网）
window.TEST_CASES = {
  version: "1.0",
  updated: "2026-11-29",
  groups: [
    {
      id: "login",
      name: "登录与身份",
      cases: [
        {
          id: "A01", title: "首次打开自动登录", priority: "P0", deps: ["two-accounts"],
          pre: "清除小程序缓存，未登录",
          steps: ["打开小程序"],
          expect: ["不出现登录按钮", "首页直接显示招呼语", "「我的」页有昵称和头像"],
          covers: ["T-002"]
        },
        {
          id: "A02", title: "令牌过期自动重登，用户无感", priority: "P0", deps: [],
          pre: "已登录",
          steps: ["手动把 storage 里的 token 改成过期值", "切到首页触发请求"],
          expect: ["页面照常加载", "没有跳登录页", "后端日志里只有一次 401 后重试"],
          covers: ["T-002"]
        },
        {
          id: "A03", title: "账号被删后重新登录", priority: "P1", deps: ["sql"],
          pre: "已登录",
          steps: ["在库里删掉这个用户", "再点任意页面"],
          expect: ["返回 40405", "自动重新登录并重建用户", "不陷入死循环"],
          covers: ["T-002"]
        },
        {
          id: "A04", title: "拿不到 code 时显示登录按钮", priority: "P1", deps: ["device"],
          pre: "游客模式 / 微信登录不可用",
          steps: ["打开小程序"],
          expect: ["首页出现「登录」按钮", "不白屏、不报错弹窗"],
          covers: ["T-015"]
        },
        {
          id: "A05", title: "昵称与头像来自微信", priority: "P1", deps: ["device"],
          pre: "首次登录",
          steps: ["在资料弹层点「用微信昵称」", "选头像"],
          expect: ["昵称被填入", "头像上传后立即显示（不是裂图）"],
          covers: ["T-016", "T-030"]
        },
        {
          id: "A06", title: "版本戳可见", priority: "P2", deps: [],
          pre: "任意账号",
          steps: ["打开「我的」页，滚到底部"],
          expect: ["显示版本号 + 构建时间", "版本号与 config.js 一致"],
          covers: ["T-027"]
        }
      ]
    },
    {
      id: "relation",
      name: "关系与邀请",
      cases: [
        {
          id: "B01", title: "生成邀请码：7 天有效", priority: "P0", deps: [],
          pre: "A 已登录",
          steps: ["点「邀请 TA 监督我」", "填目标「背单词」", "点生成"],
          expect: ["得到 6 位以上邀请码", "页面显示有效期", "数据库 relation 表暂无新行"],
          covers: ["T-004"]
        },
        {
          id: "B02", title: "分享卡片文案正确", priority: "P1", deps: ["device"],
          pre: "已生成邀请码",
          steps: ["点右上角分享"],
          expect: ["卡片标题含「想请你监督」", "卡片里能看到目标标题"],
          covers: ["T-004", "T-026"]
        },
        {
          id: "B03", title: "接受邀请：建关系 + 初始目标今天到期", priority: "P0", deps: ["two-accounts"],
          pre: "B 拿到邀请码",
          steps: ["B 输入邀请码", "点「接受并开启提醒」"],
          expect: ["B 首页出现「我要盯着」卡片", "初始目标到期日 = 今天", "A 的收件箱出现「接受了邀请」"],
          covers: ["T-004", "T-060"]
        },
        {
          id: "B04", title: "同一邀请码被第二个人接受 → 失败", priority: "P0", deps: ["two-accounts"],
          pre: "邀请码已被 B 用掉",
          steps: ["C 再输入同一个码"],
          expect: ["提示「邀请码已被使用」", "C 没有建立关系"],
          covers: ["T-004"]
        },
        {
          id: "B05", title: "邀请码过期 → 提示", priority: "P1", deps: ["sql"],
          pre: "把 invitation.expires_at 改到昨天",
          steps: ["用这个码接受邀请"],
          expect: ["提示已过期", "不建关系"],
          covers: ["T-004", "T-054"]
        },
        {
          id: "B06", title: "自己接受自己的邀请 → 拒绝", priority: "P1", deps: [],
          pre: "A 生成邀请码",
          steps: ["A 自己输入这个码并接受"],
          expect: ["提示不能监督自己（42204）"],
          covers: ["T-004"]
        },
        {
          id: "B07", title: "同一对已有进行中关系 → 不能再接受", priority: "P1", deps: ["sql"],
          pre: "A 与 B 已是 ACTIVE 关系",
          steps: ["A 再造一个邀请码给 B"],
          expect: ["B 接受时提示关系已存在（42205）"],
          covers: ["T-004", "T-065"]
        },
        {
          id: "B08", title: "互相监督 = 两条关系", priority: "P1", deps: ["two-accounts"],
          pre: "A 监督 B",
          steps: ["B 也生成邀请码，A 接受"],
          expect: ["两人首页都同时出现「我的目标」和「我要盯着」两块"],
          covers: ["T-005"]
        },
        {
          id: "B09", title: "一个人被两个人监督", priority: "P1", deps: ["two-accounts"],
          pre: "B、C 都已接受 A 的邀请",
          steps: ["A 打开首页"],
          expect: ["两张「我的目标」卡片", "各自独立的目标链"],
          covers: ["T-001", "T-005"]
        },
        {
          id: "B10", title: "主动解散：关系消失、额度不清零", priority: "P0", deps: ["sql"],
          pre: "B 的 user_push_quota 有一行 daily",
          steps: ["「我的」页结束这段关系", "确认"],
          expect: ["关系从首页消失", "进行中的目标终止", "额度那一行不变", "首页不出现「关系已断」卡片"],
          covers: ["T-006", "T-058", "T-074"]
        }
      ]
    },
    {
      id: "goal",
      name: "目标链与清单",
      cases: [
        {
          id: "C01", title: "初始目标到期日 = 今天", priority: "P0", deps: [],
          pre: "刚接受邀请",
          steps: ["看新关系的第一条目标"],
          expect: ["到期日显示「今天」"],
          covers: ["T-004", "T-007"]
        },
        {
          id: "C02", title: "打卡后下一条到期日 = 明天", priority: "P0", deps: [],
          pre: "今天的目标未完成",
          steps: ["打卡"],
          expect: ["当前目标是明天那条", "到期日显示「明天」"],
          covers: ["T-008"]
        },
        {
          id: "C03", title: "提前打卡被拦", priority: "P0", deps: [],
          pre: "当前目标到期日是明天",
          steps: ["进详情页看打卡按钮"],
          expect: ["打卡按钮不亮（不可点）", "强行调接口返回 42211"],
          covers: ["T-035"]
        },
        {
          id: "C04", title: "链断后补建目标", priority: "P1", deps: [],
          pre: "目标被判未完成、链停住",
          steps: ["在首页点「继续」并写新目标"],
          expect: ["新目标到期日 = 今天", "不能重复建（已有进行中目标时拒绝）"],
          covers: ["T-008"]
        },
        {
          id: "C05", title: "只改标题不动到期日", priority: "P1", deps: [],
          pre: "有进行中目标",
          steps: ["在目标页改标题"],
          expect: ["到期日不变", "不产生事件、不推送"],
          covers: ["T-035"]
        },
        {
          id: "C06", title: "清单勾选", priority: "P1", deps: [],
          pre: "目标带 3 条清单",
          steps: ["勾选 2 条"],
          expect: ["勾选状态立刻保留", "刷新后仍在", "监督者也能看到 2/3"],
          covers: ["T-003"]
        },
        {
          id: "C07", title: "清单上限 5 条", priority: "P2", deps: [],
          pre: "已有 5 条清单",
          steps: ["尝试再加一条"],
          expect: ["按钮不可用或提示最多 5 条"],
          covers: ["T-003"]
        },
        {
          id: "C08", title: "目标标题上限 20 字", priority: "P2", deps: [],
          pre: "任意",
          steps: ["输入超过 20 字的目标并提交"],
          expect: ["输入框截断或提示最多 20 字", "接口返回 40002"],
          covers: ["T-008"]
        }
      ]
    },
    {
      id: "checkin",
      name: "打卡",
      cases: [
        {
          id: "D01", title: "不填心得也能打卡", priority: "P0", deps: [],
          pre: "今天的目标未完成",
          steps: ["直接点完成打卡"],
          expect: ["打卡成功", "监督者收件箱多一条「完成了」"],
          covers: ["T-046"]
        },
        {
          id: "D02", title: "心得只进站内，不进微信模板", priority: "P1", deps: ["templates"],
          pre: "有模板且已授权",
          steps: ["填一段心得并打卡", "看监督者收到的微信消息"],
          expect: ["微信模板里没有心得内容", "站内事件详情能看到心得"],
          covers: ["T-009", "T-052"]
        },
        {
          id: "D03", title: "打卡后直接进入明天的目标页", priority: "P0", deps: [],
          pre: "今天的目标未完成",
          steps: ["打卡"],
          expect: ["不留在打卡页", "跳到明天那条目标的详情"],
          covers: ["T-046"]
        },
        {
          id: "D04", title: "同一目标不能重复打卡", priority: "P0", deps: [],
          pre: "已打卡的目标",
          steps: ["再调一次打卡接口（或快速双击）"],
          expect: ["第二次失败/被忽略", "只有一条 completion"],
          covers: ["T-008"]
        },
        {
          id: "D05", title: "21 点后补打卡：两条事件", priority: "P1", deps: ["cron"],
          pre: "21:00 已产生「未完成」",
          steps: ["当晚补打卡"],
          expect: ["收件箱同时有「未完成」和「完成了」", "未完成那条标注「后来补上了」"],
          covers: ["T-047"]
        },
        {
          id: "D06", title: "补打卡后未完成那条不占待处理", priority: "P1", deps: ["cron"],
          pre: "同 D05",
          steps: ["看角标与待处理分组"],
          expect: ["「未完成」不算待处理", "角标只按新产生的完成事件算"],
          covers: ["T-048"]
        },
        {
          id: "D07", title: "打卡后监督者角标 +1", priority: "P0", deps: ["two-accounts"],
          pre: "B 的角标为 0",
          steps: ["A 打卡"],
          expect: ["B 的收件箱 tab 角标变 1"],
          covers: ["T-050"]
        }
      ]
    },
    {
      id: "postpone",
      name: "改期",
      cases: [
        {
          id: "E01", title: "改期只能到明天，没有日期选择器", priority: "P0", deps: [],
          pre: "今天的目标未完成",
          steps: ["点「改期」"],
          expect: ["页面显示固定文案「改到 X月X日」", "没有日期 picker", "确认后新到期日 = 明天"],
          covers: ["T-062"]
        },
        {
          id: "E02", title: "连续第 2 次推迟先弹确认", priority: "P0", deps: [],
          pre: "昨天刚推迟过一次",
          steps: ["今天再点推迟"],
          expect: ["弹「今天会算缺卡」", "点「再想想」不发请求"],
          covers: ["T-070"]
        },
        {
          id: "E03", title: "已过期目标改期 = 明天", priority: "P1", deps: ["sql"],
          pre: "目标到期日是前天",
          steps: ["改期"],
          expect: ["新到期日 = 明天（不是前天+1）"],
          covers: ["T-062"]
        },
        {
          id: "E04", title: "21 点后改期自动结案未完成", priority: "P1", deps: ["cron"],
          pre: "21:00 已产生未完成事件且未确认",
          steps: ["推迟同一目标"],
          expect: ["未完成那条自动变成「不用处理」", "只留改期一条待处理"],
          covers: ["T-063"]
        },
        {
          id: "E05", title: "改期会通知监督者", priority: "P1", deps: ["two-accounts"],
          pre: "A 有今天的目标",
          steps: ["A 推迟"],
          expect: ["B 收件箱出现「改期了」并标待处理", "角标 +1"],
          covers: ["T-063"]
        }
      ]
    },
    {
      id: "event",
      name: "收件箱与事件",
      cases: [
        {
          id: "F01", title: "收件箱分成「等我处理 / 消息」", priority: "P0", deps: ["two-accounts"],
          pre: "B 同时有完成事件和「接受了邀请」",
          steps: ["打开收件箱"],
          expect: ["完成在「等我处理」", "已接受在「消息」", "消息不带待处理标记"],
          covers: ["T-072"]
        },
        {
          id: "F02", title: "消息组显示原因", priority: "P1", deps: ["sql"],
          pre: "有一条断卡消息",
          steps: ["看收件箱消息组"],
          expect: ["显示「已断卡」+ 原因文案（如「监督者没在当天确认」）"],
          covers: ["T-069", "T-072"]
        },
        {
          id: "F03", title: "角标按待处理算，不按未读", priority: "P0", deps: [],
          pre: "有一条看完但没确认的事件",
          steps: ["看角标"],
          expect: ["仍然计数（看过了 ≠ 处理完）"],
          covers: ["T-050"]
        },
        {
          id: "F04", title: "评论并确认清掉待办", priority: "P0", deps: [],
          pre: "有一条待处理事件",
          steps: ["写评论 + 确认"],
          expect: ["该条变成「已确认」", "角标 -1", "对方收件箱出现未读「对方回应」"],
          covers: ["T-013", "T-049"]
        },
        {
          id: "F05", title: "被监督者看不到确认按钮", priority: "P0", deps: ["two-accounts"],
          pre: "A 收到 21:00 的自提醒",
          steps: ["A 打开这条事件"],
          expect: ["没有评论/确认输入框", "只有内容展示"],
          covers: ["T-059", "T-061"]
        },
        {
          id: "F06", title: "对方回应未读标记", priority: "P1", deps: ["two-accounts"],
          pre: "B 刚确认了 A 的完成",
          steps: ["A 看收件箱 → 对方回应"],
          expect: ["有新未读", "点开后未读消失"],
          covers: ["T-043"]
        },
        {
          id: "F07", title: "事件详情键盘不挡输入", priority: "P2", deps: ["device"],
          pre: "任意事件详情",
          steps: ["点评论框，弹出键盘"],
          expect: ["评论栏跟着抬高，不被键盘遮住", "失焦后落回"],
          covers: ["T-053"]
        },
        {
          id: "F08", title: "越权：别人的事件打不开", priority: "P0", deps: ["sql"],
          pre: "有第三个账号",
          steps: ["用第三个账号请求 A 的事件详情"],
          expect: ["403 / 404", "响应体不含事件内容"],
          covers: ["T-059"]
        },
        {
          id: "F09", title: "收件箱分页", priority: "P2", deps: ["sql"],
          pre: "事件超过 20 条",
          steps: ["下拉加载更多"],
          expect: ["能翻到更早的事件", "不重复、不丢"],
          covers: ["T-012"]
        }
      ]
    },
    {
      id: "note",
      name: "目标留言",
      cases: [
        {
          id: "G01", title: "留言双方可见", priority: "P1", deps: ["two-accounts"],
          pre: "A 在目标页写一条留言",
          steps: ["B 打开同一个目标"],
          expect: ["能看到这条留言和作者"],
          covers: ["T-042"]
        },
        {
          id: "G02", title: "对方新增留言，3 秒内出现", priority: "P1", deps: ["two-accounts"],
          pre: "两人同时开着同一个目标页",
          steps: ["A 发一条新留言"],
          expect: ["B 页面几秒内自动出现新留言（无需手动刷新）"],
          covers: ["T-045"]
        },
        {
          id: "G03", title: "留言未读角标", priority: "P2", deps: ["two-accounts"],
          pre: "B 没看过 A 的新留言",
          steps: ["看 B 的首页卡片"],
          expect: ["卡片上有未读数字", "点进目标后清零"],
          covers: ["T-041"]
        },
        {
          id: "G04", title: "留言长度上限 255", priority: "P2", deps: [],
          pre: "任意目标页",
          steps: ["粘贴 300 字并提交"],
          expect: ["截断或提示超长", "接口返回 40002"],
          covers: ["T-042"]
        },
        {
          id: "G05", title: "断网时轮询不刷屏", priority: "P2", deps: ["network"],
          pre: "目标页打开中",
          steps: ["关掉 Wi-Fi 与流量，等 30 秒"],
          expect: ["不弹错误弹窗", "恢复网络后自动重新拉到留言"],
          covers: ["T-045"]
        }
      ]
    },
    {
      id: "profile",
      name: "我的页与资料",
      cases: [
        {
          id: "H01", title: "改昵称并保存", priority: "P1", deps: [],
          pre: "已登录",
          steps: ["改昵称 → 保存"],
          expect: ["保存成功", "对方看到的昵称同步更新"],
          covers: ["T-016"]
        },
        {
          id: "H02", title: "上传头像", priority: "P1", deps: ["device"],
          pre: "已登录",
          steps: ["选一张图上传"],
          expect: ["上传成功并立刻显示", "刷新后仍在"],
          covers: ["T-030"]
        },
        {
          id: "H03", title: "头像加载失败回退到首字", priority: "P2", deps: ["sql"],
          pre: "把某个头像文件删掉",
          steps: ["回到首页"],
          expect: ["显示首字头像，不是裂图"],
          covers: ["T-031"]
        },
        {
          id: "H04", title: "结束关系要二次确认", priority: "P1", deps: [],
          pre: "有进行中的关系",
          steps: ["点结束关系"],
          expect: ["弹确认框", "取消后什么都不变"],
          covers: ["T-042"]
        },
        {
          id: "H05", title: "关系列表可点进详情", priority: "P2", deps: [],
          pre: "有至少一条关系",
          steps: ["在「我的」页点关系"],
          expect: ["进入关系/目标详情"],
          covers: ["T-042"]
        }
      ]
    },
    {
      id: "notify",
      name: "通知与额度",
      cases: [
        {
          id: "I01", title: "没配模板：不弹窗、业务照常", priority: "P0", deps: [],
          pre: "config.js 的 SUBSCRIBE_TEMPLATE_ID 为空",
          steps: ["生成邀请码", "接受邀请", "打卡", "评论确认"],
          expect: ["全程不弹订阅窗", "所有动作照常成功", "事件都在站内"],
          covers: ["T-057", "T-071"]
        },
        {
          id: "I02", title: "有模板：授权后额度 +1", priority: "P0", deps: ["templates"],
          pre: "模板 id 已配置（前后端一致）",
          steps: ["生成邀请码，弹窗里勾选同意"],
          expect: ["只弹一个订阅窗", "授权后 user_push_quota 的 daily 行 +1"],
          covers: ["T-058", "T-071"]
        },
        {
          id: "I03", title: "额度 0 时降级站内，事件不丢", priority: "P0", deps: ["templates"],
          pre: "收件人 daily 额度为 0",
          steps: ["触发一次会给他的事件"],
          expect: ["没有微信推送", "站内照常有这条", "额度不为负"],
          covers: ["T-055", "T-058"]
        },
        {
          id: "I04", title: "额度按用户，不按关系", priority: "P1", deps: ["sql"],
          pre: "B 监督 A 和 C，两条关系",
          steps: ["看 user_push_quota"],
          expect: ["B 只有一行 daily，不是两行", "两个关系的推送扣同一行"],
          covers: ["T-058"]
        },
        {
          id: "I05", title: "断卡共用同一个模板与额度池", priority: "P1", deps: ["templates", "sql"],
          pre: "收件人 daily 额度还有 1 次",
          steps: ["触发一次断卡"],
          expect: ["断卡能推出去（扣的还是 daily 池）", "push_log.template_id 是 daily 的模板 id", "额度变成 0"],
          covers: ["T-058", "T-069"]
        },
        {
          id: "I06", title: "推送失败只留痕，不重试", priority: "P2", deps: ["templates"],
          pre: "有模板但用户未订阅",
          steps: ["触发推送"],
          expect: ["微信返回 43101", "push_log 一行 FAILED", "没有重试记录", "用户端无感"],
          covers: ["T-052", "T-055"]
        }
      ]
    },
    {
      id: "contract",
      name: "契约：连胜 / 豁免 / 断卡",
      cases: [
        {
          id: "J01", title: "履约：连胜 +1", priority: "P0", deps: ["cron", "sql"],
          pre: "把目标挪到昨天，完成后由监督者确认",
          steps: ["等结算"],
          expect: ["streak_count +1", "last_settled_on = 昨天", "首页显示「连续 N 天」"],
          covers: ["T-067"]
        },
        {
          id: "J02", title: "结算幂等：跑两次不翻倍", priority: "P0", deps: ["cron"],
          pre: "刚结算完",
          steps: ["再等一次结算"],
          expect: ["streak_count 不变"],
          covers: ["T-067"]
        },
        {
          id: "J03", title: "监督者没确认 → 缺卡 → 断卡", priority: "P0", deps: ["cron", "sql"],
          pre: "昨天完成但监督者没确认；没有豁免",
          steps: ["等结算"],
          expect: ["关系 BROKEN", "目标 TERMINATED", "双方各一条「断卡了」，原因写「监督者没在当天确认」"],
          covers: ["T-069"]
        },
        {
          id: "J04", title: "连胜第 7 天拿到豁免", priority: "P0", deps: ["cron", "sql"],
          pre: "streak_count 改成 6，昨天完成且已确认",
          steps: ["等结算"],
          expect: ["streak_count = 7", "immunity_expires_at = 结算时刻 + 7 天", "首页显示豁免到期日"],
          covers: ["T-068"]
        },
        {
          id: "J05", title: "缺卡但有豁免：消耗掉，不断卡", priority: "P0", deps: ["cron", "sql"],
          pre: "有一张未过期豁免；昨天没完成",
          steps: ["等结算"],
          expect: ["streak_count +1", "豁免被清空", "收到「用掉一张豁免」", "关系仍是 ACTIVE"],
          covers: ["T-068", "T-069"]
        },
        {
          id: "J06", title: "断卡后首页出现「关系已断」卡片", priority: "P0", deps: ["sql"],
          pre: "刚断卡",
          steps: ["打开首页"],
          expect: ["两组里都没有这条关系", "多一张「关系已断」卡片", "显示第几代、断之前连胜几天", "有「重新邀请」"],
          covers: ["T-074"]
        },
        {
          id: "J07", title: "重新接受 = 新代次", priority: "P0", deps: ["two-accounts", "sql"],
          pre: "关系已 BROKEN",
          steps: ["从断卡卡片重新邀请并接受"],
          expect: ["断卡卡片消失", "新关系显示「还没开始连胜」", "generation = 2", "自带 7 天豁免", "旧代次仍 BROKEN"],
          covers: ["T-064", "T-065"]
        },
        {
          id: "J08", title: "旧代次只读", priority: "P1", deps: ["sql"],
          pre: "已完成一次断卡并重建",
          steps: ["翻旧代次的事件与目标"],
          expect: ["能看详情与评论", "不能打卡", "不占待处理、不进角标"],
          covers: ["T-069"]
        },
        {
          id: "J09", title: "连续第 2 次推迟 = 缺卡", priority: "P1", deps: ["cron", "sql"],
          pre: "consecutive_postpones 已是 1，昨天又推迟且确认",
          steps: ["等结算"],
          expect: ["当天按缺卡处理（走豁免或断卡）", "连胜归零"],
          covers: ["T-067"]
        },
        {
          id: "J10", title: "23:59 之后确认不算当天", priority: "P2", deps: ["sql"],
          pre: "把 confirmed_at 改成次日 00:03",
          steps: ["等结算"],
          expect: ["当天按缺卡结算"],
          covers: ["T-067"]
        }
      ]
    },
    {
      id: "safety",
      name: "边界与防滥用",
      cases: [
        {
          id: "K01", title: "写接口限流", priority: "P1", deps: [],
          pre: "同一账号",
          steps: ["1 分钟内连续点打卡/评论 25 次"],
          expect: ["超限后返回 429", "没有产生额外数据"],
          covers: ["T-020"]
        },
        {
          id: "K02", title: "邀请码枚举限流", priority: "P1", deps: [],
          pre: "同一 IP",
          steps: ["连续试 10 个错误邀请码"],
          expect: ["超限后 429", "不泄露「码是否存在」的差异"],
          covers: ["T-020"]
        },
        {
          id: "K03", title: "重复提交同一确认（幂等）", priority: "P0", deps: [],
          pre: "有一条待确认事件",
          steps: ["快速双击「确认」"],
          expect: ["只确认一次", "额度只 +1"],
          covers: ["T-013"]
        },
        {
          id: "K04", title: "断网打卡：失败但不脏数据", priority: "P1", deps: ["network"],
          pre: "打开打卡页",
          steps: ["断网后点打卡", "恢复网络再点一次"],
          expect: ["第一次提示失败、按钮恢复可点", "第二次成功且只有一条 completion"],
          covers: ["T-008"]
        },
        {
          id: "K05", title: "接口错误信息不回显用户输入", priority: "P2", deps: [],
          pre: "任意",
          steps: ["提交一个带 <script> 的昵称，触发校验错误"],
          expect: ["错误提示里不含原始输入", "页面没有脚本执行"],
          covers: ["AGENTS §13"]
        },
        {
          id: "K06", title: "跨天边界：23:59 打卡算今天", priority: "P1", deps: ["sql"],
          pre: "把目标到期日设成今天",
          steps: ["23:59 打卡"],
          expect: ["算今天履约", "结算时连胜 +1"],
          covers: ["T-067"]
        },
        {
          id: "K07", title: "多设备同时操作同一目标", priority: "P2", deps: ["device"],
          pre: "A 两台设备登录同一账号",
          steps: ["两边同时点打卡"],
          expect: ["只有一次成功", "另一边提示已完成"],
          covers: ["T-008"]
        },
        {
          id: "K08", title: "长列表不卡", priority: "P2", deps: ["sql"],
          pre: "事件 100 条以上",
          steps: ["滚动收件箱"],
          expect: ["滚动流畅", "分页加载不重复"],
          covers: ["T-012"]
        }
      ]
    }
  ]
}
