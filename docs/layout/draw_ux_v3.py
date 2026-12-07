import os
from PIL import Image, ImageDraw, ImageFont

# 中文字体：默认用 Windows 的微软雅黑，可用环境变量 MSYH_FONT 覆盖
FONT_PATH = os.environ.get("MSYH_FONT", "C:/Windows/Fonts/msyh.ttc")

W, H = 1620, 1600
img = Image.new("RGB", (W, H), "#111111")
d = ImageDraw.Draw(img)

F_TITLE = ImageFont.truetype(FONT_PATH, 36)
F_SEC   = ImageFont.truetype(FONT_PATH, 24)
F_BODY  = ImageFont.truetype(FONT_PATH, 20)
F_SMALL = ImageFont.truetype(FONT_PATH, 17)
F_TINY  = ImageFont.truetype(FONT_PATH, 14)

d.text((36, 20), "GhostRun UX v3（待确认 · 不急着实现）", font=F_TITLE, fill="#FFFFFF")
d.text((36, 68), "2026-11-21 · 二级导航 / 首页概览 / 闭环画布交互 / 模拟页净化", font=F_BODY, fill="#9E9E9E")

PAD = 14

def phone(x, y, w, h, title, tcol):
    d.rounded_rectangle([x, y, x + w, y + h], radius=26, outline="#4A4A4A", width=3)
    d.text((x + 14, y - 34), title, font=F_SEC, fill=tcol)

