"""Small-scale cartography only. Never feed these generalized lines into routing."""
import json
from pathlib import Path
from shapely.geometry import shape, mapping
from shapely import set_precision

def features(layer):
    for feature in json.loads(Path(f'routing/.cache/{layer}.json').read_text())['features']:
        tags = feature['properties']
        if layer == 'roads':
            if not tags['expressway'] and tags['type'] not in ('Major Highway', 'Secondary Highway'):
                continue
            kind = 'minor' if tags['type'] == 'Secondary Highway' else 'main'
        else:
            if tags['area_sqkm'] < 90:
                continue
            kind = 'city'
        geom = shape(feature['geometry']).simplify(.009, preserve_topology=False)
        geom = set_precision(geom, .001, mode='pointwise')
        if not geom.is_empty:
            yield dict(type='Feature', properties=dict(k=kind), geometry=mapping(geom))

out = Path('app/generated/assets/context.json')
out.write_text(json.dumps(dict(type='FeatureCollection',
    features=[f for layer in ('urban_areas','roads') for f in features(layer)]), separators=(',',':')))
