#!/usr/bin/env python3
"""Generate UniDown neumorphic PNG assets without third-party libraries."""
import math
import os
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
XX = os.path.join(RES, "drawable-xxhdpi")


def png(path, w, h, buf):
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        raw.extend(buf[y * w * 4:(y + 1) * w * 4])

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    data = b"\x89PNG\r\n\x1a\n"
    data += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    data += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    data += chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


def canvas(w, h):
    return bytearray(w * h * 4)


def blend(dst, w, x, y, r, g, b, a):
    if a <= 0:
        return
    i = (y * w + x) * 4
    da = dst[i + 3] / 255.0
    sa = min(1.0, a)
    oa = sa + da * (1.0 - sa)
    if oa <= 0:
        return
    dst[i] = int((r * sa + dst[i] * da * (1.0 - sa)) / oa)
    dst[i + 1] = int((g * sa + dst[i + 1] * da * (1.0 - sa)) / oa)
    dst[i + 2] = int((b * sa + dst[i + 2] * da * (1.0 - sa)) / oa)
    dst[i + 3] = int(oa * 255)


def round_rect_sdf(px, py, left, top, right, bottom, radius):
    cx = (left + right) * 0.5
    cy = (top + bottom) * 0.5
    hx = (right - left) * 0.5 - radius
    hy = (bottom - top) * 0.5 - radius
    dx = abs(px - cx) - hx
    dy = abs(py - cy) - hy
    ox = max(dx, 0.0)
    oy = max(dy, 0.0)
    outside = math.sqrt(ox * ox + oy * oy)
    inside = min(max(dx, dy), 0.0)
    return outside + inside - radius


def mask_round_rect(w, h, left, top, right, bottom, radius):
    out = [0.0] * (w * h)
    for y in range(h):
        py = y + 0.5
        base = y * w
        for x in range(w):
            sd = round_rect_sdf(x + 0.5, py, left, top, right, bottom, radius)
            c = 0.5 - sd
            if c > 0:
                out[base + x] = 1.0 if c >= 1.0 else c
    return out


def mask_circle(w, h, cx, cy, radius):
    out = [0.0] * (w * h)
    for y in range(h):
        py = y + 0.5
        base = y * w
        for x in range(w):
            d = math.hypot(x + 0.5 - cx, py - cy) - radius
            c = 0.5 - d
            if c > 0:
                out[base + x] = 1.0 if c >= 1.0 else c
    return out


def mask_triangle(w, h, p1, p2, p3, samples=4):
    out = [0.0] * (w * h)
    for y in range(h):
        base = y * w
        for x in range(w):
            hit = 0
            for sy in range(samples):
                for sx in range(samples):
                    px = x + (sx + 0.5) / samples
                    py = y + (sy + 0.5) / samples
                    d1 = (px - p2[0]) * (p1[1] - p2[1]) - (p1[0] - p2[0]) * (py - p2[1])
                    d2 = (px - p3[0]) * (p2[1] - p3[1]) - (p2[0] - p3[0]) * (py - p3[1])
                    d3 = (px - p1[0]) * (p3[1] - p1[1]) - (p3[0] - p1[0]) * (py - p1[1])
                    neg = (d1 < 0) or (d2 < 0) or (d3 < 0)
                    pos = (d1 > 0) or (d2 > 0) or (d3 > 0)
                    if not (neg and pos):
                        hit += 1
            out[base + x] = hit / float(samples * samples)
    return out


def blur(src, w, h, radius, passes=3):
    if radius <= 0:
        return src[:]
    cur = src
    r = max(1, int(round(radius / passes)))
    size = 2 * r + 1
    for _ in range(passes):
        tmp = [0.0] * (w * h)
        for y in range(h):
            row = y * w
            acc = 0.0
            for k in range(-r, r + 1):
                acc += cur[row + min(w - 1, max(0, k))]
            for x in range(w):
                tmp[row + x] = acc / size
                add = cur[row + min(w - 1, x + r + 1)]
                sub = cur[row + min(w - 1, max(0, x - r))]
                acc += add - sub
        out = [0.0] * (w * h)
        for x in range(w):
            acc = 0.0
            for k in range(-r, r + 1):
                acc += tmp[min(h - 1, max(0, k)) * w + x]
            for y in range(h):
                out[y * w + x] = acc / size
                add = tmp[min(h - 1, y + r + 1) * w + x]
                sub = tmp[min(h - 1, max(0, y - r)) * w + x]
                acc += add - sub
        cur = out
    return cur


