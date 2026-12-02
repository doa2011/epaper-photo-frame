"""Generate and verify a board-specific XIAO nRF52840 Sense UF2."""
import argparse
import struct
from pathlib import Path

BOARD_APP_ID = 0x28860045  # Seeed VID 0x2886 + Sense PID 0x0045
APP_BASE = 0x27000         # S140 7.3.0: 156 KiB reserved from address zero
PAYLOAD = 256
FLASH_END = 0xEA000        # end of the application image exported by CURRENT.UF2

def convert(raw, base):
    if base != APP_BASE:
        raise ValueError(f"XIAO Sense S140 7.3.0 application must start at 0x{APP_BASE:05x}")
    if not 256 <= len(raw) <= 16384:
        raise ValueError("application image must be 256..16384 bytes for this diagnostic slot")
    sp, reset = struct.unpack_from("<II", raw)
    if sp != 0x20040000 or not (reset & 1) or not (base <= (reset & ~1) < base + len(raw)):
        raise ValueError("invalid Cortex-M vector table or reset vector outside the application image")
    count = (len(raw) + PAYLOAD - 1) // PAYLOAD
    out = bytearray()
    for i in range(count):
        chunk = raw[i * PAYLOAD:(i + 1) * PAYLOAD].ljust(PAYLOAD, b"\xff")
        out += struct.pack("<8I", 0x0A324655, 0x9E5D5157, 0x2000,
                           base + i * PAYLOAD, PAYLOAD, i, count, BOARD_APP_ID)
        out += chunk + b"\0" * (476 - PAYLOAD) + struct.pack("<I", 0x0AB16F30)
    return bytes(out)

def verify(uf2, raw, base):
    if base != APP_BASE or len(uf2) % 512:
        raise ValueError("wrong app base or malformed UF2 size")
    n = len(uf2) // 512
    data = bytearray()
    for i in range(n):
        block = uf2[i * 512:(i + 1) * 512]
        header = struct.unpack_from("<8I", block)
        expected = (0x0A324655, 0x9E5D5157, 0x2000,
                    base + i * PAYLOAD, PAYLOAD, i, n, BOARD_APP_ID)
        if header != expected or struct.unpack_from("<I", block, 508)[0] != 0x0AB16F30:
            raise ValueError(f"invalid UF2 block {i}")
        data += block[32:32 + PAYLOAD]
    if data[:len(raw)] != raw or any(b != 0xFF for b in data[len(raw):]):
        raise ValueError("UF2 payload does not round-trip exactly")
    end = base + n * PAYLOAD
    if end > FLASH_END:
        raise ValueError("UF2 application overlaps the exported factory region boundary")
    print(f"PASS XIAO Sense board-app-ID=0x{BOARD_APP_ID:08x}, S140=7.3.0, blocks={n}, range=0x{base:05x}..0x{end-1:05x}, exact BIN payload")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("bin", type=Path)
    parser.add_argument("uf2", type=Path)
    parser.add_argument("base", type=lambda x: int(x, 0))
    args = parser.parse_args()
    raw = args.bin.read_bytes()
    image = convert(raw, args.base)
    args.uf2.write_bytes(image)
    verify(args.uf2.read_bytes(), raw, args.base)
