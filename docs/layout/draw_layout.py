import os
from PIL import Image, ImageDraw, ImageFont

# 中文字体：默认用 Windows 的微软雅黑，可用环境变量 MSYH_FONT 覆盖
FONT_PATH = os.environ.get("MSYH_FONT", "C:/Windows/Fonts/msyh.ttc")

W, H = 1150, 1640
img = Image.new("RGB", (W, H), "#111111")
d = ImageDraw.Draw(img)

F_TITLE = ImageFont.truetype(FONT_PATH, 40)
F_SEC   = ImageFont.truetype(FONT_PATH, 30)
F_BODY  = ImageFont.truetype(FONT_PATH, 23)
F_SMALL = ImageFont.truetype(FONT_PATH, 19)
F_TINY  = ImageFont.truetype(FONT_PATH, 15)

d.text((40, 26), "GhostRun  App 整体布局（M3E / minSdk 31）", font=F_TITLE, fill="#FFFFFF")
d.text((40, 82), "2026-11-21 · 虚线框 = 预留入口（本轮不做内容）", font=F_BODY, fill="#9E9E9E")

PX, PY, PW, PH = 80, 150, 520, 1250
d.rounded_rectangle([PX, PY, PX + PW, PY + PH], radius=34, outline="#4A4A4A", width=4)

PAD = 18
y = PY + 14

