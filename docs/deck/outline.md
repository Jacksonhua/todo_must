# 双人 Todo —— 业务全景（PPT 大纲）

- 版本：2026-11-28
- 依据：`docs/SPEC.md`、`docs/API.md`、`GLOSSARY.md`、
  `docs/superpowers/specs/2026-11-28-bidirectional-notification-design.md`、
  `docs/superpowers/specs/2026-11-28-streak-break-design.md`
- 口径：**已实现** 与 **待实现（设计已定）** 严格分开；待实现的页右上角挂角标
- 版式：16:9，浅色，靛蓝 `#2F4B7C` + 薄荷 `#3FB8A6`，中文
- 产物：`双人Todo-业务全景.pptx`（可编辑）、`双人Todo-业务全景.pdf`（排版版）

## 页码与内容（与最终稿一致）

| # | 页 | 类型 | 要点 | 配图 |
|---|---|---|---|---|
| 1 | 封面 | cover | 双人 Todo：一条不能断的链 | — |
| 2 | 一句话与三个角色 | cards | 被监督者 / 监督者 / 关系 | — |
| 3 | 要解决的问题 | bullets | 自律是变量，提醒不解决「没人看见」 | — |
| 4 | 关系模型 | bullets | 有向、一条关系一条链、可被多人监督 | — |
| 5 | 建立关系 | stack | 邀请码 7 天 → 接受并授权 → 建关系 + 初始目标 | `01-journey` |
| 6 | 每日闭环 | stack | 打卡 → 写事件 → 扣额度 → 推送 → 确认 +1 | `02-daily-loop` |
| 7 | 目标链规则 | bullets | 只能打今天、下一个日期服务端算、清单规则 | — |
| 8 | 两条定时任务 | table | 21:00 扫描 / 23:59 截止 / 次日 00:05 结算 | — |
| 9 | 通知矩阵 | table | 谁收、走哪个模板、扣谁的额度 | — |
| 10 | 授权时机 | table | `requestSubscribeMessage` 只能由点击触发 | — |
| 11 | 额度模型 | cards | 现状 per-relation → 目标 per-user + 模板 | — |
| 12 | 推送失败降级 | stack | AFTER_COMMIT、不重试、`push_log`、已知缺口 | `09-push-fallback` |
| 13 | 推迟 | stack | 只能 +1 天、42212、21 点后自动结案 | `05-postpone` |
| 14 | 连胜 / 豁免 / 断卡 | stack | 7 天 1 张、不叠加、缺卡断关系 | `06-streak-state` |
| 15 | 关系代次 | stack | relation.id + generation、历史只读 | `07-generation` |
| 16 | 数据模型 | cards | 现在 / 目标 / 代价（完整 ER 见 `08-er.mmd`） | — |
| 17 | 路线图 | roadmap | Phase 0~3，每批可独立跑通 | — |
| 18 | 关键取舍 | columns | 错过就错过 / 宁可少推不可多算 / 断关系很痛 | — |

## 讲法建议

- 3~7 页讲**现在能跑的**，用真实接口名，方便对照代码
- 8~16 页讲**设计已定但未实现**，看右上角角标
- 17~18 页收口：为什么这么选，以及上线前必须补的三件事
  （`push_log` 全量留痕、模板申请、双人真机闭环）

## 待实现清单（贯穿全篇的角标）

- [ ] 双向通知（`event.receiver_id`、21:00 提醒自己、邀请被接受）
- [ ] 按用户额度（`user_push_quota`）、解散不清零
- [ ] 推迟只能 +1 天并推送
- [ ] 连胜 / 豁免 / 断卡 / 关系代次
- [ ] 断卡独立模板 `break`
- [ ] `push_log` 全量留痕（运行时异常）

## 重新生成

```powershell
python docs\diagrams\build_drawio.py     # draw.io
python docs\deck\build_deck.py           # HTML（PDF 的源）
chrome --headless=new --no-pdf-header-footer `
  --print-to-pdf=docs\deck\双人Todo-业务全景.pdf docs\deck\deck.html
python docs\deck\build_pptx.py           # PPTX
```
