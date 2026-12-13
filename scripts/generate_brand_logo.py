#!/usr/bin/env python3
"""Regenerate every Nuvio Jarvis logo PNG from the one head geometry.

The head (original human-like AI head, white accent on the dark island
surfaces) is defined once here in a 108x108 space, mirroring
app/src/main/res/drawable/jarvis_logo.xml and
app/src/main/java/com/nuvio/tv/ui/components/JarvisLogo.kt. Keep the three
in sync when the mark changes.

Outputs: legacy launcher icons (all densities + icon-picker variants),
TV banners, splash/large-icon mark, wordmarks (all theme variants, which
are identical by design) and assets/brand copies.

Requires Pillow. Run from the repo root: python3 scripts/generate_brand_logo.py
"""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"

BG = (13, 13, 13, 255)        # page background
ISLAND = (18, 19, 22, 255)    # panel / head fill
CARD = (36, 38, 43, 255)      # ear pods
FACE = (26, 28, 32, 255)      # inner face plate
ACCENT = (255, 255, 255, 255)  # white accent
GRAY = (163, 161, 156, 255)   # warm gray

SS = 8  # supersampling factor for the 108-unit canvas
W = 108 * SS

HEAD = [((54, 12), (38, 12), (26, 25), (26, 42)),
        ((26, 42), (26, 52), (28, 59), (33, 65)),
        ((33, 65), (35, 72), (36, 78), (40, 82)),
        ((40, 82), (44, 86), (48, 87), (54, 87)),
        ((54, 87), (60, 87), (64, 86), (68, 82)),
        ((68, 82), (72, 78), (73, 72), (75, 65)),
        ((75, 65), (80, 59), (82, 52), (82, 42)),
        ((82, 42), (82, 25), (70, 12), (54, 12))]
FACE_PATH = [((54, 23), (44, 23), (36, 31), (36, 42)),
             ((36, 42), (36, 51), (38, 58), (41, 63)),
             ((41, 63), (43, 71), (47, 76), (54, 76)),
             ((54, 76), (61, 76), (65, 71), (67, 63)),
             ((67, 63), (70, 58), (72, 51), (72, 42)),
             ((72, 42), (72, 31), (64, 23), (54, 23))]
MOUTH = [((47, 66), (51, 69), (57, 69), (61, 66))]
SHOULDERS = [((30, 103), (40, 94), (68, 94), (78, 103))]


def _bezier(p0, p1, p2, p3, n=40):
    pts = []
    for i in range(n + 1):
        t = i / n
        u = 1 - t
        pts.append(tuple(
            u ** 3 * p0[j] + 3 * u * u * t * p1[j] + 3 * u * t * t * p2[j] + t ** 3 * p3[j]
            for j in range(2)))
    return pts


def _path(segs):
    pts = []
    for seg in segs:
        pts += _bezier(*seg)[:-1]
    return [(x * SS, y * SS) for x, y in pts]


def head_image(size, background=None, pad=0.0):
    """The head at `size`x`size`; optional solid background, fractional pad."""
    im = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    if background:
        d.rectangle([0, 0, W - 1, W - 1], fill=background)
    for x in (19, 82):  # ear pods
        d.rounded_rectangle([x * SS, 44 * SS, (x + 7) * SS, 62 * SS],
                            radius=3.5 * SS, fill=CARD, outline=ACCENT,
                            width=int(2.6 * SS))
    hp = _path(HEAD)
    d.polygon(hp, fill=ISLAND)
    d.line(hp + [hp[0]], fill=ACCENT, width=int(3.4 * SS), joint="curve")
    fp = _path(FACE_PATH)
    d.polygon(fp, fill=FACE)
    d.line(fp + [fp[0]], fill=GRAY, width=int(1.8 * SS), joint="curve")
    nodes = [(54, 32, 2.4), (44, 37, 1.7), (64, 37, 1.7)]
    for a, b in ((0, 1), (0, 2)):
        d.line([nodes[a][0] * SS, nodes[a][1] * SS,
                nodes[b][0] * SS, nodes[b][1] * SS],
               fill=GRAY, width=int(1.4 * SS))
    for x, y, r in nodes:
        d.ellipse([(x - r) * SS, (y - r) * SS, (x + r) * SS, (y + r) * SS],
                  fill=ACCENT)
    for cx in (45, 63):  # eyes
        d.rounded_rectangle([(cx - 4.5) * SS, 46.5 * SS,
                             (cx + 4.5) * SS, 51.5 * SS],
                            radius=2.5 * SS, fill=ACCENT)
    d.line(_path(MOUTH), fill=ACCENT, width=int(2.2 * SS), joint="curve")
    d.line([47 * SS, 87 * SS, 47 * SS, 94 * SS], fill=ACCENT, width=3 * SS)
    d.line([61 * SS, 87 * SS, 61 * SS, 94 * SS], fill=ACCENT, width=3 * SS)
    d.line(_path(SHOULDERS), fill=ACCENT, width=int(3.4 * SS), joint="curve")
    if pad:
        inner = int(W * (1 - 2 * pad))
        canvas = Image.new("RGBA", (W, W), background or (0, 0, 0, 0))
        canvas.alpha_composite(
            im.resize((inner, inner), Image.LANCZOS),
            (int(W * pad), int(W * pad)))
        im = canvas
    return im.resize((size, size), Image.LANCZOS)


