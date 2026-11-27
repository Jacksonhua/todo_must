"""把流程图 DSL 生成 draw.io（diagrams.net）可编辑的 .drawio 文件。

为什么用脚本：7 张图的 mxGraph XML 手写会有一半时间是复制粘贴坐标，
改一处连线要改三处；脚本里只描述节点和边，坐标是唯一的真相。

用法：python docs/diagrams/build_drawio.py
"""

from __future__ import annotations

import pathlib
from xml.etree import ElementTree as ET

HERE = pathlib.Path(__file__).resolve().parent

STYLE = {
    "done": "rounded=1;whiteSpace=wrap;html=1;arcSize=10;fillColor=#E8F1FB;strokeColor=#2F4B7C;fontColor=#16324F;",
    "todo": "rounded=1;whiteSpace=wrap;html=1;arcSize=10;fillColor=#EAF7F4;strokeColor=#3FB8A6;fontColor=#134E47;",
    "bad": "rounded=1;whiteSpace=wrap;html=1;arcSize=10;fillColor=#FDECEC;strokeColor=#C0392B;fontColor=#7B241C;",
    "plain": "rounded=1;whiteSpace=wrap;html=1;arcSize=10;fillColor=#FFFFFF;strokeColor=#9AA0A6;fontColor=#3C4043;",
    "diamond": "rhombus;whiteSpace=wrap;html=1;fillColor=#FFFFFF;strokeColor=#5F6B7A;fontColor=#202124;",
    "group": "rounded=0;whiteSpace=wrap;html=1;dashed=1;fillColor=none;strokeColor=#B7BEC7;",
    "start": "ellipse;whiteSpace=wrap;html=1;fillColor=#2F4B7C;strokeColor=#2F4B7C;fontColor=#FFFFFF;",
}

EDGE = (
    "edgeStyle=orthogonalEdgeStyle;rounded=1;html=1;endArrow=block;endFill=1;"
    "strokeColor=#5F6B7A;fontSize=11;labelBackgroundColor=#FFFFFF;"
)
EDGE_DASHED = EDGE + "dashed=1;"


def node(nid, label, kind, x, y, w, h):
    return {"id": nid, "label": label, "kind": kind, "x": x, "y": y, "w": w, "h": h}


def edge(src, dst, label="", dashed=False, exit_=None):
    return {"src": src, "dst": dst, "label": label, "dashed": dashed, "exit": exit_}


def cell(parent, cid, value, style, vertex=False, edge_=False):
    el = ET.SubElement(parent, "mxCell", id=cid, value=value, style=style)
    if vertex:
        el.set("vertex", "1")
    if edge_:
        el.set("edge", "1")
    el.set("parent", "1")
    return el


