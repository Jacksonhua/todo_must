# AI 生图提示词（只用于封面 / 概念图）

> 业务流程图**不要**用 AI 生图：所有图像模型画中文标注都会糊成乱码，
> 交付物里等于废图。流程图一律用 `*.mmd` 渲染。这里只放装饰性视觉。

配色统一：深靛蓝 `#2F4B7C`、薄荷绿 `#3FB8A6`、米白 `#F5F8FC`。
风格统一：极简编辑插画 / 几何构成，无文字，无渐变噪点。

## 1. 封面（16:9）

```
Minimal editorial illustration, 16:9, deep navy background #2F4B7C.
Two abstract human figures facing each other, connected by a single glowing mint
line #3FB8A6 that forms a chain of three small square links. One figure holds the
chain taut, the other holds the other end. Flat vector style, subtle grain,
generous negative space on the left for a title, no text, no letters, no logos.
```

负面词：`text, letters, watermark, logo, extra limbs, photorealistic, clutter`

## 2. 「一条不能断的链」概念图（1:1）

```
Minimal flat vector illustration, square. A continuous mint #3FB8A6 chain of daily
square links rising like a small staircase; one link near the top is missing, and
the chain visibly stops there instead of continuing. Deep navy #2F4B7C background,
soft cream highlights, no text, no numbers, no people, geometric, calm.
```

## 3. 「两个人互相监督」（1:1）

```
Two minimal geometric characters standing on opposite sides of a thin vertical
dashed line, each holding one end of the same mint rope. Deep navy and cream
palette with mint accents, flat editorial style, no faces, no text, balanced
composition, lots of white space.
```

## 4. 「断卡之后重新开始」（1:1）

```
Minimal flat illustration, square: a broken chain on the left fading into grey,
and a fresh new chain on the right in bright mint #3FB8A6, slightly offset like a
new generation. Navy background, subtle paper texture, no text, no arrows, no
letters, calm and hopeful tone.
```

## 使用建议

- 只放在封面和章节页；**不要**贴在流程页
- 生成后统一压到 `#2F4B7C` 背景，避免和幻灯片的米白底色打架
- 需要透明背景时让模型输出纯色背景，再用工具抠掉
