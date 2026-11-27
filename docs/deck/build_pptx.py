"""用 python-pptx 把 slides.json 生成 16:9 的 .pptx（可编辑版）。

与 build_deck.py 同一份数据：PDF 是排版版，PPT 是能改的版本。
"""

from __future__ import annotations

import json
import pathlib
import struct

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.util import Inches, Pt, Emu
from pptx.oxml.ns import qn

HERE = pathlib.Path(__file__).resolve().parent
DIAG = HERE.parent / "diagrams"
DATA = json.loads((HERE / "slides.json").read_text(encoding="utf-8"))
T = DATA["meta"]["theme"]

INK = RGBColor.from_string(T["ink"].lstrip("#"))
NAVY = RGBColor.from_string(T["navy"].lstrip("#"))
MINT = RGBColor.from_string(T["mint"].lstrip("#"))
GREY = RGBColor.from_string(T["grey"].lstrip("#"))
LINE = RGBColor.from_string(T["line"].lstrip("#"))
WASH = RGBColor.from_string(T["wash"].lstrip("#"))
WHITE = RGBColor.from_string("FFFFFF")

FONT = "微软雅黑"
W, H = 13.333, 7.5
MARGIN = 0.75


def png_size(path: pathlib.Path) -> tuple[int, int]:
    head = path.read_bytes()[:33]
    return struct.unpack(">II", head[16:24])


def set_ea(run) -> None:
    """python-pptx 只写 latin typeface，中文要额外写 east-asian 字体，否则回退宋体。"""
    rpr = run._r.get_or_add_rPr()
    ea = rpr.find(qn("a:ea"))
    if ea is None:
        ea = rpr.makeelement(qn("a:ea"), {})
        rpr.append(ea)
    ea.set("typeface", FONT)


def text_box(slide, x, y, w, h, align=PP_ALIGN.LEFT):
    box = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = box.text_frame
    tf.word_wrap = True
    tf.margin_left = 0
    tf.margin_right = 0
    tf.margin_top = 0
    tf.margin_bottom = 0
    tf.vertical_anchor = MSO_ANCHOR.TOP
    tf.paragraphs[0].alignment = align
    return box


def write(tf, text, size, color, bold=False, space_after=0, line=None, first=False, align=None):
    p = tf.paragraphs[0] if first else tf.add_paragraph()
    if align is not None:
        p.alignment = align
    p.space_after = Pt(space_after)
    if line:
        p.line_spacing = line
    r = p.add_run()
    r.text = text
    r.font.size = Pt(size)
    r.font.bold = bold
    r.font.color.rgb = color
    r.font.name = FONT
    set_ea(r)
    return p


def set_bullet(p, char="■", size_pct=62, mar=0.2):
    """用真正的项目符号（buChar）而不是拼字符，缩进和换行才对。"""
    pPr = p._p.get_or_add_pPr()
    pPr.set("marL", str(int(Inches(mar))))
    pPr.set("indent", str(-int(Inches(mar))))
    buClr = pPr.makeelement(qn("a:buClr"), {})
    clr = pPr.makeelement(qn("a:srgbClr"), {"val": T["mint"].lstrip("#")})
    buClr.append(clr)
    pPr.append(buClr)
    buSz = pPr.makeelement(qn("a:buSzPct"), {"val": str(size_pct * 1000)})
    pPr.append(buSz)
    buFont = pPr.makeelement(qn("a:buFont"), {"typeface": "Arial"})
    pPr.append(buFont)
    buChar = pPr.makeelement(qn("a:buChar"), {"char": char})
    pPr.append(buChar)


def bullet_list(slide, x, y, w, items, size=14, gap=6, bullet_color=MINT, color=None):
    box = text_box(slide, x, y, w, 0.4)
    tf = box.text_frame
    for i, item in enumerate(items):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.space_after = Pt(gap)
        p.line_spacing = 1.25
        set_bullet(p)
        r = p.add_run()
        r.text = item
        r.font.size = Pt(size)
        r.font.color.rgb = color or INK
        r.font.name = FONT
        set_ea(r)
    return box


def rect(slide, x, y, w, h, fill, line=None, shape=MSO_SHAPE.RECTANGLE, radius=None):
    s = slide.shapes.add_shape(shape, Inches(x), Inches(y), Inches(w), Inches(h))
    s.shadow.inherit = False
    if fill is None:
        s.fill.background()
    else:
        s.fill.solid()
        s.fill.fore_color.rgb = fill
    if line is None:
        s.line.fill.background()
    else:
        s.line.color.rgb = line
        s.line.width = Pt(0.75)
    if radius is not None and shape == MSO_SHAPE.ROUNDED_RECTANGLE:
        s.adjustments[0] = radius
    s.text_frame.word_wrap = True
    return s


def note_bar(slide, text, y):
    rect(slide, MARGIN, y, W - 2 * MARGIN, 0.46, WASH)
    rect(slide, MARGIN, y, 0.05, 0.46, NAVY)
    tb = text_box(slide, MARGIN + 0.18, y + 0.09, W - 2 * MARGIN - 0.32, 0.3)
    write(tb.text_frame, text, 10.5, GREY, first=True)


