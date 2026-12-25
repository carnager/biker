"""Generate a small, entirely local GeoJSON basemap from the Geofabrik extract."""
import json
import osmium
import sys

expanded = "--expanded" in sys.argv
base = "build/expanded" if expanded else "app/generated/assets"
from pathlib import Path

output = Path(f"{base}/wuppertal.json")
features = []
trasse = set(map(int, json.loads(Path("routing/cases/ways.json").read_text())["trasse"]))


def inside(p):
    return (7.01 if expanded else 7.07) <= p.lon <= (7.29 if expanded else 7.23) and (51.215 if expanded else 51.228) <= p.lat <= 51.303


def add(kind, geometry, points, tags):
    features.append(dict(type="Feature", properties=dict(k=kind, name=tags.get("name", "")),
                         geometry=dict(type=geometry, coordinates=points)))


class Extract(osmium.SimpleHandler):
    def node(self, n):
        if n.tags.get("place") in ("suburb", "quarter", "neighbourhood") and inside(n.location):
            add("place", "Point", [n.lon, n.lat], n.tags)

    def way(self, w):
        t = w.tags
        road = t.get("highway")
        if road:
            if road in ("construction", "proposed", "platform", "corridor", "steps"):
                return
            if w.id in trasse or t.get("name") == "Nordbahntrasse":
                k = "trasse"
            elif road in ("motorway", "trunk", "primary", "secondary", "tertiary"):
                k = "main"
            elif road == "cycleway" or t.get("bicycle") == "designated":
                k = "bike"
            elif road in ("service", "path", "track", "footway"):
                k = "path"
            else:
                k = "road"
        elif t.get("waterway") == "river":
            k = "river"
        elif t.get("natural") == "water":
            k = "water"
        elif (t.get("natural") == "wood" or t.get("leisure") == "park" or
              t.get("landuse") in ("forest", "grass", "meadow", "recreation_ground")):
            k = "park"
        else:
            return
        if len(w.nodes) < 2 or not any(n.location.valid() and inside(n.location) for n in w.nodes):
            return
        points = [[round(n.lon, 6), round(n.lat, 6)] for n in w.nodes if n.location.valid()]
        if k in ("water", "park"):
            if len(points) >= 4 and points[0] == points[-1]:
                add(k, "Polygon", [points], t)
        elif len(points) >= 2:
            add(k, "LineString", points, t)


Extract().apply_file("routing/.cache/region.pbf", locations=True, idx="sparse_mem_array")
if len(features) < 1000:
    raise RuntimeError("Kartenausschnitt unvollständig")
output.write_text(json.dumps(dict(type="FeatureCollection", features=features), separators=(",", ":")))
print(len(features), "features")