def build(name, page_w, page_h, nodes, edges, groups=()):
    mxfile = ET.Element("mxfile", host="app.diagrams.net", agent="duotodo", version="24.7.17")
    diagram = ET.SubElement(mxfile, "diagram", id=name, name=name)
    model = ET.SubElement(
        diagram,
        "mxGraphModel",
        dx="1400",
        dy="900",
        grid="1",
        gridSize="10",
        guides="1",
        tooltips="1",
        connect="1",
        arrows="1",
        fold="1",
        page="1",
        pageScale="1",
        pageWidth=str(page_w),
        pageHeight=str(page_h),
        math="0",
        shadow="0",
    )
    root = ET.SubElement(model, "root")
    ET.SubElement(root, "mxCell", id="0")
    ET.SubElement(root, "mxCell", id="1", parent="0")

    for i, g in enumerate(groups):
        c = cell(root, f"g{i + 1}", g["label"], STYLE["group"], vertex=True)
        ET.SubElement(
            c, "mxGeometry", x=str(g["x"]), y=str(g["y"]), width=str(g["w"]), height=str(g["h"]), **{"as": "geometry"}
        )

    for n in nodes:
        style = STYLE[n["kind"]] if n["kind"] in STYLE else STYLE["plain"]
        c = cell(root, n["id"], n["label"], style, vertex=True)
        ET.SubElement(
            c,
            "mxGeometry",
            x=str(n["x"]),
            y=str(n["y"]),
            width=str(n["w"]),
            height=str(n["h"]),
            **{"as": "geometry"},
        )

    for i, e in enumerate(edges):
        c = cell(root, f"e{i + 1}", e["label"], EDGE_DASHED if e["dashed"] else EDGE, edge_=True)
        c.set("source", e["src"])
        c.set("target", e["dst"])
        geo = ET.SubElement(c, "mxGeometry", relative="1", **{"as": "geometry"})
        if e["exit"] == "top":
            c.set("style", c.get("style") + "exitX=0.5;exitY=0;exitDx=0;exitDy=0;entryX=0.5;entryY=1;entryDx=0;entryDy=0;")
        elif e["exit"] == "left":
            c.set("style", c.get("style") + "exitX=0;exitY=0.5;exitDx=0;exitDy=0;entryX=0.5;entryY=0;entryDx=0;entryDy=0;")
        del geo

    ET.indent(mxfile, space="  ")
    out = HERE / f"{name}.drawio"
    body = ET.tostring(mxfile, encoding="unicode")
    out.write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + body, encoding="utf-8")
    return out


DIAGRAMS = []

# ---------------------------------------------------------------- 01 用户旅程
DIAGRAMS.append(
    build(
        "01-journey",
        1200,
        1250,
        [
            node("a", "微信登录<br>code2Session → JWT 7 天", "done", 420, 30, 320, 60),
            node("b", "被监督者写下第一个目标<br>POST /relations/invitations", "done", 420, 130, 320, 64),
            node("c", "邀请码（7 天有效）<br>分享给监督者", "done", 420, 234, 320, 64),
            node("d", "监督者点「接受并开启提醒」<br>一次点击同时拉起订阅弹窗", "done", 420, 338, 320, 64),
            node("e", "granted？", "diamond", 480, 442, 200, 90),
            node("f", "建关系 + 初始目标<br>额度 +1", "done", 140, 570, 300, 64),
            node("g", "建关系 + 初始目标<br>额度 0，通知降级站内", "plain", 720, 570, 320, 64),
            node("h", "每日闭环<br>打卡 / 推迟 / 确认", "done", 420, 690, 320, 64),
            node("i", "缺卡？", "diamond", 480, 794, 200, 90),
            node("j", "连胜 +1", "todo", 120, 920, 280, 60),
            node("k", "有豁免？", "diamond", 660, 910, 200, 90),
            node("l", "自动消耗豁免<br>连胜继续", "todo", 460, 1040, 300, 64),
            node("m", "断卡<br>relation.status = BROKEN", "bad", 820, 1030, 300, 74),
            node("n", "重新邀请 → 新代次<br>generation + 1", "bad", 820, 1150, 300, 64),
        ],
        [
            edge("a", "b"),
            edge("b", "c"),
            edge("c", "d"),
            edge("d", "e"),
            edge("e", "f", "同意"),
            edge("e", "g", "拒绝"),
            edge("f", "h"),
            edge("g", "h"),
            edge("h", "i"),
            edge("i", "j", "否"),
            edge("i", "k", "是"),
            edge("k", "l", "有"),
            edge("k", "m", "没有"),
            edge("m", "n"),
            edge("n", "b", "重新开始", dashed=True),
        ],
    )
)

