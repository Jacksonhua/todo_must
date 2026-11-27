"""把 slides.json 渲染成一份 16:9 的 HTML（再由 Chrome 无头打印成 PDF）。

为什么 PDF 不从 PPT 转：本机没有 LibreOffice，PPT→PDF 会丢字体和版式；
同一份内容直接排 HTML，中文断行更可控。
"""

from __future__ import annotations

import html
import json
import pathlib

HERE = pathlib.Path(__file__).resolve().parent
DATA = json.loads((HERE / "slides.json").read_text(encoding="utf-8"))
T = DATA["meta"]["theme"]

CSS = f"""
@page {{ size: 1280px 720px; margin: 0; }}
* {{ box-sizing: border-box; }}
html, body {{ margin: 0; padding: 0; }}
body {{ font-family: "Microsoft YaHei", "PingFang SC", "Noto Sans SC", sans-serif;
        color: {T['ink']}; -webkit-print-color-adjust: exact; print-color-adjust: exact; }}
.slide {{ width: 1280px; height: 720px; padding: 56px 64px 48px; position: relative;
          page-break-after: always; background: {T['paper']}; overflow: hidden; }}
.slide:last-child {{ page-break-after: auto; }}
.kicker {{ font-size: 15px; letter-spacing: .12em; color: {T['mint']}; font-weight: 700; }}
h1 {{ font-size: 54px; line-height: 1.15; margin: 10px 0 0; font-weight: 800; letter-spacing: -.5px; }}
h2 {{ font-size: 34px; line-height: 1.25; margin: 6px 0 0; font-weight: 800; }}
.lead {{ font-size: 22px; color: {T['grey']}; margin-top: 14px; line-height: 1.6; }}
.rule {{ width: 56px; height: 5px; background: {T['mint']}; border-radius: 3px; margin: 18px 0 0; }}
.badge {{ position: absolute; top: 58px; right: 64px; font-size: 14px; font-weight: 700;
          color: #0F6B60; background: #E4F6F2; border: 1px solid #9FDCD2;
          padding: 5px 13px; border-radius: 999px; }}
.body {{ margin-top: 26px; }}
ul {{ margin: 0; padding: 0; list-style: none; }}
li {{ position: relative; padding-left: 24px; font-size: 21px; line-height: 1.62; margin-bottom: 14px; }}
li::before {{ content: ""; position: absolute; left: 2px; top: 12px; width: 8px; height: 8px;
              border-radius: 2px; background: {T['mint']}; }}
.note {{ margin-top: 18px; padding: 14px 18px; background: {T['wash']}; border-left: 4px solid {T['navy']};
         font-size: 17px; line-height: 1.6; color: {T['grey']}; }}
.split {{ display: flex; gap: 36px; margin-top: 22px; align-items: flex-start; }}
.split .text {{ width: 41%; }}
.split .text li {{ font-size: 19px; line-height: 1.55; margin-bottom: 12px; }}
.split .art {{ width: 59%; }}
.split .art img {{ width: 100%; max-height: 512px; object-fit: contain; display: block;
                   border: 1px solid {T['line']}; border-radius: 10px; background: #fff; padding: 8px; }}
.stack img {{ display: block; margin: 18px auto 0; max-width: 100%; max-height: 300px; object-fit: contain;
              border: 1px solid {T['line']}; border-radius: 10px; background: #fff; padding: 8px; }}
.stack ul {{ display: flex; flex-wrap: wrap; margin-top: 16px; }}
.stack li {{ width: 50%; font-size: 17px; line-height: 1.5; margin-bottom: 9px; padding-left: 20px; }}
.stack li::before {{ top: 9px; width: 7px; height: 7px; }}
.cards {{ display: flex; gap: 26px; margin-top: 28px; }}
.card {{ flex: 1; border: 1px solid {T['line']}; border-radius: 12px; padding: 24px 22px;
         background: {T['wash']}; }}
.card h3 {{ margin: 0 0 10px; font-size: 21px; color: {T['navy']}; }}
.card p {{ margin: 0; font-size: 17px; line-height: 1.62; color: {T['grey']}; }}
table {{ width: 100%; border-collapse: collapse; margin-top: 24px; font-size: 18px; }}
th {{ text-align: left; font-size: 15px; letter-spacing: .04em; color: {T['grey']};
      border-bottom: 2px solid {T['navy']}; padding: 10px 12px; }}
td {{ border-bottom: 1px solid {T['line']}; padding: 14px 12px; }}
td:first-child {{ font-weight: 700; color: {T['navy']}; }}
.phases {{ display: flex; gap: 20px; margin-top: 28px; }}
.phase {{ flex: 1; border-top: 5px solid {T['mint']}; padding-top: 16px; }}
.phase:nth-child(2) {{ border-top-color: {T['navy']}; }}
.phase:nth-child(3) {{ border-top-color: #7FA6D9; }}
.phase:nth-child(4) {{ border-top-color: #C6D3E3; }}
.phase h3 {{ margin: 0 0 10px; font-size: 20px; }}
.phase li {{ font-size: 16px; padding-left: 18px; margin-bottom: 9px; line-height: 1.5; }}
.phase li::before {{ width: 6px; height: 6px; top: 9px; }}
.foot {{ position: absolute; left: 64px; right: 64px; bottom: 24px; display: flex;
         justify-content: space-between; font-size: 13px; color: #93A0AF; }}
.cover {{ background: linear-gradient(135deg, {T['navy']} 0%, #1B3355 100%); color: #fff; }}
.cover .kicker {{ color: #8FD9CD; }}
.cover h1 {{ font-size: 78px; margin-top: 18px; }}
.cover .sub {{ font-size: 40px; font-weight: 300; color: #D7E4F3; margin-top: 6px; }}
.cover .bar {{ width: 88px; height: 6px; background: {T['mint']}; margin: 28px 0 30px; border-radius: 3px; }}
.cover .meta {{ font-size: 16px; color: #A9BDD6; line-height: 1.9; }}
"""


