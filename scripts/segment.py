"""Keep the 7°E, 51°N square of the BRouter 1.7.11 E5_N50 segment."""
from pathlib import Path
import struct
import zlib


def checksum(header):
    # BRouter uses the uncomplemented CRC and flags the 32x32 format with bit 1.
    return struct.pack(">I", zlib.crc32(header) ^ 0xffffffff ^ 2)


with Path("routing/.cache/segments/E5_N50.rd5").open("rb") as source:
    header = source.read(200)
    entries = struct.unpack(">25Q", header)
    mask = (1 << 48) - 1
    ends = [entry & mask for entry in entries]
    source.seek(ends[-1])
    footer = bytearray(source.read())
    if len(footer) != 113 or footer[8:12] != checksum(header):
        raise ValueError("Unbekanntes oder defektes RD5-Format")

    index = (7 - 5) * 5 + (51 - 50)
    source.seek(ends[index - 1])
    square = source.read(ends[index] - ends[index - 1])
    if not square:
        raise ValueError("Leeres Routingsegment")
    # Empty squares have coincident start and end offsets. Preserve version bits.
    offsets = [(entry & ~mask) | (200 if i < index else 200 + len(square))
               for i, entry in enumerate(entries)]
    header = struct.pack(">25Q", *offsets)
    footer[8:12] = checksum(header)
    for i in range(25):
        if i != index:
            struct.pack_into(">I", footer, 12 + i * 4, 0)
    Path("app/generated/assets/E5_N50.rd5").write_bytes(header + square + footer)
