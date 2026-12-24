#!/usr/bin/env python3
"""Renders the OCR test images in app/src/androidTest/assets/ocr/ (T7).

Each image has a .txt with the text a reader should hear, in reading order. Run with
Pillow and DejaVu/Liberation fonts available:  python3 tools/make_test_images.py
"""
import math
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


HELV = f"{F}/liberation/LiberationSans-Regular.ttf"
HELV_B = f"{F}/liberation/LiberationSans-Bold.ttf"


def facts_label(width, servings, size, calories, rows, notes, dual=None):
    """A US Nutrition Facts panel. Rows: (indent, bold name, plain rest, percent, rule above).

    [dual] is the pair of column headings of a "per serving / per container" label; then
    calories is a pair, and each row's rest and percent are pairs too.
    """
    img = Image.new("RGB", (width, 2400), (255, 255, 255))
    d = ImageDraw.Draw(img)
    m, r = 24, width - 24
    col2 = r - 190  # right edge of the first of two columns
    def right(x, y, t, f):
        d.text((x - d.textlength(t, font=f), y), t, font=f, fill=(0, 0, 0))
    def bar(y, h):
        d.rectangle((m, y, r, y + h), fill=(0, 0, 0))
    size_t = 20
    while d.textlength("Nutrition Facts", font=font(HELV_B, size_t + 1)) < r - m:
        size_t += 1
    y = 14
    d.text((m, y), "Nutrition Facts", font=font(HELV_B, size_t), fill=(0, 0, 0))
    y += int(size_t * 1.12)
    bar(y, 2)
    y += 10
    d.text((m, y), servings, font=font(HELV, 36), fill=(0, 0, 0))
    y += 42
    d.text((m, y), "Serving size", font=font(HELV_B, 36), fill=(0, 0, 0))
    right(r, y, size, font(HELV_B, 36))
    y += 50
    bar(y, 18)
    y += 26
    if dual:
        right(col2, y, dual[0], font(HELV_B, 26))
        right(r, y, dual[1], font(HELV_B, 26))
        y += 32
        d.text((m, y + 8), "Calories", font=font(HELV_B, 56), fill=(0, 0, 0))
        right(col2, y, calories[0], font(HELV_B, 64))
        right(r, y, calories[1], font(HELV_B, 64))
        y += 74
    else:
        d.text((m, y), "Amount per serving", font=font(HELV_B, 26), fill=(0, 0, 0))
        y += 24
        d.text((m, y + 18), "Calories", font=font(HELV_B, 64), fill=(0, 0, 0))
        right(r, y, calories, font(HELV_B, 88))
        y += 98
    bar(y, 10)
    y += 16
    f, fb = font(HELV, 32), font(HELV_B, 32)
    if dual:
        right(col2, y, "% DV*", font(HELV_B, 26))
        right(r, y, "% DV*", font(HELV_B, 26))
    else:
        right(r, y, "% Daily Value*", font(HELV_B, 26))
    y += 36
    for indent, bold, rest, pct, rule in rows:
        if rule == "bar":
            bar(y, 18)
            y += 24
        else:
            d.rectangle((m + 36 * indent if rule == "inset" else m, y, r, y + 1), fill=(0, 0, 0))
            y += 7
        x = m + 36 * indent
        if bold:
            d.text((x, y), bold, font=fb, fill=(0, 0, 0))
            x += d.textlength(bold + " ", font=fb)
        pf = fb if bold else f
        if dual:
            name, a, b = rest
            d.text((x, y), name, font=f, fill=(0, 0, 0))
            right(col2 - 80, y, a, f)
            right(col2, y, pct[0], pf)
            right(r - 80, y, b, f)
            right(r, y, pct[1], pf)
        else:
            d.text((x, y), rest, font=f, fill=(0, 0, 0))
            right(r, y, pct, pf)
        y += 40
    bar(y, 10)
    y += 18
    for line in wrap(d, notes, font(HELV, 23), r - m):
        d.text((m, y), line, font=font(HELV, 23), fill=(0, 0, 0))
        y += 28
    y += 12
    img = img.crop((0, 0, width, y))
    ImageDraw.Draw(img).rectangle((3, 3, width - 4, y - 4), outline=(0, 0, 0), width=5)
    return img


def on_package(label, color, margin=150):
    img = Image.new("RGB", (label.width + 2 * margin, label.height + 2 * margin), color)
    img.paste(label, (margin, margin))
    return img


def around_can(img, strength=0.85, droop=45):
    """Wraps the picture round an upright can: the sides are squeezed, and rows sag in the middle."""
    w, h = img.size
    half = w / 2
    span = math.asin(strength)
    out_h = h + droop
    mesh = []
    step = 12
    def src(x, y):
        u = max(-1.0, min(1.0, (x - half) / half))
        sag = droop * (math.sqrt(max(0.0, 1 - (u * strength) ** 2)) - math.sqrt(1 - strength ** 2))
        return half + half * math.asin(u * strength) / span, y - sag
    for x in range(0, w, step):
        for y in range(0, out_h, 60):
            x2, y2 = min(x + step, w), min(y + 60, out_h)
            quad = src(x, y) + src(x, y2) + src(x2, y2) + src(x2, y)
            mesh.append(((x, y, x2, y2), quad))
    return img.transform((w, out_h), Image.MESH, mesh, Image.BICUBIC)


