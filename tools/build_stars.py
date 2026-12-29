#!/usr/bin/env python3
"""Packs the stars of the night sky into core/shaders/src/main/resources/sleet/stars.bin.

Source: d3-celestial by Olaf Frohn (https://github.com/ofrohn/d3-celestial), BSD 3-Clause,
data/stars.6.json: every star to magnitude 6 with its place (J2000), magnitude and color (B-V).

    python3 -I tools/build_stars.py <stars.6.json>

Six bytes a star, big endian, the brightest first:
    u16  right ascension, 65536 to the full circle
    i16  declination, 32767 to 90 degrees
    u8   magnitude, (m + 2) * 30
    u8   B-V, (b + 0.5) * 80

Two stars closer than the eye can tell apart are one: of the brighter one's color, with the light of both.
"""
import json
import math
import struct
import sys
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "core/shaders/src/main/resources/sleet/stars.bin"
APART_DEG = 0.05


def vector(ra, dec):
    r, d = math.radians(ra), math.radians(dec)
    return math.cos(d) * math.cos(r), math.cos(d) * math.sin(r), math.sin(d)


def main():
    stars = []
    for feature in json.loads(Path(sys.argv[1]).read_text())["features"]:
        ra, dec = feature["geometry"]["coordinates"]
        about = feature["properties"]
        # Without a color it is taken for a white one
        stars.append([about["mag"], ra % 360, dec, float(about["bv"] or 0.3), vector(ra, dec)])
    stars.sort(key=lambda s: (s[0], s[1]))

    near = math.cos(math.radians(APART_DEG))
    kept = []
    for star in stars:
        twin = next((k for k in kept if abs(k[2] - star[2]) < APART_DEG and sum(a * b for a, b in zip(k[4], star[4])) > near), None)
        if twin:
            twin[0] = -2.5 * math.log10(10 ** (-0.4 * twin[0]) + 10 ** (-0.4 * star[0]))
        else:
            kept.append(star)
    kept.sort(key=lambda s: (s[0], s[1]))

    def byte(value):
        return min(255, max(0, round(value)))

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_bytes(b"".join(
        struct.pack(">HhBB", round(ra / 360 * 65536) % 65536, round(dec / 90 * 32767), byte((mag + 2) * 30), byte((bv + 0.5) * 80))
        for mag, ra, dec, bv, _ in kept
    ))
    print(f"{len(stars)} stars read, {len(kept)} written, {OUT.stat().st_size} bytes")


main()
