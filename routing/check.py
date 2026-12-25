#!/usr/bin/env python3
"""Offline regression checks for BRouter. Only bootstrap downloads data."""
import hashlib
import json
import math
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent
CACHE = ROOT / ".cache"
OUTPUT = ROOT / "output"
VERSION = "brouter-1.7.11"
ENGINE = CACHE / VERSION
SEGMENT = CACHE / "segments/E5_N50.rd5"
CASES = json.loads((ROOT / "cases/wuppertal.json").read_text())
WAYS = json.loads((ROOT / "cases/ways.json").read_text())


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def download(url, path, expected=None):
    if not path.exists():
        path.parent.mkdir(parents=True, exist_ok=True)
        tmp = path.with_suffix(".part")
        subprocess.run(["curl", "-fLSs", "--retry", "2", url, "-o", tmp], check=True)
        tmp.replace(path)
    if expected and digest(path) != expected:
        raise SystemExit(f"SHA-256 stimmt nicht: {path}")


def prepare():
    archive = CACHE / "brouter.zip"
    download(f"https://github.com/abrensch/brouter/releases/download/v1.7.11/{VERSION}.zip",
             archive, "d90c0849020d93bec4e0c194f5904b65b768db7a1af72cac3390d9cde7b2693e")
    with zipfile.ZipFile(archive) as bundle:
        for name in (f"{VERSION}-all.jar", "profiles2/lookups.dat", "profiles2/trekking.brf"):
            bundle.extract(f"{VERSION}/{name}", CACHE)
    download(f"https://brouter.de/brouter/segments4/{SEGMENT.name}", SEGMENT)
    print("Segment SHA-256:", digest(SEGMENT))


def route(case, profile="trekking"):
    profiles = ENGINE / "profiles2" if profile == "trekking" else ROOT.parent / "app/generated/assets"
    points = "|".join(",".join(map(str, case[k])) for k in ("start", "end"))
    with tempfile.TemporaryDirectory() as work:
        result = subprocess.run(["java", "-jar", ENGINE / f"{VERSION}-all.jar",
                                 SEGMENT.parent, profiles, "0", profile,
                                 points, "format=geojson"], cwd=work, text=True,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=60)
        output = Path(work) / "testtrack0.geojson"
        if result.returncode or not output.exists():
            raise RuntimeError(result.stdout)
        return json.loads(output.read_text())["features"][0]


def xy(point):
    # Local metric approximation around Wuppertal, only for short distances.
    return (point[0] - 7) * 69800, (point[1] - 51) * 111250


def near(p, edges):
    x, y = p
    for (a, b), (c, d) in edges:
        if not (min(a,c)-3 <= x <= max(a,c)+3 and min(b,d)-3 <= y <= max(b,d)+3):
            continue
        dx, dy = c-a, d-b
        t = ((x-a)*dx + (y-b)*dy) / (dx*dx + dy*dy or 1)
        t = max(0, min(1, t))
        if math.hypot(x-a-t*dx, y-b-t*dy) <= 3:
            return True
    return False


def assess(case, feature):
    coords = feature["geometry"]["coordinates"]
    points = list(map(xy, coords))
    if len(points) < 2 or any(math.dist(p, xy(case[key])) > 30
                              for p, key in [(points[0], "start"), (points[-1], "end")]):
        raise ValueError("Start oder Ziel verfehlt")
    avoid = case.get("avoid")
    ways = [WAYS["avoid"][str(avoid)]] if avoid else WAYS["trasse"].values()
    edges = [(xy(a), xy(b)) for way in ways
             for a, b in zip(way, way[1:])]
    if avoid:
        rows = feature["properties"]["messages"][1:]
        if not rows:
            raise ValueError("Keine Wegattribute")
        for row in rows:
            if "highway=residential" not in row[9].split():
                raise ValueError(f"Unerwarteter Weg statt Wohnstraße: {row[9]}")
    else:
        def checkpoint(key):
            target = xy(case[key])
            i = min(range(len(points)), key=lambda j: math.dist(target, points[j]))
            if math.dist(target, points[i]) > 12:
                raise ValueError(f"Kontrollstelle verfehlt: {key}")
            return i
        start, end = checkpoint("entry"), checkpoint("exit")
        if start >= end:
            raise ValueError("Reihenfolge der Kontrollstellen falsch")
    # Sample even long straight edges, including the approach and the exit.
    total = 0
    for i, ((x, y), (u, v)) in enumerate(zip(points, points[1:])):
        length = math.hypot(u-x, v-y)
        count = max(1, math.ceil(length/4))
        for j in range(count):
            t = (j+.5)/count
            p = (x+t*(u-x), y+t*(v-y))
            if avoid and min(math.dist(p, points[0]), math.dist(p, points[-1])) < 8:
                continue
            on_way = near(p, edges)
            if avoid:
                wrong = on_way
            else:
                expected = start <= i < end
                wrong = expected != on_way and min(math.dist(p, points[k]) for k in (start,end)) > 12
                if expected:
                    total += length/count
            if wrong:
                raise ValueError(f"Abweichung bei {p[0]/69800+7:.6f}, {p[1]/111250+51:.6f}")
    return round(total)


def write_gpx(name, coords):
    root = ET.Element("gpx", version="1.1", creator="Biker", xmlns="http://www.topografix.com/GPX/1/1")
    track = ET.SubElement(root, "trk")
    ET.SubElement(track, "name").text = f"Nordbahntrasse {name} · © OpenStreetMap contributors"
    segment = ET.SubElement(track, "trkseg")
    for x, y, *_ in coords:
        ET.SubElement(segment, "trkpt", lat=str(y), lon=str(x))
    ET.indent(root)
    ET.ElementTree(root).write(OUTPUT / f"{name}.gpx", encoding="utf-8", xml_declaration=True)


if __name__ == "__main__":
    prepare()
    OUTPUT.mkdir(exist_ok=True)
    failed = False
    for name, case in CASES.items():
        feature = route(case)
        (OUTPUT / f"{name}.json").write_text(json.dumps(feature))
        write_gpx(name, feature["geometry"]["coordinates"])
        props = feature["properties"]
        try:
            distance = assess(case, feature)
            print(f"{name} OK · {props['track-length']} m · {props['total-time']} s · Trasse {distance} m")
        except ValueError as error:
            failed = True
            print(name, error)
    raise SystemExit(int(failed))
