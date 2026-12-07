import os
from PIL import Image, ImageDraw, ImageFont

# 中文字体：默认用 Windows 的微软雅黑，可用环境变量 MSYH_FONT 覆盖
FONT_PATH = os.environ.get("MSYH_FONT", "C:/Windows/Fonts/msyh.ttc")

W, H = 1560, 1620
img = Image.new("RGB", (W, H), "#111111")
d = ImageDraw.Draw(img)

F_TITLE = ImageFont.truetype(FONT_PATH, 38)
F_SEC   = ImageFont.truetype(FONT_PATH, 26)
F_BODY  = ImageFont.truetype(FONT_PATH, 21)
F_SMALL = ImageFont.truetype(FONT_PATH, 18)
F_TINY  = ImageFont.truetype(FONT_PATH, 15)

d.text((40, 24), "GhostRun UX v2（待确认）", font=F_TITLE, fill="#FFFFFF")
d.text((40, 76), "2026-11-21 · 三条反馈：模拟并入路径 / 新增主页自检 / 参数拆 4 tab", font=F_BODY, fill="#9E9E9E")

PAD = 16

# ============ 左：路径页 ============
LX, LY, LW, LH = 70, 150, 500, 1400
d.rounded_rectangle([LX, LY, LX + LW, LY + LH], radius=30, outline="#4A4A4A", width=4)
d.text((LX + 20, LY - 42), "路径页（核心）", font=F_SEC, fill="#4FA3FF")

y = LY + 14