# ---------------------------------------------------------------- 02 每日闭环
DIAGRAMS.append(
    build(
        "02-daily-loop",
        900,
        1150,
        [
            node("a", "被监督者打卡<br>POST /goals/{id}/complete", "done", 270, 30, 360, 64),
            node("b", "完成当前目标 + 接上下一个<br>同一事务", "done", 270, 134, 360, 64),
            node("c", "写「完成」事件<br>收件人 = 监督者", "done", 270, 238, 360, 64),
            node("d", "事务提交后才推送<br>AFTER_COMMIT", "plain", 270, 342, 360, 64),
            node("e", "条件扣减监督者额度 1", "plain", 270, 446, 360, 60),
            node("f", "sendSubscribeMessage", "plain", 270, 546, 360, 60),
            node("g", "结果？", "diamond", 320, 640, 260, 90),
            node("h", "微信通知「已完成」<br>push_log = SUCCESS", "todo", 60, 780, 300, 64),
            node("i", "失败 / 超时 / 无额度<br>push_log 留痕，额度不回补", "bad", 520, 780, 320, 70),
            node("j", "事件始终在收件箱<br>降级站内", "plain", 300, 890, 320, 60),
            node("k", "监督者评论 + 确认（granted）", "done", 270, 990, 360, 60),
            node("l", "confirmed_at = now<br>额度 +1", "done", 270, 1080, 360, 60),
        ],
        [
            edge("a", "b"),
            edge("b", "c"),
            edge("c", "d"),
            edge("d", "e"),
            edge("e", "f"),
            edge("f", "g"),
            edge("g", "h", "成功"),
            edge("g", "i", "失败"),
            edge("h", "j"),
            edge("i", "j"),
            edge("j", "k"),
            edge("k", "l"),
        ],
    )
)

# ---------------------------------------------------------------- 05 推迟
DIAGRAMS.append(
    build(
        "05-postpone",
        1250,
        1250,
        [
            node("a", "被监督者点「推迟」", "done", 430, 30, 320, 60),
            node("b", "目标到期日 ≤ 今天？", "diamond", 460, 130, 260, 90),
            node("c", "42211<br>不能操作未到期的目标", "plain", 60, 140, 280, 64),
            node("d", "连续第 2 次推迟？", "diamond", 460, 260, 260, 90),
            node("e", "弹确认：今天会算缺卡", "todo", 430, 390, 320, 64),
            node("f", "取消，什么都不发生", "plain", 120, 500, 280, 60),
            node("g", "新到期日 = 今天 + 1<br>服务端计算，客户端不能选", "todo", 430, 500, 340, 70),
            node("h", "旧目标终止 + 接上新目标<br>写「推迟」事件", "todo", 430, 610, 340, 70),
            node("i", "已有未确认的「未完成」事件？", "diamond", 450, 720, 300, 90),
            node("j", "自动标已读、结案<br>（和补打卡一致）", "plain", 100, 860, 300, 70),
            node("k", "只留推迟事件", "plain", 830, 860, 240, 60),
            node("l", "推送监督者（-1）", "todo", 430, 960, 300, 60),
            node("m", "监督者评论 + 确认（+1）", "todo", 430, 1050, 300, 60),
            node("n", "当天算履约，连胜 +1", "todo", 430, 1140, 300, 60),
        ],
        [
            edge("a", "b"),
            edge("b", "c", "否"),
            edge("b", "d", "是"),
            edge("d", "e", "是"),
            edge("e", "f", "取消"),
            edge("e", "g", "确认"),
            edge("d", "g", "否"),
            edge("g", "h"),
            edge("h", "i"),
            edge("i", "j", "有"),
            edge("i", "k", "没有"),
            edge("j", "l"),
            edge("k", "l"),
            edge("l", "m"),
            edge("m", "n"),
        ],
    )
)

