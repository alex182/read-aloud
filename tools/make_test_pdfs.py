#!/usr/bin/env python3
"""Writes two test PDFs into app/src/androidTest/assets/pdf/ (T10):
  text.pdf    - two pages with a real text layer (read without OCR on Android 15+)
  scanned.pdf - one page that is only a picture (needs OCR), from the medicine label image
"""
import os
from PIL import Image

HERE = os.path.dirname(__file__)
OUT = os.path.join(HERE, "..", "app/src/androidTest/assets/pdf")


def text_pdf(path, pages):
    """A minimal PDF with Helvetica text, one list of lines per page."""
    objs = []

    def add(body):
        objs.append(body)
        return len(objs)

    font = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
    pages_id = len(objs) + 1 + 2 * len(pages)  # filled after pages
    page_ids = []
    for lines in pages:
        ops = ["BT", "/F1 18 Tf", "72 720 Td", "24 TL"]
        for ln in lines:
            ops.append("(%s) Tj T*" % ln.replace("(", r"\(").replace(")", r"\)"))
        ops.append("ET")
        stream = "\n".join(ops).encode()
        content = add(b"<< /Length %d >>\nstream\n" % len(stream) + stream + b"\nendstream")
        page_ids.append(add(b"<< /Type /Page /Parent %d 0 R /MediaBox [0 0 612 792] "
                            b"/Resources << /Font << /F1 %d 0 R >> >> /Contents %d 0 R >>"
                            % (pages_id, font, content)))
    kids = b" ".join(b"%d 0 R" % i for i in page_ids)
    assert add(b"<< /Type /Pages /Kids [%s] /Count %d >>" % (kids, len(pages))) == pages_id
    catalog = add(b"<< /Type /Catalog /Pages %d 0 R >>" % pages_id)
    out = bytearray(b"%PDF-1.4\n")
    offsets = []
    for i, body in enumerate(objs, 1):
        offsets.append(len(out))
        out += b"%d 0 obj\n" % i + body + b"\nendobj\n"
    xref = len(out)
    out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objs) + 1)
    for o in offsets:
        out += b"%010d 00000 n \n" % o
    out += b"trailer\n<< /Size %d /Root %d 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objs) + 1, catalog, xref)
    with open(path, "wb") as f:
        f.write(out)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    text_pdf(os.path.join(OUT, "text.pdf"), [
        ["Water bill for November.", "The amount due is 42 dollars and 10 cents."],
        ["Please pay by December 20.", "Thank you for being a customer."],
    ])
    img = Image.open(os.path.join(HERE, "..", "app/src/androidTest/assets/ocr/medicine.png")).convert("RGB")
    img.save(os.path.join(OUT, "scanned.pdf"), resolution=150)
    print(sorted(os.listdir(OUT)))
