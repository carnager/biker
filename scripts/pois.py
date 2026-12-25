"""Public cycling amenities in the Wuppertal extract."""
from pathlib import Path
import osmium
from collections import Counter

rows = set()

def category(tags):
    if tags.get("access") in ("private", "no", "customers"):
        return
    if tags.get("amenity") == "drinking_water" and tags.get("drinking_water") != "no":
        return "WATER"
    if tags.get("amenity") == "bicycle_parking":
        return "PARK"
    if tags.get("amenity") == "bicycle_repair_station":
        return "REPAIR"
    if tags.get("shop") == "bicycle":
        return "SHOP"

def add(kind, tags, x, y):
    if kind and 7.01 <= x <= 7.29 and 51.215 <= y <= 51.303:
        name = " ".join(tags.get("name", "").split())
        rows.add(f"{kind}\t{x:.6f}\t{y:.6f}\t{name}\n")

class Extract(osmium.SimpleHandler):
    def node(self, n):
        if 7.01 <= n.lon <= 7.29 and 51.215 <= n.lat <= 51.303:
            add(category(n.tags), n.tags, n.lon, n.lat)

    def way(self, w):
        kind = category(w.tags)
        if kind:
            points = [(p.lon, p.lat) for p in w.nodes if p.location.valid()]
            if points:
                add(kind, w.tags, *(sum(axis)/len(axis) for axis in zip(*points)))

Extract().apply_file("routing/.cache/region.pbf", locations=True, idx="sparse_mem_array")
print(Counter(row.split("\t")[0] for row in rows))
assert rows
Path("app/generated/assets/pois.tsv").write_text("".join(sorted(rows)))
