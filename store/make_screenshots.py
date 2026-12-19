#!/usr/bin/env python3
"""Regenerate store screenshots mirroring MainActivity dp layout exactly.

1080x1920 at 3x = 360x640dp, which triggers the app's compact metrics
(height < 700dp): root pad 14/16, sheet pad 14/12, slider 56dp,
segments 48dp, action buttons 52dp. Button widths use the real
LinearLayout weights; text is shrunk like Android autosize (11-15sp)
and asserted to fit. Also asserts fit at 320dp and 412dp widths.
"""
import random
from PIL import Image, ImageDraw, ImageFont

S = 3  # px per dp
BG, CARD, CARD2 = (13, 13, 15), (24, 24, 27), (34, 34, 38)
AMBER, TEXT, MUTED = (245, 197, 24), (245, 245, 245), (160, 160, 168)
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
ACTIONS = [("Pick photo", 1.45), ("Shuffle", 1.15), ("Save", 0.85), ("Share", 0.95)]
SEGMENTS = [["Fine", "Medium", "Coarse"], ["Subtle", "Classic", "Heavy"]]


def font(sp, bold=True):
    return ImageFont.truetype(BOLD if bold else REG, int(sp * S))


def text_w(draw, t, sp, bold=True):
    return draw.textlength(t, font=font(sp, bold)) / S


def fit_sp(draw, t, avail_dp, hi=15, lo=9):
    sp = hi
    while sp > lo and text_w(draw, t, sp) > avail_dp:
        sp -= 0.5
    assert text_w(draw, t, sp) <= avail_dp, f"{t!r} does not fit {avail_dp}dp"
    return sp


def qa_widths():
    d = ImageDraw.Draw(Image.new("RGB", (10, 10)))
    for w in (320, 360, 412):
        compact = w < 340
        root = 14 if compact else 20
        sheet = 14 if compact else 20
        inner = w - 2 * root - 2 * sheet
        total_w = sum(x[1] for x in ACTIONS)
        for name, weight in ACTIONS:
            bw = inner * weight / total_w - 6  # 3dp margins each side
            fit_sp(d, name, bw - 8)  # 4dp padding each side
        seg_inner = inner - 8  # segment padding
        for row in SEGMENTS:
            for name in row:
                fit_sp(d, name, seg_inner / 3 - 8)
        for name, weight in ACTIONS:  # large font scale 1.3 model
            bw = inner * weight / total_w - 6
            fit_sp(d, name, (bw - 8) / 1.3)
        print(f"QA width {w}dp (+fontScale 1.3 actions): all labels fit")


def rr(d, box, r, fill):
    r=min(r,(box[3]-box[1])/2,(box[2]-box[0])/2)
    d.rounded_rectangle([box[0] * S, box[1] * S, box[2] * S, box[3] * S], r * S, fill=fill)


def centered(d, cx, cy, t, sp, color, bold=True):
    f = font(sp, bold)
    bbox = d.textbbox((0, 0), t, font=f)
    d.text((cx * S - (bbox[2] - bbox[0]) / 2 - bbox[0],
            cy * S - (bbox[3] - bbox[1]) / 2 - bbox[1]), t, font=f, fill=color)