def bar(x, w, y, title, h, fill, note="", nf="#CCCCCC"):
    d.rounded_rectangle([x + PAD, y, x + w - PAD, y + h], radius=10, fill=fill)
    d.text((x + PAD + 12, y + h // 2 - 12), title, font=F_SMALL, fill="#FFFFFF")
    if note:
        tw = d.textlength(note, font=F_TINY)
        d.text((x + w - PAD - 12 - tw, y + h // 2 - 7), note, font=F_TINY, fill=nf)
    return y + h + 9

# ========== 1. 首页 ==========
X1, Y1, W1, H1 = 60, 140, 430, 900
phone(X1, Y1, W1, H1, "首页 · 概览（学 LSPosed）", "#34C759")
y = Y1 + 14
# 大状态卡
cs0, cs1 = X1 + PAD, X1 + W1 - PAD
d.rounded_rectangle([cs0, y, cs1, y + 150], radius=14, fill="#12351F")
d.text((cs0 + 18, y + 22), "可用", font=F_TITLE, fill="#34C759")
d.text((cs0 + 18, y + 74), "环境检查 6/6 通过", font=F_SMALL, fill="#9EE5B4")
d.ellipse([cs1 - 110, y + 34, cs1 - 30, y + 114], outline="#34C759", width=6)
d.line([cs1 - 92, y + 74, cs1 - 66, y + 96], fill="#34C759", width=6)
d.line([cs1 - 66, y + 96, cs1 - 44, y + 58], fill="#34C759", width=6)
y += 162
# 信息行
rows = [
    ("root", "uid=0(root)"),
    ("LSPosed", "2.1.1-it"),
    ("作用域", "已勾选"),
    ("模拟位置权限", "已授予"),
    ("定位权限", "已授予"),
    ("前台服务", "可启动"),
]
for k, v in rows:
    d.rounded_rectangle([cs0, y, cs1, y + 58], radius=9, fill="#1B1B1B")
    d.text((cs0 + 16, y + 17), k, font=F_SMALL, fill="#EEEEEE")
    tw = d.textlength(v, font=F_SMALL)
    d.text((cs1 - 16 - tw, y + 17), v, font=F_SMALL, fill="#9E9E9E")
    y += 66
y += 10
bw = (cs1 - cs0 - 10) // 2
d.rounded_rectangle([cs0, y, cs0 + bw, y + 46], radius=10, fill="#0A84FF")
d.text((cs0 + bw // 2 - 40, y + 12), "一键修复", font=F_SMALL, fill="#FFFFFF")
d.rounded_rectangle([cs0 + bw + 10, y, cs1, y + 46], radius=10, outline="#5A5A5A", width=2)
d.text((cs0 + bw + 10 + bw // 2 - 40, y + 12), "重新检测", font=F_SMALL, fill="#8A8A8A")
# 底部导航
ny = Y1 + H1 - 78
d.rectangle([X1, ny, X1 + W1, Y1 + H1], fill="#1A1A1A")
d.line([X1, ny, X1 + W1, ny], fill="#3A3A3A", width=2)
nav = [("首页", True), ("路径", False), ("工具", False), ("设置", False)]
sw = W1 // 4
for i, (lb, act) in enumerate(nav):
    cx = X1 + sw * i + sw // 2
    col = "#4FA3FF" if act else "#6A6A6A"
    if act:
        d.rounded_rectangle([cx - 30, ny + 10, cx + 30, ny + 38], radius=14, fill="#1E3A5F")
    d.text((cx - d.textlength(lb, font=F_SMALL) // 2, ny + 14), lb, font=F_SMALL, fill=col)

# ========== 2. 路径列表（一级） ==========
X2, Y2, W2, H2 = 530, 140, 430, 560
phone(X2, Y2, W2, H2, "路径 · 一级：列表", "#4FA3FF")
y = Y2 + 14
y = bar(X2, W2, y, "路径", 42, "#1E88E5", note="＋ 新建")
items = [
    ("晨跑", "2.4 km · 闭环", True),
    ("操场跑道", "400 m · 开环", False),
    ("小区环线", "1.1 km · 闭环", False),
]
for name, meta, expanded in items:
    x0, x1 = X2 + PAD, X2 + W2 - PAD
    if expanded:
        d.rounded_rectangle([x0, y, x1, y + 46], radius=10, fill="#24405C")
    else:
        d.rounded_rectangle([x0, y, x1, y + 46], radius=10, fill="#1B1B1B")
    d.text((x0 + 14, y + 12), name, font=F_SMALL, fill="#EEEEEE")
    tw = d.textlength(meta, font=F_TINY)
    d.text((x1 - 34 - tw, y + 15), meta, font=F_TINY, fill="#9E9E9E")
    d.text((x1 - 26, y + 13), "v", font=F_SMALL, fill="#9E9E9E")
    y += 54
    if expanded:
        for act in ["路线编辑", "开始模拟", "重命名", "删除"]:
            d.rounded_rectangle([x0 + 26, y, x1 - 14, y + 38], radius=8, fill="#16222E")
            d.text((x0 + 42, y + 9), act, font=F_TINY, fill="#7FC4FF")
            y += 44
        y += 4

# ========== 3. 路线编辑（二级） ==========
X3, Y3, W3, H3 = 1000, 140, 430, 700
phone(X3, Y3, W3, H3, "路径 · 二级：路线编辑", "#4FA3FF")
y = Y3 + 14
y = bar(X3, W3, y, "<- 返回        晨跑", 40, "#1E3A5F")
# 画布
cx0, cy0, cx1, cy1 = X3 + PAD, y, X3 + W3 - PAD, y + 340
d.rounded_rectangle([cx0, cy0, cx1, cy1], radius=10, fill="#0D2137")
d.text((cx0 + 12, cy0 + 8), "画布 weight(1f)", font=F_TINY, fill="#7FC4FF")
gx = cx0 + 24
while gx < cx1 - 12:
    d.line([gx, cy0 + 70, gx, cy1 - 18], fill="#173A55", width=1)
    gx += 40
gy = cy0 + 70
while gy < cy1 - 18:
    d.line([cx0 + 24, gy, cx1 - 12, gy], fill="#173A55", width=1)
    gy += 40
pts = [(cx0 + 66, cy1 - 56), (cx0 + 120, cy1 - 170), (cx0 + 220, cy1 - 230),
       (cx0 + 306, cy1 - 140), (cx0 + 272, cy1 - 48), (cx0 + 66, cy1 - 56)]
d.line(pts, fill="#4F8CFF", width=6, joint="curve")
# 首点高亮 + 闭合按钮
f = pts[0]
d.ellipse([f[0] - 14, f[1] - 14, f[0] + 14, f[1] + 14], fill="#34C759")
d.ellipse([f[0] - 22, f[1] - 22, f[0] + 22, f[1] + 22], outline="#34C759", width=3)
d.rounded_rectangle([f[0] + 26, f[1] - 44, f[0] + 150, f[1] - 12], radius=8, fill="#0A84FF")
d.text((f[0] + 38, f[1] - 38), "闭合路线", font=F_TINY, fill="#FFFFFF")
d.text((cx0 + 12, cy1 - 30), "点首点可闭合", font=F_TINY, fill="#9EE5B4")
y = cy1 + 9
y = bar(X3, W3, y, "工具条  撤销 · 清空 · 示例跑道", 38, "#2C2C2C")
y = bar(X3, W3, y, "轨迹处理  加密 · 圆角 · 平滑", 38, "#2C2C2C", note="N -> M 点")
y = bar(X3, W3, y, "（闭环开关已删，改成画布内交互）", 34, "#242424", nf="#7A7A7A")

# ========== 4. 模拟（二级） ==========
X4, Y4, W4, H4 = 60, 1090, 430, 440
phone(X4, Y4, W4, H4, "路径 · 二级：开始模拟（纯净化）", "#FFB340")
y = Y4 + 14
y = bar(X4, W4, y, "<- 返回        晨跑", 40, "#1E3A5F")
# 状态四宫格
gx0, gy0, gx1, gy1 = X4 + PAD, y, X4 + W4 - PAD, y + 130
d.rounded_rectangle([gx0, gy0, gx1, gy1], radius=10, fill="#1B1B1B")
d.text((gx0 + 14, gy0 + 10), "运行中", font=F_SMALL, fill="#34C759")
cells = [("里程", "128.4 m"), ("步数", "214"), ("步频", "171"), ("用时", "02:14")]
cw = (gx1 - gx0) // 4
for i, (k, v) in enumerate(cells):
    cx = gx0 + cw * i
    d.text((cx + 10, gy0 + 50), v, font=F_SMALL, fill="#EEEEEE")
    d.text((cx + 10, gy0 + 82), k, font=F_TINY, fill="#9E9E9E")
y = gy1 + 9
# 参数 tab
px0, py0, px1, py1 = X4 + PAD, y, X4 + W4 - PAD, y + 150
d.rounded_rectangle([px0, py0, px1, py1], radius=10, fill="#1B1B1B")
tabs = ["速度", "步频", "步幅", "联动"]
tw = (px1 - px0 - 20) // 4
ty = py0 + 10
for i, t in enumerate(tabs):
    tx = px0 + 10 + tw * i
    if i == 0:
        d.rounded_rectangle([tx + 3, ty, tx + tw - 3, ty + 32], radius=16, fill="#1E3A5F")
    col = "#4FA3FF" if i == 0 else "#8A8A8A"
    d.text((tx + tw // 2 - d.textlength(t, font=F_SMALL) // 2, ty + 6), t, font=F_SMALL, fill=col)
sy = ty + 52
d.text((px0 + 16, sy), "速度", font=F_SMALL, fill="#C8C8C8")
d.text((px1 - 120, sy), "2.80 m/s", font=F_SMALL, fill="#9E9E9E")
sly = sy + 40
d.line([px0 + 20, sly, px1 - 20, sly], fill="#3A3A3A", width=10)
kx = px0 + 20 + int((px1 - px0 - 40) * 0.55)
d.line([px0 + 20, sly, kx, sly], fill="#4FA3FF", width=10)
d.ellipse([kx - 13, sly - 13, kx + 13, sly + 13], fill="#4FA3FF")
d.text((px0 + 20, sly + 24), "10.1 km/h", font=F_TINY, fill="#9E9E9E")
y = py1 + 9
bx0, bx1 = X4 + PAD, X4 + W4 - PAD
bw = (bx1 - bx0 - 10) // 2
d.rounded_rectangle([bx0, y, bx0 + bw, y + 46], radius=10, fill="#0A84FF")
d.text((bx0 + bw // 2 - 40, y + 12), "启动模拟", font=F_SMALL, fill="#FFFFFF")
d.rounded_rectangle([bx0 + bw + 10, y, bx1, y + 46], radius=10, outline="#5A5A5A", width=2)
d.text((bx0 + bw + 10 + bw // 2 - 20, y + 12), "停止", font=F_SMALL, fill="#8A8A8A")

# ========== 5. 右侧说明 ==========
SX = 1480
d.text((SX, 110), "本版变更", font=F_SEC, fill="#FFFFFF")
notes = [
    "1. 路径页变两级：",
    "   列表 -> 二级菜单（编辑/模拟）。",
    "",
    "2. 去掉顶栏，二级页只留",
    "   「<- 返回 + 路径名」窄条。",
    "",
    "3. 闭环改成画布内交互：",
    "   点首点弹「闭合路线」按钮。",
    "   删掉闭环开关和圈数参数。",
    "",
    "4. 模拟页净化：删点位列表，",
    "   只留状态 + 参数 tab + 启停。",
    "",
    "5. 参数 tab：速度/步频/步幅/联动，",
    "   联动本轮占位。",
    "",
    "6. 首页学 LSPosed：大状态卡",
    "   + 信息行 + 两个按钮。",
    "",
    "7. root 检测改路径无关四法。",
    "",
    "8. LSPosed 走 API 102 请求作用域。",
    "",
    "9. 真实跑步联动：下一步调研。",
]
ny = 150
for line in notes:
    d.text((SX, ny), line, font=F_BODY, fill="#C8C8C8")
    ny += 30

img.save("docs/layout/ux-v3.png")
print("saved", img.size)