def bar(title, h, fill, note="", note_fill="#CCCCCC"):
    global y
    x0, x1 = PX + PAD, PX + PW - PAD
    d.rounded_rectangle([x0, y, x1, y + h], radius=14, fill=fill)
    d.text((x0 + 16, y + h // 2 - 14), title, font=F_SMALL, fill="#FFFFFF")
    if note:
        tw = d.textlength(note, font=F_TINY)
        d.text((x1 - 16 - tw, y + h // 2 - 8), note, font=F_TINY, fill=note_fill)
    y += h + 12

bar("TopAppBar · GhostRun", 48, "#1E88E5", note="标题 + 更多")

cx0, cy0, cx1, cy1 = PX + PAD, y, PX + PW - PAD, y + 400
d.rounded_rectangle([cx0, cy0, cx1, cy1], radius=14, fill="#0D2137")
d.text((cx0 + 16, cy0 + 12), "画布 weight(1f) · 占满剩余空间", font=F_SMALL, fill="#7FC4FF")
d.text((cx0 + 16, cy0 + 44), "RouteCanvas · WGS-84 → 米制平面投影", font=F_TINY, fill="#9CC8EC")
gx = cx0 + 30
while gx < cx1 - 16:
    d.line([gx, cy0 + 86, gx, cy1 - 24], fill="#173A55", width=1)
    gx += 44
gy = cy0 + 86
while gy < cy1 - 24:
    d.line([cx0 + 30, gy, cx1 - 16, gy], fill="#173A55", width=1)
    gy += 44
pts = [(cx0 + 80, cy1 - 70), (cx0 + 140, cy1 - 210), (cx0 + 250, cy1 - 270),
       (cx0 + 350, cy1 - 170), (cx0 + 310, cy1 - 60), (cx0 + 80, cy1 - 70)]
d.line(pts, fill="#4F8CFF", width=6, joint="curve")
d.ellipse([pts[0][0] - 11, pts[0][1] - 11, pts[0][0] + 11, pts[0][1] + 11], fill="#34C759")
d.text((pts[0][0] + 16, pts[0][1] - 10), "起", font=F_SMALL, fill="#34C759")
sel = (cx0 + 350, cy1 - 170)
d.ellipse([sel[0] - 15, sel[1] - 15, sel[0] + 15, sel[1] + 15], outline="#FFFFFF", width=4)
d.ellipse([sel[0] - 8, sel[1] - 8, sel[0] + 8, sel[1] + 8], fill="#0A84FF")
d.text((sel[0] + 20, sel[1] - 10), "选中点", font=F_SMALL, fill="#FFFFFF")
lp = (cx0 + 250, cy1 - 270)
d.ellipse([lp[0] - 18, lp[1] - 18, lp[0] + 18, lp[1] + 18], outline="#FFD60A", width=3)
d.ellipse([lp[0] - 8, lp[1] - 8, lp[0] + 8, lp[1] + 8], fill="#FFD60A")
d.text((lp[0] + 24, lp[1] - 10), "注入位置", font=F_SMALL, fill="#FFD60A")
fx, fy = cx1 - 64, cy1 - 64
d.ellipse([fx, fy, fx + 50, fy + 50], fill="#0A84FF")
d.text((fx + 19, fy + 12), "+", font=F_SEC, fill="#FFFFFF")
y = cy1 + 12

bar("工具条  撤销 · 清空 · 示例跑道 · 闭环", 44, "#2C2C2C")

lx0, ly0, lx1, ly1 = PX + PAD, y, PX + PW - PAD, y + 176
d.rounded_rectangle([lx0, ly0, lx1, ly1], radius=14, fill="#1B1B1B")
d.text((lx0 + 16, ly0 + 10), "点位列表（verticalScroll）", font=F_SMALL, fill="#EEEEEE")
rowy = ly0 + 46
for i in range(4):
    if i == 1:
        d.rounded_rectangle([lx0 + 10, rowy - 4, lx1 - 10, rowy + 28], radius=8, fill="#24405C")
    col = "#4FA3FF" if i == 1 else "#C8C8C8"
    d.text((lx0 + 20, rowy), "#%d  39.908712, 116.397501" % i, font=F_TINY, fill=col)
    d.text((lx1 - 48, rowy), "删", font=F_TINY, fill="#FF6B6B")
    rowy += 32
y = ly1 + 12

bar("轨迹处理  加密 · 圆角 · 平滑 · 简化", 44, "#2C2C2C", note="N → M 点")

px0, py0, px1, py1 = PX + PAD, y, PX + PW - PAD, y + 214
d.rounded_rectangle([px0, py0, px1, py1], radius=14, fill="#1B1B1B")
d.text((px0 + 16, py0 + 10), "模拟参数（四个滑条）", font=F_SMALL, fill="#EEEEEE")
sy = py0 + 48
for label, val in [("速度", "2.80 m/s"), ("步频", "172 步/分"), ("步幅", "0.85 m"), ("圈数", "3")]:
    d.text((px0 + 20, sy), label, font=F_TINY, fill="#C8C8C8")
    d.text((px1 - 120, sy), val, font=F_TINY, fill="#9E9E9E")
    d.line([px0 + 76, sy + 12, px1 - 140, sy + 12], fill="#3A3A3A", width=6)
    d.ellipse([px0 + 130, sy + 5, px0 + 144, sy + 19], fill="#4FA3FF")
    sy += 40
y = py1 + 12

bx0, bx1 = PX + PAD, PX + PW - PAD
bw = (bx1 - bx0 - 12) // 2
d.rounded_rectangle([bx0, y, bx0 + bw, y + 52], radius=12, fill="#0A84FF")
d.text((bx0 + bw // 2 - 44, y + 13), "启动模拟", font=F_SMALL, fill="#FFFFFF")
d.rounded_rectangle([bx0 + bw + 12, y, bx1, y + 52], radius=12, outline="#5A5A5A", width=2)
d.text((bx0 + bw + 12 + bw // 2 - 22, y + 13), "停止", font=F_SMALL, fill="#8A8A8A")
y += 52 + 12

bar("运行中 · 里程 128.4m · 步数 214 · 圈 1", 42, "#12351F")

ny0 = PY + PH - 92
d.rectangle([PX, ny0, PX + PW, PY + PH], fill="#1A1A1A")
d.line([PX, ny0, PX + PW, ny0], fill="#3A3A3A", width=2)
labels = ["路径", "模拟", "工具", "设置"]
sub = ["核心", "预留", "预留", "预留"]
sw = PW // 4
for i in range(4):
    cx = PX + sw * i + sw // 2
    col = "#4FA3FF" if i == 0 else "#7A7A7A"
    if i == 0:
        d.rounded_rectangle([cx - 34, ny0 + 12, cx + 34, ny0 + 44], radius=16, fill="#1E3A5F")
    d.text((cx - d.textlength(labels[i], font=F_SMALL) // 2, ny0 + 17), labels[i],
           font=F_SMALL, fill=col)
    d.text((cx - d.textlength(sub[i], font=F_TINY) // 2, ny0 + 56), sub[i],
           font=F_TINY, fill="#5F5F5F")

SX = PX + PW + 44
d.text((SX, PY - 6), "布局规则", font=F_SEC, fill="#FFFFFF")
notes = [
    "1. 画布 weight(1f) 占满剩余空间，",
    "   其余模块 wrapContentSize，竖向可滚动。",
    "",
    "2. 底部 NavigationBar 代替 TabRow：",
    "   路径=核心页，其余三项只放占位页，",
    "   不伪装成能用的功能。",
    "",
    "3. 全链路 WGS-84：画布只做投影，",
    "   注入直接用 WGS-84，",
    "   GCJ-02 只在接高德底图时才引入。",
    "",
    "4. 模拟参数放页面内（不进设置页），",
    "   因为它和「路线」是一次决策。",
    "",
    "5. 未授权时启停按钮 disabled，",
    "   并给「去授权」入口。",
    "",
    "6. M3E：NavigationBarItem / Card /",
    "   FilterChip / Slider 都用 material3 1.5.0，",
    "   不自己造轮子。",
    "",
    "7. 占位页明写「还在开发中」，",
    "   不留空白页（会像崩了）。",
]
ny = PY + 44
for line in notes:
    d.text((SX, ny), line, font=F_BODY, fill="#C8C8C8")
    ny += 34

img.save("docs/layout/app-layout.png")
print("saved", img.size)