def shift(src, w, h, dx, dy):
    out = [0.0] * (w * h)
    for y in range(h):
        sy = y - dy
        if sy < 0 or sy >= h:
            continue
        for x in range(w):
            sx = x - dx
            if 0 <= sx < w:
                out[y * w + x] = src[sy * w + sx]
    return out


def lerp(a, b, t):
    return int(a + (b - a) * t)


def compose_mask(dst, w, src, color, strength=1.0):
    for i, a in enumerate(src):
        if a > 0:
            x = i % w
            y = i // w
            blend(dst, w, x, y, color[0], color[1], color[2], a * strength)


def compose_gradient(dst, w, mask, top, bottom, height):
    for i, a in enumerate(mask):
        if a > 0:
            x = i % w
            y = i // w
            t = y / max(1, height - 1)
            blend(dst, w, x, y, lerp(top[0], bottom[0], t), lerp(top[1], bottom[1], t),
                  lerp(top[2], bottom[2], t), a)


def add_markers(buf, w, h):
    for x in range(w // 2 - 30, w // 2 + 30):
        i = x * 4
        buf[i] = buf[i + 1] = buf[i + 2] = 0
        buf[i + 3] = 255
    for y in range(h // 2 - 30, h // 2 + 30):
        i = (y * w) * 4
        buf[i] = buf[i + 1] = buf[i + 2] = 0
        buf[i + 3] = 255


def raised(path, w, h, inset, radius, shadow, offset, top, bottom, light=0.75, dark=0.55,
           ninepatch=True):
    buf = canvas(w, h)
    base = mask_round_rect(w, h, inset, inset, w - inset, h - inset, radius)
    light_mask = blur(shift(base, w, h, -offset, -offset), w, h, shadow)
    dark_mask = blur(shift(base, w, h, offset, offset), w, h, shadow)
    compose_mask(buf, w, light_mask, (255, 255, 255), light)
    compose_mask(buf, w, dark_mask, (169, 180, 198), dark)
    compose_gradient(buf, w, base, top, bottom, h)
    if ninepatch:
        add_markers(buf, w, h)
    png(path, w, h, buf)


def inset(path, w, h, inset, radius, shadow, offset, top, bottom, dark=0.38, light=0.7,
          ninepatch=True):
    buf = canvas(w, h)
    base = mask_round_rect(w, h, inset, inset, w - inset, h - inset, radius)
    compose_gradient(buf, w, base, top, bottom, h)
    shifted_dark = blur(shift(base, w, h, offset, offset), w, h, shadow)
    shifted_light = blur(shift(base, w, h, -offset, -offset), w, h, shadow)
    inner_dark = [base[i] * max(0.0, 1.0 - shifted_dark[i]) for i in range(w * h)]
    inner_light = [base[i] * max(0.0, 1.0 - shifted_light[i]) for i in range(w * h)]
    compose_mask(buf, w, inner_dark, (170, 181, 198), dark)
    compose_mask(buf, w, inner_light, (255, 255, 255), light)
    if ninepatch:
        add_markers(buf, w, h)
    png(path, w, h, buf)


def make_thumb():
    w = h = 192
    buf = canvas(w, h)
    base = mask_round_rect(w, h, 0, 0, w, h, 34)
    compose_gradient(buf, w, base, (124, 140, 255), (92, 111, 240), h)
    circle = mask_circle(w, h, 96, 96, 56)
    compose_mask(buf, w, circle, (255, 255, 255), 0.18)
    tri = mask_triangle(w, h, (82, 68), (82, 124), (126, 96))
    compose_mask(buf, w, tri, (255, 255, 255), 0.95)
    png(os.path.join(XX, "thumb_placeholder.png"), w, h, buf)


def make_circle():
    w = h = 288
    buf = canvas(w, h)
    base = mask_circle(w, h, w / 2, h / 2, 118)
    light_mask = blur(shift(base, w, h, -6, -6), w, h, 18)
    dark_mask = blur(shift(base, w, h, 6, 6), w, h, 18)
    compose_mask(buf, w, light_mask, (255, 255, 255), 0.8)
    compose_mask(buf, w, dark_mask, (169, 180, 198), 0.55)
    compose_gradient(buf, w, base, (244, 247, 251), (226, 232, 241), h)
    png(os.path.join(XX, "bg_circle_raised.png"), w, h, buf)


def icon_master(round_icon=False):
    size = 1024
    buf = canvas(size, size)
    if round_icon:
        base = mask_circle(size, size, size / 2, size / 2, size / 2 - 2)
    else:
        base = mask_round_rect(size, size, 0, 0, size, size, 210)
    compose_gradient(buf, size, base, (126, 144, 255), (69, 88, 226), size)
    # soft top-left highlight
    hi = mask_circle(size, size, 320, 260, 310)
    for i, a in enumerate(hi):
        if a > 0:
            px = i % size
            py = i // size
            if base[i] > 0:
                blend(buf, size, px, py, 255, 255, 255, a * 0.10 * base[i])
    # arrow shaft + head
    shaft = mask_round_rect(size, size, 466, 236, 558, 610, 46)
    head = mask_triangle(size, size, (368, 540), (512, 730), (656, 540))
    tray = mask_round_rect(size, size, 330, 778, 694, 840, 31)
    compose_mask(buf, size, shaft, (255, 255, 255), 1.0)
    compose_mask(buf, size, head, (255, 255, 255), 1.0)
    compose_mask(buf, size, tray, (255, 255, 255), 1.0)
    return buf


def downscale(src, sw, sh, dw, dh):
    out = canvas(dw, dh)
    for y in range(dh):
        sy0 = int(y * sh / dh)
        sy1 = max(sy0 + 1, int((y + 1) * sh / dh))
        for x in range(dw):
            sx0 = int(x * sw / dw)
            sx1 = max(sx0 + 1, int((x + 1) * sw / dw))
            rs = gs = bs = al = 0
            n = 0
            for sy in range(sy0, sy1):
                for sx in range(sx0, sx1):
                    i = (sy * sw + sx) * 4
                    a = src[i + 3]
                    rs += src[i] * a
                    gs += src[i + 1] * a
                    bs += src[i + 2] * a
                    al += a
                    n += 1
            if al:
                o = (y * dw + x) * 4
                out[o] = rs // al
                out[o + 1] = gs // al
                out[o + 2] = bs // al
                out[o + 3] = al // n
    return out


def make_icons():
    square = icon_master(False)
    round_icon = icon_master(True)
    for density, px in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        d = os.path.join(RES, "mipmap-" + density)
        os.makedirs(d, exist_ok=True)
        png(os.path.join(d, "ic_launcher.png"), px, px, downscale(square, 1024, 1024, px, px))
        png(os.path.join(d, "ic_launcher_round.png"), px, px, downscale(round_icon, 1024, 1024, px, px))


def main():
    os.makedirs(XX, exist_ok=True)
    raised(os.path.join(XX, "bg_raised.9.png"), 288, 288, 24, 58, 18, 6,
           (244, 247, 251), (229, 235, 243))
    raised(os.path.join(XX, "bg_pill.9.png"), 288, 144, 24, 48, 16, 5,
           (246, 249, 253), (229, 235, 243))
    inset(os.path.join(XX, "bg_inset.9.png"), 288, 288, 12, 46, 14, 5,
          (226, 232, 241), (241, 245, 250))
    raised(os.path.join(XX, "bg_chip.9.png"), 240, 120, 18, 42, 12, 4,
           (247, 250, 253), (231, 236, 244))
    raised(os.path.join(XX, "bg_cta.9.png"), 288, 180, 22, 48, 18, 6,
           (116, 133, 255), (76, 95, 226), 0.55, 0.5)
    inset(os.path.join(XX, "bg_cta_pressed.9.png"), 288, 180, 22, 48, 14, 5,
          (69, 86, 217), (83, 101, 235), 0.45, 0.35)
    make_thumb()
    make_circle()
    make_icons()
    print("assets generated")


if __name__ == "__main__":
    main()
