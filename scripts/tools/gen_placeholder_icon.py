"""生成占位 launcher PNG（纯标准库，无第三方依赖）。

用途：IRM-001 需要 API < 26 的 legacy 图标（mipmap 目录），
     避免引入第三方素材导致许可不明。向量 adaptive icon 在 mipmap-anydpi-v26 已有。
用法: python gen_placeholder_icon.py <输出路径> <尺寸>
"""
import struct
import sys
import zlib

BG = (0x1B, 0x5E, 0x8C)
FG = (0xFF, 0xFF, 0xFF)


def _chunk(tag: bytes, data: bytes) -> bytes:
    return (
        struct.pack(">I", len(data))
        + tag
        + data
        + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    )


def build_png(size: int) -> bytes:
    # 简单占位图形：蓝底 + 白色"打开的书"两条竖块。
    rows = bytearray()
    left = int(size * 0.22)
    right = int(size * 0.78)
    top = int(size * 0.30)
    bottom = int(size * 0.72)
    mid = size // 2
    gap = max(1, size // 54)
    for y in range(size):
        rows.append(0)  # filter type 0
        for x in range(size):
            if top <= y < bottom and (
                (left <= x < mid - gap) or (mid + gap <= x < right)
            ):
                rows.extend(FG)
            else:
                rows.extend(BG)
    return (
        b"\x89PNG\r\n\x1a\n"
        + _chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
        + _chunk(b"IDAT", zlib.compress(bytes(rows), 9))
        + _chunk(b"IEND", b"")
    )


if __name__ == "__main__":
    out = sys.argv[1]
    px = int(sys.argv[2])
    with open(out, "wb") as f:
        f.write(build_png(px))
    print(f"wrote {out} ({px}x{px})")
