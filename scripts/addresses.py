"""Extract searchable street addresses for the Wuppertal pilot area."""
import osmium
import sys

expanded = "--expanded" in sys.argv
base = "build/expanded" if expanded else "app/generated/assets"
from pathlib import Path
from statistics import mean

records = {}
streets = {}


def inside(p):
    return p.valid() and (7.01 if expanded else 7.07) <= p.lon <= (7.29 if expanded else 7.23) and (51.215 if expanded else 51.228) <= p.lat <= 51.303


def address(tags, lon, lat):
    street = tags.get("addr:street") or tags.get("addr:place")
    number = tags.get("addr:housenumber")
    if street and number:
        key = (street, number, tags.get("addr:postcode", ""), tags.get("addr:city", ""))
        records.setdefault(key, (lon, lat))


class Addresses(osmium.SimpleHandler):
    def node(self, n):
        if "addr:housenumber" in n.tags and inside(n.location):
            address(n.tags, n.lon, n.lat)

    def way(self, w):
        named = w.tags.get("highway") and w.tags.get("name")
        if not named and "addr:housenumber" not in w.tags:
            return
        points = [(n.lon, n.lat) for n in w.nodes if inside(n.location)]
        if not points:
            return
        if named:
            streets.setdefault(named, []).extend(points)
        if points[0] == points[-1] and len(points) > 1:
            points.pop()
        address(w.tags, *map(mean, zip(*points)))


Addresses().apply_file("routing/.cache/region.pbf", locations=True, idx="sparse_mem_array")
for name, points in streets.items():
    x, y = map(mean, zip(*points))
    records[name, "", "", ""] = min(points, key=lambda p: (.63*(p[0]-x))**2 + (p[1]-y)**2)
if len(records) < 10000:
    raise RuntimeError("Adressdaten unvollständig")
output = Path(f"{base}/addresses.tsv")
with output.with_suffix(".tmp").open("w") as out:
    for key, (lon, lat) in sorted(records.items()):
        fields = [" ".join(s.split()) for s in key]
        print(*fields, f"{lon:.6f}", f"{lat:.6f}", sep="\t", file=out)
output.with_suffix(".tmp").replace(output)
print(len(records), "entries")