def esc(s: str) -> str:
    return html.escape(s, quote=False)


def chrome(slide: dict, idx: int, total: int) -> str:
    badge = f'<div class="badge">{esc(slide["badge"])}</div>' if slide.get("badge") else ""
    body = render_body(slide)
    return f"""
<section class="slide">
  <div class="kicker">双人 TODO · 业务全景</div>
  <h2>{esc(slide['title'])}</h2>
  <div class="rule"></div>
  {badge}
  {body}
  <div class="foot"><span>{esc(DATA['meta']['source'])}</span><span>{idx} / {total}</span></div>
</section>"""


def render_body(s: dict) -> str:
    kind = s["kind"]
    if kind == "bullets":
        items = "".join(f"<li>{esc(b)}</li>" for b in s["bullets"])
        note = f'<div class="note">{esc(s["note"])}</div>' if s.get("note") else ""
        return f'<div class="body"><ul>{items}</ul>{note}</div>'
    if kind == "image":
        items = "".join(f"<li>{esc(b)}</li>" for b in s["bullets"])
        return (
            f'<div class="split"><div class="text"><ul>{items}</ul></div>'
            f'<div class="art"><img src="../diagrams/{esc(s["image"])}" alt=""></div></div>'
        )
    if kind == "stack":
        items = "".join(f"<li>{esc(b)}</li>" for b in s["bullets"])
        note = f'<div class="note">{esc(s["note"])}</div>' if s.get("note") else ""
        return (
            f'<div class="stack"><img src="../diagrams/{esc(s["image"])}" alt="">'
            f"<ul>{items}</ul></div>{note}"
        )
    if kind == "cards":
        cards = "".join(
            f'<div class="card"><h3>{esc(c["head"])}</h3><p>{esc(c["body"])}</p></div>' for c in s["cards"]
        )
        lead = f'<div class="lead">{esc(s["lead"])}</div>' if s.get("lead") else ""
        note = f'<div class="note">{esc(s["note"])}</div>' if s.get("note") else ""
        return f'{lead}<div class="cards">{cards}</div>{note}'
    if kind == "table":
        head = "".join(f"<th>{esc(h)}</th>" for h in s["head"])
        rows = "".join("<tr>" + "".join(f"<td>{esc(c)}</td>" for c in r) + "</tr>" for r in s["rows"])
        note = f'<div class="note">{esc(s["note"])}</div>' if s.get("note") else ""
        return f"<table><thead><tr>{head}</tr></thead><tbody>{rows}</tbody></table>{note}"
    if kind == "roadmap":
        cols = "".join(
            "<div class='phase'><h3>" + esc(p["head"]) + "</h3><ul>"
            + "".join(f"<li>{esc(i)}</li>" for i in p["items"]) + "</ul></div>"
            for p in s["phases"]
        )
        return f'<div class="phases">{cols}</div>'
    if kind == "columns":
        cols = "".join(
            f'<div class="card"><h3>{esc(c["head"])}</h3><ul>'
            + "".join(f"<li>{esc(i)}</li>" for i in c["items"]) + "</ul></div>"
            for c in s["columns"]
        )
        foot = f'<div class="note">{esc(s["foot"])}</div>' if s.get("foot") else ""
        return f'<div class="cards">{cols}</div>{foot}'
    raise ValueError(kind)


def cover(s: dict) -> str:
    return f"""
<section class="slide cover">
  <div class="kicker">{esc(s['kicker'])}</div>
  <h1>{esc(s['title'])}</h1>
  <div class="sub">{esc(s['subtitle'])}</div>
  <div class="bar"></div>
  <div class="meta">{esc(s['foot'])}</div>
</section>"""


def main() -> None:
    slides = DATA["slides"]
    total = len(slides)
    parts = []
    for i, s in enumerate(slides, start=1):
        parts.append(cover(s) if s["kind"] == "cover" else chrome(s, i, total))
    doc = f"""<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><title>{esc(DATA['meta']['title'])}</title>
<style>{CSS}</style></head><body>{''.join(parts)}</body></html>"""
    out = HERE / "deck.html"
    out.write_text(doc, encoding="utf-8")
    print(f"wrote {out}  slides={total}")


if __name__ == "__main__":
    main()
