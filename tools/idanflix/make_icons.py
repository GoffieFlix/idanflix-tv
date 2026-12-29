"""Writes the IDANFLIX icon, TV banner and logo. Run from anywhere: python tools/idanflix/make_icons.py (needs Pillow)."""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

RES = Path(__file__).resolve().parents[2] / 'app/src/main/res'
FONT = str(RES / 'font/frank_ruhl_libre.ttf')
BG, INK, ACCENT = (16, 17, 19, 255), (243, 242, 238, 255), (169, 192, 255, 255)
DENSITIES = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}

# the letter I with serifs, on the 108 x 108 canvas of an adaptive icon
LETTER = [(38, 30), (70, 30), (70, 35.5), (63.5, 36.5), (61, 40), (61, 68), (63.5, 71.5), (70, 72.5),
          (70, 78), (38, 78), (38, 72.5), (44.5, 71.5), (47, 68), (47, 40), (44.5, 36.5), (38, 35.5)]


def text(size, ratio, colour=INK):
    """"IDANFLIX" in the brand's serif, centred on a canvas of `size`, `ratio` of its width."""
    image = Image.new('RGBA', size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    points = 100
    font = ImageFont.truetype(FONT, points)
    font.set_variation_by_axes([500])
    points = int(points * size[0] * ratio / draw.textlength('IDANFLIX', font=font))
    font = ImageFont.truetype(FONT, points)
    font.set_variation_by_axes([500])
    draw.text((size[0] / 2, size[1] / 2), 'IDANFLIX', font=font, fill=colour, anchor='mm')
    return image


def icon(pixels):
    big = pixels * 4
    image = Image.new('RGBA', (big, big), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((0, 0, big - 1, big - 1), radius=big // 5, fill=BG)
    # a legacy icon shows the middle 72 of the 108 canvas
    draw.polygon([((x - 18) * big / 72, (y - 18) * big / 72) for x, y in LETTER], fill=INK)
    return image.resize((pixels, pixels), Image.LANCZOS)


def banner(width, height):
    image = Image.new('RGBA', (width * 4, height * 4), BG)
    image.alpha_composite(text(image.size, .72))
    return image.resize((width, height), Image.LANCZOS)


def vector(colour, background=None):
    path = 'M' + ' L'.join(f'{x},{y}' for x, y in LETTER) + 'Z'
    if background:
        path, colour = 'M0,0h108v108h-108z', background
    return ('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="108dp"\n    android:height="108dp"\n'
            '    android:viewportWidth="108"\n    android:viewportHeight="108">\n'
            f'    <path\n        android:fillColor="{colour}"\n        android:pathData="{path}" />\n</vector>\n')


def main():
    for name, scale in DENSITIES.items():
        folder = RES / f'mipmap-{name}'
        icon(round(80 * scale)).save(folder / 'app_icon.png', optimize=True)
        banner(round(160 * scale), round(90 * scale)).save(folder / 'app_banner.png', optimize=True)
    drawable = RES / 'drawable'
    (drawable / 'app_icon_foreground.xml').write_text(vector('#F3F2EE'), encoding='utf-8')
    (drawable / 'app_icon_foreground_monochrome.xml').write_text(vector('#FFFFFF'), encoding='utf-8')
    (drawable / 'app_icon_background.xml').write_text(vector(None, '#101113'), encoding='utf-8')
    # upstream screens that could still open show this one: ours, under the upstream name
    (drawable / 'ic_jellyfin.xml').write_text(vector('#FFFFFF'), encoding='utf-8')
    # the logo of the splash and the screensaver
    logo = text((1008, 288), .96)
    (RES / 'drawable-nodpi').mkdir(exist_ok=True)
    logo.save(RES / 'drawable-nodpi/app_logo.png', optimize=True)
    for old in (drawable / 'app_logo.xml', RES / 'drawable-v24/app_logo.xml'):
        old.unlink(missing_ok=True)


if __name__ == '__main__':
    main()
