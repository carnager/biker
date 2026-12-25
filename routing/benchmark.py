"""Measure all profiles on fixed trips and compare them with the saved results.

python3 routing/benchmark.py          compare with benchmark.json
python3 routing/benchmark.py --save   accept the current results
"""
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parent
GENERATED = ROOT.parent / "app/generated"
JAR = GENERATED / "brouter.jar"
ASSETS = GENERATED / "assets"
SAVED = ROOT / "benchmark.json"
PROFILES = ("everyday", "direct", "relaxed", "sport")
FIELDS = ("meters", "seconds", "climb", "turns", "major", "busy", "carfree", "rough", "shape")


def measure(trips):
    with tempfile.TemporaryDirectory() as work:
        subprocess.run(["javac", "-cp", JAR, "-d", work, ROOT / "Benchmark.java"], check=True)
        points = Path(work) / "trips.txt"
        points.write_text("\n".join(" ".join(map(str, [*t["start"], *t["end"]])) for t in trips))

        def run(profile):
            result = subprocess.run(["java", "-Xmx512m", "-cp", f"{JAR}:{work}", "btools.router.Benchmark",
                                     ASSETS, profile, points], check=True, text=True, stdout=subprocess.PIPE)
            lines = result.stdout.splitlines()
            if len(lines) != len(trips):
                raise RuntimeError(f"{profile}: {len(lines)} Ergebnisse für {len(trips)} Fahrten")
            rows = {}
            for trip, line in zip(trips, lines):
                state, *values = line.split()
                if state != "ok":
                    raise RuntimeError(f"{profile} · {trip['name']}: {line}")
                rows[trip["name"]] = dict(zip(FIELDS, map(int, values)))
            return rows

        with ThreadPoolExecutor(len(PROFILES)) as pool:
            return dict(zip(PROFILES, pool.map(run, PROFILES)))


def summary(rows):
    total = {f: sum(r[f] for r in rows.values()) for f in FIELDS}
    km = total["meters"] / 1000
    share = {f: f"{100*total[f]/total['meters']:.1f} %" for f in ("major", "busy", "carfree", "rough")}
    return [f"{km:.1f}", f"{total['seconds']/3600:.2f}", f"{total['climb']/km:.1f}", f"{total['turns']/km:.2f}",
            *share.values()]


def report(results, saved):
    heads = ["km", "Std.", "Anstieg m/km", "Abbiegen/km", "Hauptstraße", "Viel Verkehr", "Autofrei", "Rau"]
    print("| Profil | " + " | ".join(heads) + " | wie Alltag |")
    print("| --- |" + " ---: |" * (len(heads)+1))
    for profile, rows in results.items():
        same = sum(r["shape"] == results["everyday"][n]["shape"] for n, r in rows.items())
        if saved:
            print(f"| {profile} vorher | " + " | ".join(summary(saved[profile])) + " | |")
        print(f"| {profile} | " + " | ".join(summary(rows)) + f" | {same}/{len(rows)} |")
    if not saved:
        return
    for profile, rows in results.items():
        old = saved[profile]
        changed = [n for n in rows if rows[n]["shape"] != old[n]["shape"]]
        print(f"\n{profile}: {len(changed)} von {len(rows)} Strecken geändert, "
              f"{sum(rows[n]['meters'] > 1.2*old[n]['meters'] for n in rows)} mehr als 20 % länger")
        for n in sorted(changed, key=lambda n: old[n]["meters"]/rows[n]["meters"])[:5]:
            a, b = old[n], rows[n]
            print(f"  {n}: {a['meters']} → {b['meters']} m, {a['seconds']//60} → {b['seconds']//60} min, "
                  f"viel Verkehr {a['busy']} → {b['busy']} m, Hauptstraße {a['major']} → {b['major']} m")


if __name__ == "__main__":
    trips = json.loads((ROOT / "cases/trips.json").read_text())
    with (ASSETS / "E5_N50.rd5").open("rb") as stream:
        segment = hashlib.file_digest(stream, "sha256").hexdigest()
    results = measure(trips)
    saved = json.loads(SAVED.read_text()) if SAVED.exists() else None
    if saved and (saved["segment"] != segment or any(saved["profiles"][p].keys() != results[p].keys() for p in PROFILES)):
        print("Andere Kartendaten oder Fahrten als beim gespeicherten Stand. Kein Vergleich möglich.\n")
        saved = None
    report(results, saved and saved["profiles"])
    if "--save" in sys.argv:
        SAVED.write_text(json.dumps({"segment": segment, "profiles": results}, ensure_ascii=False, indent=1) + "\n")
