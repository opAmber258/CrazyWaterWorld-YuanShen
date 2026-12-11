"""Generate the original 16×16 Psychosis Editor pixel icon (standard library only)."""
from pathlib import Path
import struct
import zlib

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/assets/barotrauma/textures/item/psychosis_editor.png"
W = H = 16
pixels = [(0, 0, 0, 0)] * (W * H)


def rect(x0, y0, x1, y1, color):
    for y in range(y0, y1):
        for x in range(x0, x1):
            if 0 <= x < W and 0 <= y < H:
                pixels[y * W + x] = color


def dot(x, y, color):
    rect(x, y, x + 1, y + 1, color)


dark = (15, 20, 31, 255)
edge = (93, 105, 133, 255)
screen = (28, 32, 52, 255)
purple = (162, 119, 218, 255)
light = (206, 164, 239, 255)
cyan = (86, 202, 201, 255)
white = (220, 238, 239, 255)

# Monitor frame, recessed glass, tiny stand and a cracked neural waveform.
rect(1, 1, 15, 13, dark)
rect(1, 1, 15, 2, edge)
rect(1, 12, 15, 13, edge)
rect(1, 1, 2, 13, edge)
rect(14, 1, 15, 13, edge)
rect(3, 3, 13, 11, screen)
rect(6, 13, 10, 14, edge)
rect(4, 14, 12, 15, dark)
line = [(3, 7), (4, 7), (5, 5), (6, 9), (7, 6), (8, 6), (9, 8),
        (10, 4), (11, 7), (12, 6), (13, 6)]
for x, y in line:
    dot(x, y, cyan)
for x, y in [(7, 3), (8, 4), (7, 5), (8, 7), (7, 8), (8, 9), (7, 10),
             (5, 3), (10, 9), (4, 4), (11, 3)]:
    dot(x, y, purple)
for x, y in [(7, 4), (8, 5), (8, 8), (9, 9), (5, 4), (10, 4)]:
    dot(x, y, light)
for x, y in [(4, 9), (11, 9), (9, 3)]:
    dot(x, y, white)

raw = b"".join(b"\x00" + b"".join(bytes(pixel) for pixel in pixels[y * W:(y + 1) * W]) for y in range(H))


def chunk(kind, payload):
    return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload) & 0xffffffff)


png = (b"\x89PNG\r\n\x1a\n"
       + chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 6, 0, 0, 0))
       + chunk(b"IDAT", zlib.compress(raw, 9))
       + chunk(b"IEND", b""))
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_bytes(png)
print(OUT)