def bar(title, h, fill, note="", nf="#CCCCCC"):
    global y
    x0, x1 = LX + PAD, LX + LW - PAD
    d.rounded_rectangle([x0, y, x1, y + h], radius=12, fill=fill)
    d.text((x0 + 14, y + h // 2 - 13), title, font=F_SMALL, fill="#FFFFFF")
    if note:
        tw = d.textlength(note, font=F_TINY)
        d.text((x1 - 14 - tw, y + h // 2 - 8), note, font=F_TINY, fill=nf)
    y += h + 11

bar("TopAppBar · GhostRun", 44, "#1E88E5", note="⋮")

cx0, cy0, cx1, cy1 = LX + PAD, y, LX + LW - PAD, y + 330
d.rounded_rectangle([cx0, cy0, cx1, cy1], radius=12, fill="#0D2137")
d.text((cx0 + 14, cy0 + 10), "画布 weight(1f)", font=F_SMALL, fill="#7FC4FF")
d.text((cx0 + 14, cy0 + 40), "RouteCanvas · WGS-84", font=F_TINY, fill="#9CC8EC")
gx = cx0 + 26
while gx < cx1 - 14:
    d.line([gx, cy0 + 76, gx, cy1 - 20], fill="#173A55", width=1)
    gx += 42
gy = cy0 + 76
while gy < cy1 - 20:
    d.line([cx0 + 26, gy, cx1 - 14, gy], fill="#173A55", width=1)
    gy += 42
pts = [(cx0 + 70, cy1 - 60), (cx0 + 126, cy1 - 180), (cx0 + 230, cy1 - 240),
       (cx0 + 320, cy1 - 150), (cx0 + 284, cy1 - 52), (cx0 + 70, cy1 - 60)]
d.line(pts, fill="#4F8CFF", width=6, joint="curve")
d.ellipse([pts[0][0] - 10, pts[0][1] - 10, pts[0][0] + 10, pts[0][1] + 10], fill="#34C759")
d.text((pts[0][0] + 15, pts[0][1] - 9), "起", font=F_TINY, fill="#34C759")
sel = (cx0 + 320, cy1 - 150)
d.ellipse([sel[0] - 14, sel[1] - 14, sel[0] + 14, sel[1] + 14], outline="#FFFFFF", width=4)
d.ellipse([sel[0] - 7, sel[1] - 7, sel[0] + 7, sel[1] + 7], fill="#0A84FF")
d.text((sel[0] + 19, sel[1] - 9), "选中点", font=F_TINY, fill="#FFFFFF")
lp = (cx0 + 230, cy1 - 240)
d.ellipse([lp[0] - 16, lp[1] - 16, lp[0] + 16, lp[1] + 16], outline="#FFD60A", width=3)
d.ellipse([lp[0] - 7, lp[1] - 7, lp[0] + 7, lp[1] + 7], fill="#FFD60A")
d.text((lp[0] + 22, lp[1] - 9), "注入位置", font=F_TINY, fill="#FFD60A")
fx, fy = cx1 - 58, cy1 - 58
d.ellipse([fx, fy, fx + 46, fy + 46], fill="#0A84FF")
d.text((fx + 17, fy + 11), "+", font=F_SEC, fill="#FFFFFF")
y = cy1 + 11

bar("工具条  撤销 · 清空 · 示例跑道 · 闭环", 40, "#2C2C2C")

lx0, ly0, lx1, ly1 = LX + PAD, y, LX + LW - PAD, y + 140
d.rounded_rectangle([lx0, ly0, lx1, ly1], radius=12, fill="#1B1B1B")
d.text((lx0 + 14, ly0 + 8), "点位列表（verticalScroll）", font=F_SMALL, fill="#EEEEEE")
rowy = ly0 + 40
for i in range(3):
    if i == 1:
        d.rounded_rectangle([lx0 + 8, rowy - 4, lx1 - 8, rowy + 26], radius=7, fill="#24405C")
    col = "#4FA3FF" if i == 1 else "#C8C8C8"
    d.text((lx0 + 18, rowy), "#%d  39.908712, 116.397501" % i, font=F_TINY, fill=col)
    d.text((lx1 - 44, rowy), "删", font=F_TINY, fill="#FF6B6B")
    rowy += 30
y = ly1 + 11

bar("轨迹处理  加密 · 圆角 · 平滑 · 简化", 40, "#2C2C2C", note="N → M 点")

px0, py0, px1, py1 = LX + PAD, y, LX + LW - PAD, y + 250
d.rounded_rectangle([px0, py0, px1, py1], radius=12, fill="#1B1B1B")
d.text((px0 + 14, py0 + 8), "模拟参数", font=F_SMALL, fill="#EEEEEE")
tabs = ["路线", "速度", "步频", "步幅"]
tw = (px1 - px0 - 28) // 4
ty = py0 + 38
for i, t in enumerate(tabs):
    tx = px0 + 14 + tw * i
    if i == 1:
        d.rounded_rectangle([tx + 4, ty, tx + tw - 4, ty + 34], radius=17, fill="#1E3A5F")
    col = "#4FA3FF" if i == 1 else "#8A8A8A"
    d.text((tx + tw // 2 - d.textlength(t, font=F_SMALL) // 2, ty + 7), t, font=F_SMALL, fill=col)
sy = ty + 62
d.text((px0 + 18, sy), "速度", font=F_SMALL, fill="#C8C8C8")
d.text((px1 - 130, sy), "2.80 m/s", font=F_SMALL, fill="#9E9E9E")
sly = sy + 44
d.line([px0 + 24, sly, px1 - 24, sly], fill="#3A3A3A", width=10)
kx = px0 + 24 + int((px1 - px0 - 48) * 0.55)
d.line([px0 + 24, sly, kx, sly], fill="#4FA3FF", width=10)
d.ellipse([kx - 14, sly - 14, kx + 14, sly + 14], fill="#4FA3FF")
d.text((px0 + 24, sly + 26), "10.1 km/h   ·   推导速度 2.44 m/s", font=F_TINY, fill="#9E9E9E")
y = py1 + 11

bx0, bx1 = LX + PAD, LX + LW - PAD
bw = (bx1 - bx0 - 12) // 2
d.rounded_rectangle([bx0, y, bx0 + bw, y + 48], radius=11, fill="#0A84FF")
d.text((bx0 + bw // 2 - 42, y + 12), "启动模拟", font=F_SMALL, fill="#FFFFFF")
d.rounded_rectangle([bx0 + bw + 12, y, bx1, y + 48], radius=11, outline="#5A5A5A", width=2)
d.text((bx0 + bw + 12 + bw // 2 - 20, y + 12), "停止", font=F_SMALL, fill="#8A8A8A")
y += 48 + 11

bar("运行中 · 里程 128.4m · 步数 214 · 圈 1", 38, "#12351F")

ny0 = LY + LH - 86
d.rectangle([LX, ny0, LX + LW, LY + LH], fill="#1A1A1A")
d.line([LX, ny0, LX + LW, ny0], fill="#3A3A3A", width=2)
nav = [("主页", "自检", True), ("路径", "核心", True), ("工具", "预留", False), ("设置", "预留", False)]
sw = LW // 4
for i, (lb, sb, active) in enumerate(nav):
    cx = LX + sw * i + sw // 2
    col = "#4FA3FF" if active else "#6A6A6A"
    if i == 1:
        d.rounded_rectangle([cx - 32, ny0 + 10, cx + 32, ny0 + 40], radius=15, fill="#1E3A5F")
    d.text((cx - d.textlength(lb, font=F_SMALL) // 2, ny0 + 15), lb, font=F_SMALL, fill=col)
    d.text((cx - d.textlength(sb, font=F_TINY) // 2, ny0 + 52), sb, font=F_TINY, fill="#5F5F5F")

# ============ 中：主页 ============
MX, MY, MW, MH = 610, 150, 500, 800
d.rounded_rectangle([MX, MY, MX + MW, MY + MH], radius=30, outline="#4A4A4A", width=4)
d.text((MX + 20, MY - 42), "主页（新增）· 环境自检", font=F_SEC, fill="#34C759")

py = MY + 14
d.rounded_rectangle([MX + PAD, py, MX + MW - PAD, py + 44], radius=12, fill="#1E88E5")
d.text((MX + PAD + 14, py + 11), "GhostRun 环境自检", font=F_SMALL, fill="#FFFFFF")
d.text((MX + MW - PAD - 40, py + 11), "R", font=F_SMALL, fill="#FFFFFF")
py += 55

checks = [
    ("OK", "#34C759", "root 已获取", "su -c id → uid=0(root)"),
    ("OK", "#34C759", "LSPosed 已激活", "版本 1.9.2"),
    ("!", "#FFCC00", "GhostRun 不在 LSPosed 作用域", "→ 点这里去 LSPosed 勾选"),
    ("OK", "#34C759", "模拟位置权限已授予", ""),
    ("OK", "#34C759", "定位权限已授予", ""),
    ("OK", "#34C759", "前台服务可启动", ""),
]
for mark, col, title, sub in checks:
    d.rounded_rectangle([MX + PAD, py, MX + MW - PAD, py + 74], radius=10, fill="#1B1B1B")
    d.text((MX + PAD + 14, py + 22), mark, font=F_SMALL, fill=col)
    d.text((MX + PAD + 56, py + 10), title, font=F_SMALL, fill="#EEEEEE")
    if sub:
        d.text((MX + PAD + 56, py + 40), sub, font=F_TINY, fill="#9E9E9E")
    py += 84

py += 6
bw2 = (MW - 2 * PAD - 12) // 2
d.rounded_rectangle([MX + PAD, py, MX + PAD + bw2, py + 48], radius=11, fill="#0A84FF")
d.text((MX + PAD + bw2 // 2 - 44, py + 12), "一键修复", font=F_SMALL, fill="#FFFFFF")
d.rounded_rectangle([MX + PAD + bw2 + 12, py, MX + MW - PAD, py + 48], radius=11, outline="#5A5A5A", width=2)
d.text((MX + PAD + bw2 + 12 + bw2 // 2 - 44, py + 12), "重新检测", font=F_SMALL, fill="#8A8A8A")

# ============ 右：说明 ============
SX = 1170
d.text((SX, MY - 42), "本版变更", font=F_SEC, fill="#FFFFFF")
notes = [
    "1. 模拟不再单独占页签，",
    "   并入路径页的「模拟参数」区。",
    "",
    "2. 新增「主页」做环境自检：",
    "   root / LSPosed 激活 /",
    "   LSPosed 作用域勾选 /",
    "   模拟位置权限 / 定位权限 /",
    "   前台服务。",
    "",
    "3. 参数拆 4 个 tab，",
    "   单个滑条拿整行宽度 + 56dp，",
    "   手指精度够用。",
    "",
    "4. 每行自检都能点，",
    "   点了直接跳设置页/LSPosed。",
    "",
    "5. 切 tab 不丢值：",
    "   4 个 tab 共用同一份",
    "   SimulationConfig。",
    "",
    "6. 全链路 WGS-84 不变。",
]
ny = MY
for line in notes:
    d.text((SX, ny), line, font=F_BODY, fill="#C8C8C8")
    ny += 32

img.save("docs/layout/ux-v2.png")
print("saved", img.size)