"""生成 GhostRun 安装器 WiX UI 位图（miuix 深色风格）。

WixUI_InstallDir 要求：
  WixUIBannerBmp  493 x 58
  WixUIDialogBmp  493 x 312
输出 24-bit BMP（无 alpha），文件名与 jpackage resource-dir 约定一致。
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
FONT_BOLD = r"C:\Windows\Fonts\msyhbd.ttc"
FONT_REG = r"C:\Windows\Fonts\msyh.ttc"

BG_TOP = (38, 38, 38)
BG_BOTTOM = (24, 24, 24)
ACCENT = (39, 122, 247)
ACCENT_DARK = (21, 90, 200)
TEXT = (242, 242, 242)
TEXT_DIM = (154, 154, 154)
TEXT_FAINT = (110, 110, 110)
TRACK = (44, 56, 74)


def font(path: str, size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(path, size)


def vertical_gradient(width: int, height: int, top, bottom) -> Image.Image:
    img = Image.new("RGB", (width, height))
    px = img.load()
    for y in range(height):
        t = y / max(1, height - 1)
        r = round(top[0] + (bottom[0] - top[0]) * t)
        g = round(top[1] + (bottom[1] - top[1]) * t)
        b = round(top[2] + (bottom[2] - top[2]) * t)
        for x in range(width):
            px[x, y] = (r, g, b)
    return img


def rounded_icon(draw: ImageDraw.ImageDraw, box, radius: int, glyph: str) -> None:
    """把项目自己的 app-icon.ico 圆角化后贴到深色底上（不再自绘 G 字）。"""
    x0, y0, x1, y1 = box
    size = x1 - x0
    icon_path = HERE.parent / "app-icon.ico"
    src = Image.open(icon_path).convert("RGBA").resize((size, size), Image.LANCZOS)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size - 1, size - 1), radius=radius, fill=255)
    src.putalpha(mask)
    draw._image.paste(src, (x0, y0), src)


def draw_route(draw: ImageDraw.ImageDraw, points, width=2) -> None:
    draw.line(points, fill=TRACK, width=width, joint="curve")
    for p in (points[0], points[-1]):
        draw.ellipse((p[0] - 3, p[1] - 3, p[0] + 3, p[1] + 3), fill=(58, 80, 116))


def make_banner() -> Image.Image:
    img = vertical_gradient(493, 58, BG_TOP, (30, 30, 30))
    draw = ImageDraw.Draw(img)
    draw.rectangle((0, 57, 493, 58), fill=(58, 58, 58))
    draw.rectangle((0, 56, 493, 57), fill=(46, 46, 46))

    rounded_icon(draw, (16, 11, 52, 47), 10, "G")
    draw.text((64, 11), "GhostRun", font=font(FONT_BOLD, 17), fill=TEXT)
    draw.text((64, 32), "路线编辑器", font=font(FONT_REG, 12), fill=TEXT_DIM)
    draw.text((430, 22), "miuix", font=font(FONT_REG, 10), fill=TEXT_FAINT)
    return img


def make_dialog() -> Image.Image:
    img = vertical_gradient(493, 312, BG_TOP, BG_BOTTOM)
    draw = ImageDraw.Draw(img)

    # 右下角路线轨迹装饰
    draw.line([(240, 300), (330, 250), (388, 268), (486, 176)], fill=(38, 48, 64), width=1)
    draw.line([(262, 312), (352, 262), (408, 280), (493, 200)], fill=(46, 58, 78), width=2, joint="curve")
    for p in [(262, 312), (493, 200)]:
        draw.ellipse((p[0] - 3, p[1] - 3, p[0] + 3, p[1] + 3), fill=(64, 90, 132))

    # 右侧同心圆装饰（被画布裁切，形成留白层次）
    draw.ellipse((300, 60, 620, 380), outline=(40, 47, 58), width=1)
    draw.ellipse((360, 120, 560, 320), outline=(46, 55, 68), width=1)

    rounded_icon(draw, (32, 32, 152, 152), 28, "G")

    draw.text((32, 168), "GhostRun", font=font(FONT_BOLD, 30), fill=TEXT)
    draw.text((32, 208), "路线编辑器", font=font(FONT_REG, 16), fill=TEXT_DIM)
    draw.rectangle((32, 234, 74, 237), fill=ACCENT)
    draw.text((32, 248), "Windows 桌面版", font=font(FONT_REG, 11), fill=(130, 130, 130))
    draw.text((32, 266), "miuix / HyperOS 风格", font=font(FONT_REG, 11), fill=(130, 130, 130))

    # 右侧竖向分割
    draw.rectangle((492, 0, 493, 312), fill=(52, 52, 52))
    return img


def main() -> None:
    banner = make_banner()
    dialog = make_dialog()
    banner.save(HERE / "ghostrun-banner.bmp", format="BMP")
    dialog.save(HERE / "ghostrun-dialog.bmp", format="BMP")
    banner.save(HERE / "ghostrun-banner.png", format="PNG")
    dialog.save(HERE / "ghostrun-dialog.png", format="PNG")
    print("banner", banner.size, "dialog", dialog.size)


if __name__ == "__main__":
    main()
