#!/usr/bin/env python3
"""Lets ONNX Runtime's Java bindings use the libonnxruntime.so that sherpa-onnx ships.

Both are ONNX Runtime 1.28, but the bindings on Maven ask for symbol version VERS_1.28.0 and
sherpa-onnx's library provides VERS_1.28.2 (a patch release with the same C API), so Android
refuses to load them together. This renames the version asked for, which saves shipping a second
28 MB copy of the runtime.

  match_ort_version.py <in.so> <out.so> <from> <to>      e.g. 1.28.0 1.28.2
"""
import struct
import sys


def elf_hash(name):
    h = 0
    for c in name:
        h = (h << 4) + c
        g = h & 0xF0000000
        if g:
            h ^= g >> 24
        h &= ~g
    return struct.pack("<I", h & 0xFFFFFFFF)


src, dst, old, new = sys.argv[1:5]
if old.rsplit(".", 1)[0] != new.rsplit(".", 1)[0] or len(old) != len(new):
    sys.exit(f"{old} -> {new}: only patch releases of the same version are interchangeable")
a, b = f"VERS_{old}".encode(), f"VERS_{new}".encode()
data = open(src, "rb").read()
for x, y in ((a + b"\0", b + b"\0"), (elf_hash(a), elf_hash(b))):
    if data.count(x) != 1:
        sys.exit(f"{src}: expected one {x!r}, found {data.count(x)}")
    data = data.replace(x, y)
open(dst, "wb").write(data)