FACTS_NOTE = ("* The % Daily Value (DV) tells you how much a nutrient in a serving of food contributes to a "
              "daily diet. 2,000 calories a day is used for general nutrition advice.")
FACTS = [
    (0, "Total Fat", "8g", "10%", "line"),
    (1, "", "Saturated Fat 1g", "5%", "line"),
    (1, "", "Trans Fat 0g", "", "line"),
    (0, "Cholesterol", "0mg", "0%", "line"),
    (0, "Sodium", "160mg", "7%", "line"),
    (0, "Total Carbohydrate", "37g", "13%", "line"),
    (1, "", "Dietary Fiber 4g", "14%", "line"),
    (1, "", "Total Sugars 12g", "", "line"),
    (2, "", "Includes 10g Added Sugars", "20%", "inset"),
    (0, "Protein", "3g", "", "line"),
    (0, "", "Vitamin D 2mcg", "10%", "bar"),
    (0, "", "Calcium 260mg", "20%", "line"),
    (0, "", "Iron 8mg", "45%", "line"),
    (0, "", "Potassium 240mg", "6%", "line"),
]


def spoken(names, calories, rows):
    """What the app should say for one column: rows are (name, amount, percent)."""
    out, first = [f"Calories {calories}"], True
    for name, amount, pct in rows:
        line = f"Includes {amount} Added Sugars" if name == "Added Sugars" else f"{name} {amount}"
        if pct:
            line += f", {pct}" + (" of daily value" if first else "")
            first = False
        out.append(line)
    return names + out


def facts_text():
    rows = []
    for _, bold, rest, pct, _ in FACTS:
        if rest.startswith("Includes"):
            rows.append(("Added Sugars", rest.split()[1], pct))
        else:
            words = f"{bold} {rest}".split()
            rows.append((" ".join(words[:-1]), words[-1], pct))
    return "\n\n".join(spoken(["Nutrition Facts", "8 servings per container", "Serving size 2/3 cup (55g)"],
                              "230", rows))


def nutrition():
    label = facts_label(760, "8 servings per container", "2/3 cup (55g)", "230", FACTS, FACTS_NOTE)
    save("nutrition", photo_like(on_package(label, (190, 60, 50)), angle=3.5, blur=1.0, seed=7), facts_text())
    can = around_can(on_package(label, (40, 90, 150), margin=60))
    save("nutrition_can", photo_like(can, angle=-2.5, blur=1.0, seed=8), facts_text())


def nutrition_dual():
    rows = [
        (0, "Total Fat", ("", "5g", "10g"), ("6%", "13%"), "line"),
        (1, "", ("Saturated Fat", "2g", "4g"), ("10%", "20%"), "line"),
        (1, "", ("Trans Fat", "0g", "0g"), ("", ""), "line"),
        (0, "Cholesterol", ("", "15mg", "30mg"), ("5%", "10%"), "line"),
        (0, "Sodium", ("", "350mg", "700mg"), ("15%", "30%"), "line"),
        (0, "Total Carb.", ("", "35g", "70g"), ("13%", "25%"), "line"),
        (1, "", ("Dietary Fiber", "6g", "12g"), ("21%", "43%"), "line"),
        (1, "", ("Total Sugars", "7g", "14g"), ("", ""), "line"),
        (0, "Protein", ("", "9g", "18g"), ("", ""), "line"),
        (0, "", ("Calcium", "200mg", "400mg"), ("15%", "30%"), "bar"),
        (0, "", ("Iron", "1mg", "2mg"), ("6%", "10%"), "line"),
    ]
    label = facts_label(900, "2 servings per container", "1 cup (255g)", ("220", "440"), rows, FACTS_NOTE,
                        dual=("Per serving", "Per container"))
    def column(c):
        return [((b or r[0]).replace("Carb.", "Carbohydrate"), r[1 + c], p[c]) for _, b, r, p, _ in rows]
    text = ["Nutrition Facts", "2 servings per container", "Serving size 1 cup (255g)"]
    text += spoken(["Per serving"], "220", column(0)) + spoken(["Per container"], "440", column(1))
    save("nutrition_dual", photo_like(on_package(label, (70, 120, 60)), angle=-1.5, blur=1.0, seed=9),
         "\n\n".join(text))


def ingredients():
    text = ("INGREDIENTS: WHOLE GRAIN OATS, SUGAR, CANOLA OIL, RICE FLOUR, HONEY, SALT, BROWN SUGAR SYRUP, "
            "BAKING SODA, SOY LECITHIN, NATURAL FLAVOR. CONTAINS SOY. MAY CONTAIN ALMOND, PEANUT AND PECAN "
            "INGREDIENTS.")
    img = Image.new("RGB", (900, 190), (250, 250, 247))
    d = ImageDraw.Draw(img)
    f = font(HELV, 19)
    for i, line in enumerate(wrap(d, text, f, 860)):
        d.text((20, 20 + 27 * i), line, font=f, fill=(15, 15, 15))
    save("ingredients", photo_like(on_package(img, (150, 110, 60), 60), angle=4.5, blur=0.8, seed=10), text)


