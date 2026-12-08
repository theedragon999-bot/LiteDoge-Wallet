#!/usr/bin/env python3
"""Draws the Play Store icon and feature graphic with plain pixel maths (no PIL here)."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from pngcrop import write_png  # noqa: E402

BG = (7, 6, 10)
GOLD = (247, 201, 72)
GOLD_DARK = (192, 138, 23)
EMBER = (255, 122, 47)
CREAM = (255, 247, 230)

# 5x7 bitmap font, only the letters these two graphics need.
FONT = {
    'A': [".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"],
    'C': [".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."],
    'D': ["####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."],
    'E': ["#####", "#....", "#....", "####.", "#....", "#....", "#####"],
    'G': [".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".###."],
    'I': ["#####", "..#..", "..#..", "..#..", "..#..", "..#..", "#####"],
    'L': ["#....", "#....", "#....", "#....", "#....", "#....", "#####"],
    'O': [".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."],
    'T': ["#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."],
    'W': ["#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"],
    ' ': [".....", ".....", ".....", ".....", ".....", ".....", "....."],
}


class Canvas:
    def __init__(self, w, h, color):
        self.w, self.h = w, h
        self.px = [bytearray(bytes(color) * w) for _ in range(h)]

    def set(self, x, y, color):
        if 0 <= x < self.w and 0 <= y < self.h:
            o = x * 3
            self.px[y][o:o + 3] = bytes(color)

    def rect(self, x1, y1, x2, y2, color):
        for y in range(max(0, y1), min(self.h, y2)):
            for x in range(max(0, x1), min(self.w, x2)):
                self.set(x, y, color)

    def circle(self, cx, cy, r, color):
        for y in range(int(cy - r), int(cy + r) + 1):
            for x in range(int(cx - r), int(cx + r) + 1):
                if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
                    self.set(x, y, color)

    def triangle(self, p1, p2, p3, color):
        xs = [p1[0], p2[0], p3[0]]
        ys = [p1[1], p2[1], p3[1]]
        for y in range(int(min(ys)), int(max(ys)) + 1):
            for x in range(int(min(xs)), int(max(xs)) + 1):
                d1 = (x - p2[0]) * (p1[1] - p2[1]) - (p1[0] - p2[0]) * (y - p2[1])
                d2 = (x - p3[0]) * (p2[1] - p3[1]) - (p2[0] - p3[0]) * (y - p3[1])
                d3 = (x - p1[0]) * (p3[1] - p1[1]) - (p3[0] - p1[0]) * (y - p1[1])
                neg = d1 < 0 or d2 < 0 or d3 < 0
                pos = d1 > 0 or d2 > 0 or d3 > 0
                if not (neg and pos):
                    self.set(x, y, color)

    def vertical_gradient(self, top, bottom):
        for y in range(self.h):
            t = y / float(self.h - 1)
            color = (int(top[0] + (bottom[0] - top[0]) * t),
                     int(top[1] + (bottom[1] - top[1]) * t),
                     int(top[2] + (bottom[2] - top[2]) * t))
            self.width_fill(y, color)

    def width_fill(self, y, color):
        self.px[y] = bytearray(bytes(color) * self.w)

    def text(self, x, y, s, color, scale):
        for ch in s:
            glyph = FONT.get(ch, FONT[' '])
            for row, line in enumerate(glyph):
                for col, bit in enumerate(line):
                    if bit == '#':
                        self.rect(x + col * scale, y + row * scale,
                                  x + (col + 1) * scale, y + (row + 1) * scale, color)
            x += 6 * scale

    def save(self, path):
        write_png(path, self.w, self.h, [bytes(r) for r in self.px])


def shibe_mark(c, cx, cy, s):
    """Face only: two ears, head, muzzle, eyes. s is the head radius."""
    c.triangle((cx - s * 1.05, cy - s * 0.55), (cx - s * 0.55, cy - s * 1.55),
               (cx - s * 0.15, cy - s * 0.45), GOLD_DARK)
    c.triangle((cx + s * 0.15, cy - s * 0.45), (cx + s * 0.55, cy - s * 1.55),
               (cx + s * 1.05, cy - s * 0.55), GOLD_DARK)
    c.circle(cx, cy, s, GOLD)
    c.circle(cx, cy + s * 0.45, s * 0.52, CREAM)
    c.circle(cx - s * 0.36, cy - s * 0.12, s * 0.11, BG)
    c.circle(cx + s * 0.36, cy - s * 0.12, s * 0.11, BG)
    c.circle(cx, cy + s * 0.34, s * 0.13, BG)


def icon(path):
    c = Canvas(512, 512, BG)
    c.vertical_gradient((22, 15, 6), (7, 6, 10))
    c.circle(256, 256, 232, (36, 24, 8))
    c.circle(256, 256, 220, (18, 13, 6))
    shibe_mark(c, 256, 268, 116)
    c.save(path)


def feature(path):
    c = Canvas(1024, 500, BG)
    c.vertical_gradient((26, 16, 32), (7, 6, 10))
    # warm glow behind the mark
    for r in range(300, 60, -12):
        c.circle(250, 250, r, (26 + (300 - r) // 12, 16 + (300 - r) // 20, 12))
    shibe_mark(c, 250, 262, 132)
    c.text(452, 186, "LITEDOGE", GOLD, 11)
    c.text(456, 316, "WALLET", CREAM, 8)
    c.save(path)


if __name__ == '__main__':
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'store')
    os.makedirs(out, exist_ok=True)
    icon(os.path.join(out, 'icon-512.png'))
    feature(os.path.join(out, 'feature-graphic-1024x500.png'))
    print('wrote', os.path.join(out, 'icon-512.png'))
    print('wrote', os.path.join(out, 'feature-graphic-1024x500.png'))