def header(slide, s, page, total):
    tb = text_box(slide, MARGIN, 0.42, 8.0, 0.3)
    write(tb.text_frame, "双人 TODO · 业务全景", 9.5, MINT, bold=True, first=True)
    tb2 = text_box(slide, MARGIN, 0.68, 11.0, 0.6)
    write(tb2.text_frame, s["title"], 24, INK, bold=True, first=True)
    rect(slide, MARGIN, 1.33, 0.55, 0.06, MINT)
    if s.get("badge"):
        width = 0.19 * len(s["badge"]) + 0.32
        b = rect(slide, W - MARGIN - width, 0.44, width, 0.32, RGBColor.from_string("E4F6F2"),
                 RGBColor.from_string("9FDCD2"), MSO_SHAPE.ROUNDED_RECTANGLE, 0.5)
        b.text_frame.margin_left = 0
        b.text_frame.margin_right = 0
        b.text_frame.vertical_anchor = MSO_ANCHOR.MIDDLE
        p = b.text_frame.paragraphs[0]
        p.alignment = PP_ALIGN.CENTER
        r = p.add_run()
        r.text = s["badge"]
        r.font.size = Pt(9.5)
        r.font.bold = True
        r.font.color.rgb = RGBColor.from_string("0F6B60")
        r.font.name = FONT
        set_ea(r)
    foot(slide, page, total)


def foot(slide, page, total):
    tb = text_box(slide, MARGIN, 7.06, 9.0, 0.25)
    write(tb.text_frame, DATA["meta"]["source"], 8.5, RGBColor.from_string("93A0AF"), first=True)
    tb2 = text_box(slide, W - MARGIN - 1.2, 7.06, 1.2, 0.25, align=PP_ALIGN.RIGHT)
    write(tb2.text_frame, f"{page} / {total}", 8.5, RGBColor.from_string("93A0AF"), first=True)


def cover(slide, s):
    rect(slide, 0, 0, W, H, NAVY)
    tb = text_box(slide, 0.9, 1.5, 10.0, 0.3)
    write(tb.text_frame, s["kicker"], 11, RGBColor.from_string("8FD9CD"), bold=True, first=True)
    tb2 = text_box(slide, 0.9, 1.9, 11.0, 1.4)
    write(tb2.text_frame, s["title"], 54, WHITE, bold=True, first=True)
    tb3 = text_box(slide, 0.9, 3.25, 11.0, 0.8)
    write(tb3.text_frame, s["subtitle"], 26, RGBColor.from_string("D7E4F3"), first=True)
    rect(slide, 0.9, 4.15, 0.9, 0.07, MINT)
    tb4 = text_box(slide, 0.9, 4.5, 10.0, 0.4)
    write(tb4.text_frame, s["foot"], 11, RGBColor.from_string("A9BDD6"), first=True)


def slide_bullets(slide, s):
    body_y = 1.62
    if s.get("lead"):
        tb = text_box(slide, MARGIN, body_y, W - 2 * MARGIN, 0.5)
        write(tb.text_frame, s["lead"], 15, GREY, first=True)
        body_y += 0.62
    bullet_list(slide, MARGIN, body_y, W - 2 * MARGIN, s["bullets"], size=15, gap=9)
    if s.get("note"):
        note_bar(slide, s["note"], 6.3)


def slide_cards(slide, s):
    y = 1.6
    if s.get("lead"):
        tb = text_box(slide, MARGIN, y, W - 2 * MARGIN, 0.5)
        write(tb.text_frame, s["lead"], 15, GREY, first=True)
        y += 0.6
    cards = s["cards"]
    gap = 0.28
    cw = (W - 2 * MARGIN - gap * (len(cards) - 1)) / len(cards)
    for i, c in enumerate(cards):
        x = MARGIN + i * (cw + gap)
        rect(slide, x, y, cw, 1.85, WASH, LINE, MSO_SHAPE.ROUNDED_RECTANGLE, 0.06)
        tb = text_box(slide, x + 0.22, y + 0.18, cw - 0.44, 0.4)
        write(tb.text_frame, c["head"], 15, NAVY, bold=True, first=True)
        tb2 = text_box(slide, x + 0.22, y + 0.62, cw - 0.44, 1.1)
        write(tb2.text_frame, c["body"], 11.5, GREY, first=True, line=1.35)
    if s.get("note"):
        note_bar(slide, s["note"], 6.3)