# ---------------------------------------------------------------- 06 连胜状态
DIAGRAMS.append(
    build(
        "06-streak-state",
        1250,
        800,
        [
            node("start", "起点", "start", 150, 380, 90, 50),
            node("new", "新关系<br>赠送 1 张豁免（7 天）", "todo", 300, 360, 280, 80),
            node("on", "履约中<br>连胜 N 天", "todo", 650, 360, 240, 80),
            node("mile", "里程碑：连胜满 7 天<br>获得 / 刷新 1 张豁免", "todo", 960, 250, 240, 90),
            node("miss", "缺卡<br>未完成 / 未确认 / 连续第 2 次推迟", "bad", 650, 520, 260, 100),
            node("immune", "有豁免：自动消耗<br>连胜继续", "todo", 300, 540, 260, 80),
            node("broken", "已断卡<br>目标终止 + 双方站内消息", "bad", 960, 520, 240, 100),
            node("end", "结束", "start", 1150, 700, 90, 50),
        ],
        [
            edge("start", "new"),
            edge("new", "on", "开始履约"),
            edge("on", "on", "完成 / 推迟 + 确认"),
            edge("on", "mile", "满 7 天"),
            edge("mile", "on", "回到履约"),
            edge("on", "miss", "缺卡"),
            edge("miss", "immune", "有豁免"),
            edge("immune", "on", "连胜继续"),
            edge("miss", "broken", "没有豁免"),
            edge("broken", "end"),
            edge("broken", "new", "重新邀请 → 新代次", dashed=True),
        ],
    )
)

# ---------------------------------------------------------------- 07 关系代次
DIAGRAMS.append(
    build(
        "07-generation",
        1250,
        700,
        [
            {"id": "g1", "label": "第 1 代（历史，只读）", "kind": "group", "x": 40, "y": 40, "w": 500, "h": 520},
            {"id": "g2", "label": "第 2 代（当前）", "kind": "group", "x": 700, "y": 40, "w": 500, "h": 520},
            node("r1", "relation.id = 101<br>generation = 1<br>status = BROKEN", "plain", 140, 120, 300, 100),
            node("d1", "goal / event<br>relation_id = 101", "plain", 140, 280, 300, 80),
            node("r2", "relation.id = 207<br>generation = 2<br>status = ACTIVE", "todo", 800, 120, 300, 100),
            node("d2", "goal / event<br>relation_id = 207", "todo", 800, 280, 300, 80),
            node("uk", "唯一键<br>supervised_id + supervisor_id + generation", "plain", 380, 480, 480, 70),
        ],
        [
            edge("r1", "r2", "断卡后重新邀请 / 接受<br>MAX(generation) + 1"),
            edge("r1", "d1", "一对多", dashed=True),
            edge("r2", "d2", "一对多", dashed=True),
        ],
    )
)

# ---------------------------------------------------------------- 09 推送降级
DIAGRAMS.append(
    build(
        "09-push-fallback",
        950,
        1100,
        [
            node("a", "事务提交<br>AFTER_COMMIT", "plain", 290, 30, 340, 64),
            node("b", "收件人额度 > 0？", "diamond", 340, 130, 240, 90),
            node("c", "SKIPPED_NO_QUOTA<br>不扣、不调微信", "plain", 60, 270, 300, 70),
            node("d", "条件扣减 1<br>WHERE remaining_count > 0", "plain", 560, 270, 320, 70),
            node("e", "sendSubscribeMessage", "plain", 580, 390, 280, 60),
            node("f", "结果？", "diamond", 620, 490, 200, 90),
            node("g", "SUCCESS<br>event.pushed = 1", "todo", 300, 630, 300, 64),
            node("h", "FAILED<br>error_code = 43101 等", "plain", 650, 630, 260, 70),
            node("i", "FAILED（error_code 空）<br>当前缺口：补 catch", "bad", 60, 630, 300, 80),
            node("j", "事件仍在收件箱<br>用户下次进来照样能看到", "plain", 340, 780, 340, 70),
        ],
        [
            edge("a", "b"),
            edge("b", "d", "是"),
            edge("b", "c", "否"),
            edge("d", "e"),
            edge("e", "f"),
            edge("f", "g", "成功"),
            edge("f", "h", "微信业务错误"),
            edge("f", "i", "超时 / SDK 异常"),
            edge("g", "j"),
            edge("h", "j"),
            edge("i", "j"),
            edge("c", "j"),
        ],
    )
)

if __name__ == "__main__":
    for path in DIAGRAMS:
        ET.parse(path)
        print(f"ok  {path.relative_to(HERE.parent.parent)}  {path.stat().st_size} bytes")