def prescription():
    """A pharmacy bottle label: small print, with what matters most in the middle."""
    img = Image.new("RGB", (1300, 900), (255, 255, 255))
    d = ImageDraw.Draw(img)
    rows = [
        (HELV_B, 40, 34, "RIVERSIDE PHARMACY"),
        (HELV, 30, 46, "120 Main Street  Phone 555-0142"),
        (HELV_B, 36, 34, "Rx# 6054321"),
        (HELV_B, 40, 46, "TAYLOR, JORDAN"),
        (HELV_B, 46, 14, "TAKE 1 TABLET BY MOUTH TWICE"),
        (HELV_B, 46, 46, "DAILY WITH MEALS"),
        (HELV_B, 46, 14, "METFORMIN HCL 500 MG TABLETS"),
        (HELV, 30, 46, "Generic for Glucophage"),
        (HELV, 34, 14, "QTY: 60"),
        (HELV, 34, 14, "REFILLS: 2 before 08/12/2027"),
        (HELV, 34, 14, "Discard after 12/01/2027"),
        (HELV, 34, 0, "Prescriber: Dr. Alvarez"),
    ]
    y = 60
    for path, size, gap, t in rows:
        d.text((70, y), t, font=font(path, size), fill=(10, 10, 10))
        y += size + gap
    text = [
        "Prescription label.", "METFORMIN HCL 500 MG TABLETS", "TAKE 1 TABLET BY MOUTH TWICE DAILY WITH MEALS",
        "REFILLS: 2 before 08/12/2027", "QTY: 60", "Discard after 12/01/2027", "RIVERSIDE PHARMACY",
        "120 Main Street Phone 555-0142", "Rx# 6054321", "TAYLOR, JORDAN", "Generic for Glucophage",
        "Prescriber: Dr. Alvarez",
    ]
    save("prescription", photo_like(on_package(img, (200, 110, 30), 90), angle=1.5, blur=0.9, seed=11),
         "\n\n".join(text))


def drug_facts():
    """An over-the-counter panel. Printed order: warnings before directions."""
    parts = [
        ("Active ingredient (in each tablet)", ["Ibuprofen 200 mg"]),
        ("Uses", ["temporarily relieves minor aches and pains", "temporarily reduces fever"]),
        ("Warnings", ["Allergy alert: Ibuprofen may cause a severe allergic reaction.",
                      "Do not use if you have ever had an allergic reaction to aspirin.",
                      "Keep out of reach of children."]),
        ("Directions", ["adults and children 12 years and over: take 1 tablet every",
                        "4 to 6 hours while symptoms persist",
                        "do not take more than 6 tablets in 24 hours"]),
        ("Other information", ["store between 20 and 25 degrees C"]),
        ("Inactive ingredients", ["corn starch, stearic acid, titanium dioxide"]),
    ]
    img = Image.new("RGB", (1250, 1180), (255, 255, 255))
    d = ImageDraw.Draw(img)
    d.text((40, 30), "Drug Facts", font=font(HELV_B, 64), fill=(0, 0, 0))
    y = 120
    for head, body in parts:
        d.rectangle((40, y, 1210, y + 5), fill=(0, 0, 0))
        y += 18
        d.text((40, y), head, font=font(HELV_B, 40), fill=(0, 0, 0))
        y += 54
        for b in body:
            d.text((40, y), b, font=font(HELV, 36), fill=(0, 0, 0))
            y += 48
        y += 14
    order = [0, 1, 3, 2, 4, 5]
    text = ["Drug Facts"] + [parts[i][0] + "\n" + "\n".join(parts[i][1]) for i in order]
    save("drug_facts", photo_like(on_package(img, (40, 60, 140), 80), angle=-1.0, blur=0.8, seed=12),
         "\n\n".join(text))


def best_by():
    img = Image.new("RGB", (1200, 700), (235, 232, 225))
    d = ImageDraw.Draw(img)
    d.text((90, 120), "TOMATO SOUP", font=font(SANS_B, 110), fill=(150, 20, 20))
    d.text((90, 360), "BEST BY", font=font(SANS, 70), fill=(20, 20, 20))
    d.text((90, 470), "03 MAR 2030  L2417 14:22", font=font(SANS, 70), fill=(20, 20, 20))
    save("best_by", photo_like(img, angle=1.0, blur=1.0, seed=13),
         "TOMATO SOUP\n\nBEST BY\n\n03 MAR 2030 L2417 14:22")


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for fn in (letter, medicine, sign, menu, columns, nutrition, nutrition_dual, ingredients, prescription, drug_facts, best_by):
        fn()
    print("wrote", sorted(os.listdir(OUT)))