def slide_table(slide, s):
    rows, cols = len(s["rows"]) + 1, len(s["head"])
    tbl_w = W - 2 * MARGIN
    shape = slide.shapes.add_table(rows, cols, Inches(MARGIN), Inches(1.68), Inches(tbl_w), Inches(0.4 * rows))
    table = shape.table
    weights = [0.16, 0.56, 0.28]
    for i, wt in enumerate(weights):
        table.columns[i].width = Emu(int(Inches(tbl_w) * wt))
    table.rows[0].height = Inches(0.38)
    for r in range(1, rows):
        table.rows[r].height = Inches(0.44)
    table.first_row = False
    table.horz_banding = False

    def fill_cell(cell, text, size, color, bold=False, bg=None):
        cell.margin_left = Inches(0.1)
        cell.margin_right = Inches(0.08)
        cell.margin_top = Inches(0.04)
        cell.margin_bottom = Inches(0.04)
        cell.vertical_anchor = MSO_ANCHOR.MIDDLE
        if bg is not None:
            cell.fill.solid()
            cell.fill.fore_color.rgb = bg
        tf = cell.text_frame
        tf.word_wrap = True
        p = tf.paragraphs[0]
        r = p.add_run()
        r.text = text
        r.font.size = Pt(size)
        r.font.bold = bold
        r.font.color.rgb = color
        r.font.name = FONT
        set_ea(r)

    for c, text in enumerate(s["head"]):
        fill_cell(table.cell(0, c), text, 10.5, GREY, bold=True, bg=WASH)
    for r, row in enumerate(s["rows"], start=1):
        for c, text in enumerate(row):
            fill_cell(table.cell(r, c), text, 12, NAVY if c == 0 else INK, bold=(c == 0),
                      bg=WHITE if r % 2 else RGBColor.from_string("FAFBFD"))
    if s.get("note"):
        note_bar(slide, s["note"], 6.35)


def slide_stack(slide, s):
    img = DIAG / s["image"]
    wpx, hpx = png_size(img)
    aspect = wpx / hpx
    max_w, max_h = W - 2 * MARGIN, 2.95
    ih = min(max_h, max_w / aspect)
    iw = ih * aspect
    slide.shapes.add_picture(str(img), Inches((W - iw) / 2), Inches(1.55), Inches(iw), Inches(ih))

    items = s["bullets"]
    half = (len(items) + 1) // 2
    col_w = (W - 2 * MARGIN - 0.3) / 2
    top = 1.55 + ih + 0.16
    bullet_list(slide, MARGIN, top, col_w, items[:half], size=12.5, gap=6)
    bullet_list(slide, MARGIN + col_w + 0.3, top, col_w, items[half:], size=12.5, gap=6)
    if s.get("note"):
        note_bar(slide, s["note"], 6.42)


def slide_split(slide, s):
    img = DIAG / s["image"]
    wpx, hpx = png_size(img)
    aspect = wpx / hpx
    iw = 7.1
    ih = min(4.9, iw / aspect)
    slide.shapes.add_picture(str(img), Inches(W - MARGIN - iw), Inches(1.62), Inches(iw), Inches(ih))
    bullet_list(slide, MARGIN, 1.68, W - 2 * MARGIN - iw - 0.3, s["bullets"], size=12.5, gap=10)


def slide_roadmap(slide, s):
    y = 1.9
    gap = 0.22
    cw = (W - 2 * MARGIN - gap * 3) / 4
    colors = [MINT, NAVY, RGBColor.from_string("7FA6D9"), RGBColor.from_string("C6D3E3")]
    for i, ph in enumerate(s["phases"]):
        x = MARGIN + i * (cw + gap)
        rect(slide, x, y, cw, 0.07, colors[i])
        tb = text_box(slide, x, y + 0.22, cw, 0.35)
        write(tb.text_frame, ph["head"], 15, INK, bold=True, first=True)
        bullet_list(slide, x, y + 0.72, cw, ph["items"], size=11.5, gap=7)


def slide_columns(slide, s):
    y = 1.68
    gap = 0.28
    cw = (W - 2 * MARGIN - gap * 2) / 3
    for i, c in enumerate(s["columns"]):
        x = MARGIN + i * (cw + gap)
        rect(slide, x, y, cw, 2.35, WASH, LINE, MSO_SHAPE.ROUNDED_RECTANGLE, 0.05)
        tb = text_box(slide, x + 0.22, y + 0.18, cw - 0.44, 0.4)
        write(tb.text_frame, c["head"], 14, NAVY, bold=True, first=True)
        bullet_list(slide, x + 0.22, y + 0.68, cw - 0.44, c["items"], size=11.5, gap=8)
    if s.get("foot"):
        note_bar(slide, s["foot"], 6.35)


RENDER = {
    "cover": cover,
    "bullets": slide_bullets,
    "cards": slide_cards,
    "table": slide_table,
    "stack": slide_stack,
    "image": slide_split,
    "roadmap": slide_roadmap,
    "columns": slide_columns,
}


def main() -> None:
    prs = Presentation()
    prs.slide_width = Inches(W)
    prs.slide_height = Inches(H)
    blank = prs.slide_layouts[6]
    slides = DATA["slides"]
    for i, s in enumerate(slides, start=1):
        slide = prs.slides.add_slide(blank)
        RENDER[s["kind"]](slide, s)
        if s["kind"] != "cover":
            header(slide, s, i, len(slides))
        else:
            foot(slide, i, len(slides)) if False else None
    out = HERE / "双人Todo-业务全景.pptx"
    prs.save(out)
    print(f"wrote {out}  slides={len(slides)}")


if __name__ == "__main__":
    main()
