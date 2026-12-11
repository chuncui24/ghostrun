"""生成 GhostRun Inno Setup 向导图（miuix 深色风格）。

Inno Setup 的 modern / dark 样式使用：
  WizardImageFile       左侧大图，100% DPI 为 164×314，150% 为 192×386
  WizardSmallImageFile  右上角小图，100% DPI 为 55×55，150% 为 66×66
全部输出 24-bit BMP。
"""
import os
import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

# 向导图上的版本号：优先取环境变量 GHOSTRUN_VERSION，其次从同目录的 .iss 里
# 读 #define MyAppVersion，最后退回占位符。写死会让图上长期显示一个不存在的版本。
def _resolve_version() -> str:
    env = os.environ.get("GHOSTRUN_VERSION", "").strip()
    if env:
        return env
    iss = Path(__file__).resolve().parent / "ghostrun-editor.iss"
    try:
        text = iss.read_text(encoding="utf-8", errors="replace")
        m = re.search(r'#define\s+MyAppVersion\s+"([^"]+)"', text)
        if m:
            return m.group(1)
    except OSError:
        pass
    return "0.0.0"


VERSION_TEXT = _resolve_version()

HERE = Path(__file__).resolve().parent
ICON = HERE.parent / "app-icon.ico"

FONT_BOLD = r"C:\Windows\Fonts\msyhbd.ttc"
FONT_REG = r"C:\Windows\Fonts\msyh.ttc"

BG_TOP = (42, 42, 42)
BG_BOTTOM = (22, 22, 22)
ACCENT = (39, 122, 247)
TEXT = (242, 242, 242)
TEXT_DIM = (154, 154, 154)
TEXT_FAINT = (110, 110, 110)
LINE = (58, 58, 58)
TRACK = (44, 56, 74)
TRACK_LIGHT = (58, 80, 116)


def font(path: str, size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(path, max(8, size))


def vertical_gradient(width: int, height: int, top, bottom) -> Image.Image:
    img = Image.new("RGB", (width, height))
    px = img.load()
    for y in range(height):
        t = y / max(1, height - 1)
        px_row = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        for x in range(width):
            px[x, y] = px_row
    return img


def round_icon(target: Image.Image, box, radius: int) -> None:
    """把 app-icon.ico 圆角化后贴到 target 上。"""
    x0, y0, x1, y1 = [round(v) for v in box]
    size = x1 - x0
    src = Image.open(ICON).convert("RGBA").resize((size, size), Image.LANCZOS)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size - 1, size - 1), radius=radius, fill=255)
    src.putalpha(mask)
    target.paste(src, (x0, y0), src)


def draw_wizard(width: int, height: int) -> Image.Image:
    """按 164×314 的基准等比绘制，保证 192×386 也清晰。"""
    img = vertical_gradient(width, height, BG_TOP, BG_BOTTOM)
    draw = ImageDraw.Draw(img)
    s = width / 164.0

    def xy(x: float, y: float) -> tuple[int, int]:
        return round(x * s), round(y * s)

    def rect(x0, y0, x1, y1, color):
        draw.rectangle((*xy(x0 - 0.5, y0 - 0.5), *xy(x1 - 0.5, y1 - 0.5)), fill=color)

    # 右侧一条 1px 分隔线，接向导页
    rect(163, 0, 164, 314, LINE)

    # 装饰：同心圆（右下被裁切）+ 路线折线
    draw.ellipse((*xy(74, 190), *xy(250, 366)), outline=(40, 47, 58), width=1)
    draw.ellipse((*xy(104, 220), *xy(220, 336)), outline=(46, 55, 68), width=1)
    draw.line([xy(10, 312), xy(58, 276), xy(96, 292), xy(164, 244)], fill=TRACK, width=max(1, round(1 * s)))
    draw.line([xy(28, 314), xy(78, 290), xy(116, 306), xy(164, 268)], fill=TRACK_LIGHT, width=max(1, round(2 * s)), joint="curve")

    # 品牌区
    round_icon(img, (40, 42, 124, 126), round(22 * s))
    draw.text(xy(40, 148), "GhostRun", font=font(FONT_BOLD, round(21 * s)), fill=TEXT)
    draw.text(xy(40, 180), "路线编辑器", font=font(FONT_REG, round(11 * s)), fill=TEXT_DIM)
    rect(40, 204, 74, 206.5, ACCENT)
    draw.text(xy(40, 214), "Windows 桌面版", font=font(FONT_REG, round(9 * s)), fill=TEXT_FAINT)
    draw.text(xy(40, 230), "miuix / HyperOS 风格", font=font(FONT_REG, round(9 * s)), fill=TEXT_FAINT)

    # 左下角版本胶囊
    draw.rounded_rectangle((*xy(40, 268), *xy(84, 284)), radius=round(8 * s), fill=(48, 48, 48), outline=(70, 70, 70), width=1)
    # 版本号必须跟着构建走，写死会让向导图长期显示一个不存在的版本。
    draw.text(xy(48, 271), VERSION_TEXT, font=font(FONT_REG, round(8 * s)), fill=TEXT_DIM)
    return img


def draw_small(size: int) -> Image.Image:
    img = Image.new("RGB", (size, size), (30, 30, 30))
    draw = ImageDraw.Draw(img)
    margin = round(size * 0.09)
    round_icon(img, (margin, margin, size - margin, size - margin), round(size * 0.18))
    return img


def main() -> None:
    w100 = draw_wizard(164, 314)
    w150 = draw_wizard(192, 386)
    s100 = draw_small(55)
    s150 = draw_small(66)

    for image, name in [
        (w100, "ghostrun-wizard.bmp"),
        (w150, "ghostrun-wizard-150.bmp"),
        (s100, "ghostrun-wizard-small.bmp"),
        (s150, "ghostrun-wizard-small-150.bmp"),
    ]:
        image.save(HERE / name, format="BMP")
        image.save(HERE / (Path(name).stem + ".png"), format="PNG")
    print("wizard", w100.size, w150.size, "small", s100.size, s150.size)


if __name__ == "__main__":
    main()