def _font(px):
    for candidate in ("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
                      "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"):
        if Path(candidate).exists():
            return ImageFont.truetype(candidate, px)
    return ImageFont.load_default()


def wordmark(width, height, background=None):
    """Head + 'Nuvio Jarvis' (white, Jarvis in warm gray) on transparency."""
    scale = 4
    im = Image.new("RGBA", (width * scale, height * scale),
                   background or (0, 0, 0, 0))
    head = head_image(height * scale)
    im.alpha_composite(head, (0, 0))
    d = ImageDraw.Draw(im)
    text_x = int(height * scale * 1.04)
    available = width * scale - text_x - int(height * scale * 0.08)
    px = int(height * scale * 0.52)
    while px > 10:
        font = _font(px)
        if d.textlength("Nuvio Jarvis", font=font) <= available:
            break
        px = int(px * 0.94)
    font = _font(px)
    y = (height * scale - px) // 2 - int(px * 0.08)
    d.text((text_x, y), "Nuvio ", font=font, fill=ACCENT)
    d.text((text_x + d.textlength("Nuvio ", font=font), y),
           "Jarvis", font=font, fill=GRAY)
    return im.resize((width, height), Image.LANCZOS)


def banner(width, height):
    """TV banner: dark island background, centred wordmark."""
    im = Image.new("RGBA", (width, height), BG)
    wm_h = int(height * 0.54)
    wm = wordmark(int(wm_h * 3.15), wm_h)
    im.alpha_composite(wm, ((width - wm.width) // 2, (height - wm.height) // 2))
    return im


def save(im, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path)
    print("wrote", path.relative_to(ROOT), im.size)


def main():
    variants = ["", "_arctic_blue", "_copper", "_emerald", "_graphite",
                "_rose_gold"]
    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144,
                 "xxxhdpi": 192}
    for density, size in densities.items():
        icon = head_image(size, background=BG, pad=0.07)
        for variant in variants:
            save(icon, RES / f"mipmap-{density}/ic_launcher{variant}.png")
    tv_banner = banner(320, 180)
    for variant in variants:
        save(tv_banner, RES / f"mipmap-xhdpi/banner{variant}.png")
    save(banner(1280, 720), RES / "drawable/tv_banner.png")
    save(banner(1920, 1080), RES / "drawable-nodpi/tv_banner.png")

    save(head_image(1080), RES / "drawable-nodpi/app_logo_mark.png")
    save(head_image(1080, background=BG, pad=0.07),
         RES / "drawable/ic_launcher.png")
    save(head_image(1080, background=BG, pad=0.07),
         ROOT / "assets/brand/app_logo_mark.png")

    wm = wordmark(1085, 344)
    for variant in ["", "_arctic_blue", "_gold", "_graphite", "_jade",
                    "_rose_gold"]:
        save(wm, RES / f"drawable-nodpi/app_logo_wordmark{variant}.png")
    save(wm, ROOT / "assets/brand/app_logo_wordmark.png")
    live = wordmark(1700, 344)
    for variant in ["", "_arctic_blue", "_gold", "_graphite", "_jade",
                    "_rose_gold"]:
        save(live, RES / f"drawable/livetv_wordmark_iptv{variant}.png")

    # Text-only legacy asset (unreferenced in code; kept on-brand).
    text_only = Image.new("RGBA", (1000, 230), (0, 0, 0, 0))
    d = ImageDraw.Draw(text_only)
    font = _font(150)
    while d.textlength("Nuvio Jarvis", font=font) > 960:
        font = _font(int(font.size * 0.94))
    x = (1000 - d.textlength("Nuvio Jarvis", font=font)) / 2
    d.text((x, 35), "Nuvio ", font=font, fill=ACCENT)
    d.text((x + d.textlength("Nuvio ", font=font), 35),
           "Jarvis", font=font, fill=GRAY)
    save(text_only, RES / "drawable/nuvio_text.png")


if __name__ == "__main__":
    main()
