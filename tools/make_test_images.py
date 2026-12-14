#!/usr/bin/env python3
"""Renders the OCR test images in app/src/androidTest/assets/ocr/ (T7).

Each image has a .txt with the text a reader should hear, in reading order. Run with
Pillow and DejaVu/Liberation fonts available:  python3 tools/make_test_images.py
"""
import os
import random
from PIL import Image, ImageDraw, ImageFilter, ImageFont

OUT = os.path.join(os.path.dirname(__file__), "..", "app/src/androidTest/assets/ocr")
F = "/usr/share/fonts/truetype"
SANS = f"{F}/dejavu/DejaVuSans.ttf"
SANS_B = f"{F}/dejavu/DejaVuSans-Bold.ttf"
SERIF = f"{F}/liberation/LiberationSerif-Regular.ttf"
SERIF_B = f"{F}/liberation/LiberationSerif-Bold.ttf"


def font(path, size):
    return ImageFont.truetype(path, size)


def photo_like(img, angle=0.0, blur=0.8, seed=1):
    """A little rotation, blur, uneven light and noise, like a phone photo of paper."""
    rnd = random.Random(seed)
    img = img.convert("RGB")
    if angle:
        img = img.rotate(angle, resample=Image.BICUBIC, expand=True, fillcolor=(90, 80, 70))
    w, h = img.size
    shade = Image.linear_gradient("L").resize((w, h)).point(lambda v: 255 - v // 6)
    img = Image.composite(img, Image.new("RGB", (w, h), (0, 0, 0)), shade)
    px = img.load()
    for _ in range(w * h // 60):
        x, y = rnd.randrange(w), rnd.randrange(h)
        r, g, b = px[x, y]
        d = rnd.randint(-25, 25)
        px[x, y] = (max(0, min(255, r + d)), max(0, min(255, g + d)), max(0, min(255, b + d)))
    return img.filter(ImageFilter.GaussianBlur(blur))


def wrap(draw, text, fnt, width):
    words, lines, cur = text.split(), [], ""
    for w in words:
        t = (cur + " " + w).strip()
        if draw.textlength(t, font=fnt) > width and cur:
            lines.append(cur)
            cur = w
        else:
            cur = t
    lines.append(cur)
    return lines


def save(name, img, text):
    img.save(os.path.join(OUT, name + ".png"))
    with open(os.path.join(OUT, name + ".txt"), "w") as f:
        f.write(text.strip() + "\n")


def letter():
    img = Image.new("RGB", (1240, 1650), (250, 248, 240))
    d = ImageDraw.Draw(img)
    paras = [
        "Dear Ms. Taylor,",
        "Thank you for your recent visit to the Riverside Clinic. Your next appointment is on "
        "Tuesday, March 3 at 10:30 in the morning with Dr. Alvarez.",
        "Please bring your insurance card and a list of the medicines you take. If you need to "
        "change the time, call us at 555-0142 at least one day before.",
        "Sincerely,",
        "The Riverside Clinic team",
    ]
    y = 140
    f = font(SERIF, 40)
    for p in paras:
        for line in wrap(d, p, f, 1000):
            d.text((120, y), line, font=f, fill=(20, 20, 20))
            y += 54
        y += 40
    save("letter", photo_like(img, angle=1.5, seed=2), "\n\n".join(paras))


def medicine():
    img = Image.new("RGB", (1400, 800), (255, 255, 255))
    d = ImageDraw.Draw(img)
    d.rectangle((30, 30, 1370, 770), outline=(0, 0, 0), width=6)
    rows = [
        (SANS_B, 64, "AMOXICILLIN 500 MG"),
        (SANS, 44, "Take one capsule by mouth"),
        (SANS, 44, "three times a day until finished."),
        (SANS_B, 44, "Do not take with alcohol."),
        (SANS, 36, "Qty: 30   Refills: 0"),
    ]
    y = 90
    for path, size, t in rows:
        d.text((80, y), t, font=font(path, size), fill=(0, 0, 0))
        y += size + 60
    text = "AMOXICILLIN 500 MG\n\nTake one capsule by mouth three times a day until finished.\n\n" \
           "Do not take with alcohol.\n\nQty: 30 Refills: 0"
    save("medicine", photo_like(img, angle=-2.0, blur=1.0, seed=3), text)


def sign():
    img = Image.new("RGB", (1200, 700), (20, 90, 40))
    d = ImageDraw.Draw(img)
    d.text((90, 160), "PLATFORM 2", font=font(SANS_B, 140), fill=(255, 255, 255))
    d.text((90, 400), "Trains to Downtown", font=font(SANS, 80), fill=(255, 255, 255))
    save("sign", photo_like(img, angle=3.0, blur=1.2, seed=4), "PLATFORM 2\n\nTrains to Downtown")


def menu():
    img = Image.new("RGB", (1200, 1300), (245, 240, 225))
    d = ImageDraw.Draw(img)
    d.text((380, 80), "BREAKFAST", font=font(SERIF_B, 80), fill=(40, 20, 10))
    items = [("Pancakes", "8.50"), ("Two eggs any style", "7.25"), ("Oatmeal with berries", "6.00"),
             ("Coffee", "2.50")]
    f = font(SERIF, 52)
    y = 300
    for name, price in items:
        d.text((120, y), name, font=f, fill=(30, 20, 10))
        d.text((950, y), price, font=f, fill=(30, 20, 10))
        y += 170
    text = "BREAKFAST\n\n" + "\n".join(f"{n} {p}" for n, p in items)
    save("menu", photo_like(img, angle=-1.0, seed=5), text)


def columns():
    img = Image.new("RGB", (1600, 1300), (252, 252, 250))
    d = ImageDraw.Draw(img)
    d.text((100, 70), "City Garden Opens", font=font(SERIF_B, 76), fill=(0, 0, 0))
    left = ("The new garden on Oak Street opened on Saturday. More than two hundred people came "
            "to see the flowers and plant the first trees.")
    right = ("Volunteers will water the garden every morning. Anyone who wants to help can sign "
             "up at the library on Main Street.")
    f = font(SERIF, 40)
    for x, para in ((100, left), (860, right)):
        y = 250
        for line in wrap(d, para, f, 640):
            d.text((x, y), line, font=f, fill=(10, 10, 10))
            y += 56
    save("columns", photo_like(img, angle=0.8, seed=6), f"City Garden Opens\n\n{left}\n\n{right}")


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for fn in (letter, medicine, sign, menu, columns):
        fn()
    print("wrote", sorted(os.listdir(OUT)))
