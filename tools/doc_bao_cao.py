#!/usr/bin/env python3
"""Đọc báo cáo chẩn đoán của Push Cluster từ ảnh chụp màn hình xe.

    pip install zxing-cpp pillow
    python3 doc_bao_cao.py anh1.jpg [anh2.jpg ...]

Mỗi mã QR có dạng "PC1:số/tổng:" rồi tới Base45 của một đoạn UTF-8 đã nén deflate. Các mã nằm rải rác ở
nhiều ảnh cũng được; mã nào thiếu thì đoạn của nó được báo là thiếu.
"""
import re
import sys
import zlib

import zxingcpp
from PIL import Image, ImageFilter

ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"


def base45(text):
    out = bytearray()
    for i in range(0, len(text), 3):
        value = sum(ALPHABET.index(c) * 45**k for k, c in enumerate(text[i : i + 3]))
        out += value.to_bytes(2 if i + 2 < len(text) else 1, "big")
    return bytes(out)


def variants(image):
    """Ảnh chụp điện thoại hay nhoè: đọc cả bản phóng to và bản làm nét, rồi gộp kết quả."""
    for scale in (1, 2):
        sized = image.resize((image.width * scale, image.height * scale), Image.LANCZOS)
        yield sized
        for percent in (150, 350):
            yield sized.filter(ImageFilter.UnsharpMask(radius=3 * scale, percent=percent, threshold=0))


def main(paths):
    parts, total = {}, 0
    for path in paths:
        for image in variants(Image.open(path).convert("L")):
            for code in zxingcpp.read_barcodes(image, formats=zxingcpp.BarcodeFormat.QRCode):
                match = re.fullmatch(r"PC1:(\d+)/(\d+):(.*)", code.text, re.S)
                if match:
                    parts[int(match[1])] = zlib.decompress(base45(match[3]), -15).decode()
                    total = int(match[2])
    if not parts:
        sys.exit("Không thấy mã nào của Push Cluster trong ảnh.")
    for number in range(1, total + 1):
        print(parts.get(number, f"!!! thiếu mã {number}/{total}, cần chụp lại"))
    sys.exit(0 if len(parts) == total else 1)


if __name__ == "__main__":
    main(sys.argv[1:] or sys.exit(__doc__))
