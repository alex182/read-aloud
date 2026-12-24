#!/usr/bin/env python3
"""Renders the barcode test images in app/src/androidTest/assets/barcode/.

Run with Pillow and the DejaVu fonts available:  python3 tools/make_test_barcodes.py
"""
import os
from PIL import Image, ImageDraw, ImageFont

OUT = os.path.join(os.path.dirname(__file__), "..", "app/src/androidTest/assets/barcode")
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
L = "0001101 0011001 0010011 0111101 0100011 0110001 0101111 0111011 0110111 0001011".split()
R = ["".join("10"[int(b)] for b in c) for c in L]
G = [c[::-1] for c in R]
# UPC-E, number system 0: which digits use the G code, by check digit.
PARITY = "GGGLLL GGLGLL GGLLGL GGLLLG GLGGLL GLLGGL GLLLGG GLGLGL GLGLLG GLLGLG".split()


def upc_a(d):
    return "101" + "".join(L[int(c)] for c in d[:6]) + "01010" + "".join(R[int(c)] for c in d[6:]) + "101"


def upc_e(d):
    codes = ({"L": L, "G": G}[p][int(c)] for p, c in zip(PARITY[int(d[7])], d[1:7]))
    return "101" + "".join(codes) + "010101"


def save(name, bars, digits):
    m = 7
    w = (len(bars) + 24) * m
    img = Image.new("RGB", (w, 460), "white")
    d = ImageDraw.Draw(img)
    for i, b in enumerate(bars):
        if b == "1":
            d.rectangle((((i + 12) * m), 40, (i + 13) * m - 1, 350), fill="black")
    d.text((w / 2, 400), digits, font=ImageFont.truetype(FONT, 50), fill="black", anchor="mm")
    img.save(os.path.join(OUT, name + ".png"))


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    save("upc_a", upc_a("049000006346"), "0 49000 00634 6")
    save("upc_e", upc_e("04252614"), "0 425261 4")
