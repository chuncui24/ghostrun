"""生成 GhostRun 安装器 WiX UI 位图（miuix 浅色风格）。

WixUI_InstallDir 要求：
  WixUIBannerBmp  493 x 58
  WixUIDialogBmp  493 x 312
输出 24-bit BMP（无 alpha），文件名与 jpackage resource-dir 约定一致。

注意：WixUI 的标题/正文是黑色文字，直接画在 bitmap 上。
所以这里的位图必须保持浅色，且 banner 内不要再画文字，
否则会和 WixUI 自带的标题叠在一起，出现黑字压白字的情况。
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
FONT_BOLD = r"C:\Windows\Fonts\msyhbd.ttc"
FONT_REG = r"C:\Windows\Fonts\msyh.ttc"

BG_TOP = (250, 251, 253)
BG_BOTTOM = (239, 243, 249)
PANEL_TOP = (247, 249, 252)
PANEL_BOTTOM = (237, 242, 249)
BORDER = (216, 223, 234)
ACCENT = (39, 122, 247)
TEXT = (26, 28, 31)
TEXT_DIM = (94, 99, 106)
TEXT_FAINT = (139, 144, 152)
TRACK = (202, 217, 238)
TRACK_SOFT = (226, 234, 245)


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


def rounded_icon(draw: ImageDraw.ImageDraw, box, radius: int) -> None:
    """把项目自己的 app-icon.ico 圆角化后贴到浅色底上。"""
    x0, y0, x1, y1 = box
    size = x1 - x0
    # app-icon.ico 的边缘带了一圈黑色虚线（看起来像选框），浅色底上非常显眼；
    # app-icon.png 是干净的圆角图标，安装器统一用 PNG。
    icon_path = HERE.parent / "app-icon.png"
    src = Image.open(icon_path).convert("RGBA").resize((size, size), Image.LANCZOS)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size - 1, size - 1), radius=radius, fill=255)
    src.putalpha(mask)
    draw._image.paste(src, (x0, y0), src)


def make_banner() -> Image.Image:
    img = vertical_gradient(493, 58, BG_TOP, BG_BOTTOM)
    draw = ImageDraw.Draw(img)

    # WixUI 会把页面标题和说明文字直接压在 banner 左上角，
    # 所以 banner 必须留白：不画图标、不画路线，只保留浅色底和底部强调线。
    draw.rectangle((0, 56, 493, 57), fill=BORDER)
    draw.rectangle((0, 55, 493, 56), fill=ACCENT)
    return img


def make_dialog() -> Image.Image:
    img = vertical_gradient(493, 312, BG_TOP, BG_BOTTOM)
    draw = ImageDraw.Draw(img)

    # 左侧品牌栏：浅灰蓝，和右侧正文区留出明确边界
    panel = vertical_gradient(158, 312, PANEL_TOP, PANEL_BOTTOM)
    img.paste(panel, (0, 0))
    draw.rectangle((157, 0, 158, 312), fill=BORDER)

    # 右侧很淡的同心圆与路线装饰
    draw.ellipse((300, 20, 620, 340), outline=TRACK_SOFT, width=1)
    draw.ellipse((360, 80, 560, 280), outline=(215, 226, 241), width=1)
    draw.line([(250, 300), (330, 244), (388, 262), (486, 170)], fill=TRACK_SOFT, width=1)
    draw.line([(272, 312), (352, 256), (408, 274), (493, 194)], fill=TRACK, width=2, joint="curve")
    for p in [(272, 312), (493, 194)]:
        draw.ellipse((p[0] - 3, p[1] - 3, p[0] + 3, p[1] + 3), fill=(166, 193, 228))

    # 图标与品牌文字全部放在左侧栏内，避开右侧正文
    draw.rounded_rectangle((28, 28, 132, 132), radius=26, fill=(255, 255, 255), outline=(222, 229, 239))
    rounded_icon(draw, (32, 32, 128, 128), 24)

    draw.text((24, 158), "GhostRun", font=font(FONT_BOLD, 26), fill=TEXT)
    draw.text((24, 194), "路线编辑器", font=font(FONT_REG, 14), fill=TEXT_DIM)
    draw.rectangle((24, 220, 66, 223), fill=ACCENT)
    draw.text((24, 236), "Windows 桌面版", font=font(FONT_REG, 10), fill=TEXT_FAINT)
    draw.text((24, 254), "miuix / HyperOS 风格", font=font(FONT_REG, 10), fill=TEXT_FAINT)

    # 右侧竖向边界
    draw.rectangle((492, 0, 493, 312), fill=(231, 236, 244))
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