def sample_photo(w, h, amount, size, seed):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        r = int(250 + (185 - 250) * y / h)
        g = int(205 + (65 - 205) * y / h)
        b = int(60 + (45 - 60) * y / h)
        for x in range(w):
            px[x, y] = (r, g, b)
    d = ImageDraw.Draw(img)
    d.ellipse([w * 0.55, h * 0.10, w * 0.88, h * 0.10 + w * 0.33], fill=(28, 28, 42))
    d.polygon([(0, h), (0, h * 0.69), (w * 0.33, h * 0.46), (w * 0.58, h * 0.69),
               (w * 0.80, h * 0.50), (w, h * 0.70), (w, h)], fill=(18, 18, 24))
    if amount:
        rnd = random.Random(seed)
        bw, bh = w // size + 1, h // size + 1
        noise = [[(rnd.random() + rnd.random() + rnd.random()) / 3 - 0.5
                  for _ in range(bw)] for _ in range(bh)]
        for y in range(h):
            for x in range(w):
                r, g, b = px[x, y]
                lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255
                n = noise[y // size][x // size] * 2 * amount * 1.6 * (1 - 0.6 * lum * lum)
                px[x, y] = tuple(max(0, min(255, int(v + n))) for v in (r, g, b))
    return img


def shot(path, amount, size_idx, preset_idx, seed):
    W, H = 360, 640  # dp; compact metrics
    img = Image.new("RGB", (W * S, H * S), BG)
    d = ImageDraw.Draw(img)
    # header: root pad 14/16
    d.text((14 * S, 16 * S), "G R A I N", font=font(28), fill=TEXT)
    bw = text_w(d, "NO ADS", 11) + 20
    rr(d, (W - 14 - bw, 20, W - 14, 42), 99, AMBER)
    centered(d, W - 14 - bw / 2, 31, "NO ADS", 11, (0, 0, 0))
    d.text((14 * S, 54 * S), "One photo. One slider. Film grain.", font=font(15, False), fill=MUTED)
    # sheet height from bottom: pad12 + label~24 + slider56 + ends~18
    # + seg48+8 + seg48+8 + row12+52 + pad12 = 298
    sheet_h = 298
    sheet_y = H - 12 - sheet_h
    frame_y, frame_h = 84, sheet_y - 10 - 84
    photo = sample_photo((W - 28) * S, frame_h * S, amount, [1, 2, 4][size_idx] * 2, seed)
    mask = Image.new("L", photo.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, photo.size[0], photo.size[1]], 28 * S, fill=255)
    img.paste(photo, (14 * S, frame_y * S), mask)
    d = ImageDraw.Draw(img)
    hint = "Sample photo - tap to pick yours"
    hw = text_w(d, hint, 12) + 24
    hy = frame_y + frame_h - 14 - 26
    rr(d, ((W - hw) / 2, hy, (W + hw) / 2, hy + 26), 99, (0, 0, 0))
    centered(d, W / 2, hy + 13, hint, 12, (255, 255, 255))
    # sheet
    rr(d, (14, sheet_y, W - 14, sheet_y + sheet_h), 28, CARD)
    x0, x1 = 28, W - 28
    y = sheet_y + 12
    d.text((x0 * S, y * S), "Grain intensity", font=font(16), fill=TEXT)
    amt = str(amount)
    d.text(((x1 - text_w(d, amt, 22)) * S, (y - 3) * S), amt, font=font(22), fill=AMBER)
    y += 24
    cy = y + 28
    pad = 22
    tx0, tx1 = x0 + pad, x1 - pad
    rr(d, (tx0, cy - 7, tx1, cy + 7), 7, CARD2)
    tx = tx0 + (tx1 - tx0) * amount / 100
    if tx > tx0:
        rr(d, (tx0, cy - 7, tx, cy + 7), 7, AMBER)
    d.ellipse([(tx - 22) * S, (cy - 22) * S, (tx + 22) * S, (cy + 22) * S], fill=(90, 74, 10))
    d.ellipse([(tx - 17) * S, (cy - 17) * S, (tx + 17) * S, (cy + 17) * S], fill=AMBER)
    d.ellipse([(tx - 5) * S, (cy - 5) * S, (tx + 5) * S, (cy + 5) * S], fill=(0, 0, 0))
    y += 56
    d.text((x0 * S, y * S), "A little", font=font(13, False), fill=MUTED)
    d.text(((x1 - text_w(d, "A lot", 13, False)) * S, y * S), "A lot", font=font(13, False), fill=MUTED)
    y += 18
    for row_i, names in enumerate(SEGMENTS):
        y += 8
        rr(d, (x0, y, x1, y + 48), 99, CARD2)
        sel = size_idx if row_i == 0 else preset_idx
        seg_w = (x1 - x0 - 8) / 3
        for i, name in enumerate(names):
            bx = x0 + 4 + i * seg_w
            if i == sel:
                rr(d, (bx, y + 4, bx + seg_w, y + 44), 99, AMBER)
            sp = fit_sp(d, name, seg_w - 8)
            centered(d, bx + seg_w / 2, y + 24, name, sp, (0, 0, 0) if i == sel else MUTED)
        y += 48
    y += 12
    inner = x1 - x0
    total_w = sum(a[1] for a in ACTIONS)
    bx = x0
    for i, (name, weight) in enumerate(ACTIONS):
        bw2 = inner * weight / total_w
        rr(d, (bx + 3, y, bx + bw2 - 3, y + 52), 99, AMBER if i == 0 else CARD2)
        sp = fit_sp(d, name, bw2 - 6 - 8)
        centered(d, bx + bw2 / 2, y + 26, name, sp, (0, 0, 0) if i == 0 else TEXT)
        bx += bw2
    img.save(path)
    print("wrote", path, img.size)


if __name__ == "__main__":
    qa_widths()
    shot("store/screenshot-1.png", 35, 1, 1, 42)
    shot("store/screenshot-2.png", 70, 2, 2, 7)
    shot("store/screenshot-3.png", 18, 0, 0, 99)
