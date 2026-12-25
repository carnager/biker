"""Generate offline overview and compact GeoNames gazetteer."""
import json, zipfile
from pathlib import Path
out = Path('app/generated/assets')
land = json.loads(Path('routing/.cache/land.json').read_text())
for f in land['features']:
    f['properties'] = {}
(out/'land.json').write_text(json.dumps(land,separators=(',',':')))
labels = json.loads(Path("scripts/city_names.json").read_text())
cities = []
with zipfile.ZipFile('routing/.cache/cities1000.zip') as archive:
    for row in archive.open('cities1000.txt'):
        f = row.decode().split('\t')
        if f[7] == 'PPLX' or abs(float(f[4])) > 85: continue
        pop = int(f[14])
        if pop < 5000 and f[7] != "PPLC": continue
        cities.append((pop,f[1],f[8],float(f[5]),float(f[4]),f[7]=='PPLC'))
features = []
with (out/'cities.tsv').open('w') as stream:
    for pop,name,country,x,y,capital in sorted(cities,reverse=True):
        local = labels.get(f'{country}:{name}',name)
        print(local,country,x,y,pop,*([name] if local != name else []),sep='\t',file=stream)
        zoom = 3 if capital or pop>=2000000 else 4 if pop>=500000 else 5 if pop>=150000 else 6 if pop>=65000 else 7 if pop>=30000 else 9 if pop>=15000 else 12
        if zoom>10: continue
        features.append(dict(type='Feature',properties=dict(name=local,z=zoom,**({'name:en':name} if local != name else {})),geometry=dict(type='Point',coordinates=[x,y])))
(out/'cities.json').write_text(json.dumps(dict(type='FeatureCollection',features=features),ensure_ascii=False,separators=(',',':')))
for name in ['rivers_lake_centerlines','lakes']:
    data = json.loads(Path(f'routing/.cache/{name}.json').read_text())
    for f in data['features']:
        f['properties'] = {}
    (out/f'{name}.json').write_text(json.dumps(data,separators=(',',':')))
