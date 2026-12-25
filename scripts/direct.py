"""Generate Biker profiles from the unmodified BRouter trekking profile."""
from pathlib import Path

assets = Path("app/generated/assets")
source = (assets / "trekking.brf").read_text()
marker = "# way priorities used for voice hint generation"
if source.count(marker) != 1:
    raise ValueError("Unexpected trekking profile")

# Preferences are injected through RoutingContext.keyValues. Apply once,
# even if the preset already penalizes that type of segment.
switches = """
assign flat = false
assign smooth = false
assign quiet = false
assign rugged = false
"""
weights = """
assign bikeway = or highway=cycleway or bicycle_road=yes or cyclestreet=yes
    and highway=path|footway|track bicycle=designated
assign trackside = or cycleway=track or cycleway:left=track or cycleway:right=track cycleway:both=track
assign arterial = highway=primary|primary_link|secondary|secondary_link|trunk|trunk_link
assign stones = surface=cobblestone|sett
assign rough = or surface=gravel|unpaved|ground|dirt|grass|mud|sand|pebblestone smoothness=bad|very_bad|horrible
assign costfactor =
  if and and equal accesspenalty 0 equal onewaypenalty 0
    and lesser costfactor 9999 not or highway=steps route=ferry
  then min 9998
    add ( if stones then ( if rugged then 0 else if smooth then 4 else {stones} )
          else if rough then ( if rugged then 0 else if smooth then 3 else {rough} ) else 0 )
    add ( if and arterial not trackside then ( if quiet then 5 else {traffic} )
          else if and highway=tertiary quiet then 1 else 0 )
    add ( if or bikeway trackside then 0 else {ordinary} )
    ( {base} )
  else if and lesser costfactor 9999 or bicycle=no|dismount|use_sidepath greater onewaypenalty 0 then min 9999 add 35 costfactor
  else costfactor

"""
for name, climb, stones, rough, traffic, ordinary, base in [
    ('everyday', 0, .45, .2, .5, .15, 'costfactor'),
    ('direct', 0, .1, 0, 0, 0, 'if and ispaved lesser costfactor 3.5 then add 0.8 multiply 0.2 costfactor else costfactor'),
    ('relaxed', 45, 1, .6, 3, .45, 'costfactor'),
    ('sport', 0, 2, 2.5, .85, .12, 'if and ispaved lesser costfactor 3.5 then add 0.55 multiply 0.45 costfactor else costfactor'),
]:
    brf = source.replace('assign validForBikes = true', 'assign validForBikes = true\n'+switches)
    brf = brf.replace('---context:way', f'assign uphillcost = if flat then 110 else {climb}\n---context:way')
    if name == 'sport':
        brf = brf.replace('assign bikerPower = 100', 'assign bikerPower = 165').replace('assign downhillcost       = 60','assign downhillcost       = 25')
    extra = weights.format(stones=stones,rough=rough,traffic=traffic,ordinary=ordinary,base=base)
    (assets / f'{name}.brf').write_text(brf.replace(marker, extra + marker))
