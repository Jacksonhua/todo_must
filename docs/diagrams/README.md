# 业务流程图

`docs/SPEC.md` + `docs/API.md` + 两份 2026-11-28 设计（双向通知、连胜与断卡）。
每张图都有三种形态：Mermaid 源文件、渲染图、draw.io 可编辑文件（部分图没有 drawio，见下）。

## 文件

| 图 | 内容 | drawio |
|---|---|---|
| `01-journey` | 建立关系与授权：登录 → 邀请码 → 接受 → 建关系 + 初始目标 | ✅ |
| `02-daily-loop` | 每日闭环：打卡 → 写事件 → 扣额度 → 推送 → 确认 +1 | ✅ |
| `03-notify-matrix` | 通知矩阵：事件 → 收件人 → 模板 → 额度 | — |
| `04-timeline` | 一天的时间轴：00:00 / 21:00 / 23:59 / 次日 00:05 | — |
| `05-postpone` | 推迟：只能 +1 天、连续第 2 次弹确认、21 点后自动结案 | ✅ |
| `06-streak-state` | 履约 / 豁免 / 缺卡 / 断卡 | ✅ |
| `07-generation` | 关系代次：断卡后重建 generation + 1 | ✅ |
| `08-er` | 数据模型：现状与目标结构 | — |
| `09-push-fallback` | 推送失败降级：额度 0 / 微信错误 / 超时 | ✅ |

为什么矩阵、时间轴、ER 没有 drawio：它们本质是表格/时间轴，draw.io 里的等价物
是**表格形状**，手画一遍只会得到一张更难维护的图；Mermaid 已经能表达，PPT 里也改用表格。

## 重新生成

需要 Node（已有）+ 本机 Chrome（不下载 Chromium）。

```powershell
# 1. 装一次 mermaid-cli（装到临时目录，不进仓库）
$env:PUPPETEER_SKIP_DOWNLOAD='1'
npm install --prefix "$env:TEMP\mmdc" @mermaid-js/mermaid-cli

# 2. 渲染 PNG（--size 1500、scale 1：字号和 PPT 里的显示尺寸对得上）
$bin = "$env:TEMP\mmdc\node_modules\.bin\mmdc.cmd"
Get-ChildItem docs\diagrams\*.mmd | ForEach-Object {
  & $bin -c docs\diagrams\mermaid-config.json -i $_.FullName `
        -o ($_.FullName -replace '\.mmd$','.png') -b white --size 1500 -s 1
}

# 3. 重新生成 draw.io
python docs\diagrams\build_drawio.py
```

`mermaid-config.json` 里的 `fontSize: 26px` 是给「缩到幻灯片宽度」用的：
默认 16px 缩到 1150px 宽会糊成 10px 左右。

## 约定

- 图里只写**事实**；「待实现」靠 PPT 的角标和文字标注，不画进图里（否则半年后看不出哪条是设计）
- 节点标签尽量短：Mermaid 的自动布局对长中文不友好，长句放讲稿/PPT 要点
- 改图只改 `.mmd`，PNG 和 drawio 由脚本/命令生成，不手改
