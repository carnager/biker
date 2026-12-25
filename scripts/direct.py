"""Generate Biker profiles from the unmodified BRouter trekking profile."""
from pathlib import Path

assets = Path("app/generated/assets")
source = (assets / "trekking.brf").read_text()
marker = "# way priorities used for voice hint generation"
if source.count(marker) != 1:
    raise ValueError("Unexpected trekking profile")

# Road class and traffic estimate describe the same nuisance. On main roads the
# larger of both counts, never the sum. A separate track removes it, a painted
# lane halves the estimate. The strengths come from routing/benchmark.py: beyond
# them, detours grow faster than busy roads disappear.
#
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
assign lane = or cycleway=lane|share_busway or cycleway:left=lane|share_busway or cycleway:right=lane|share_busway cycleway:both=lane|share_busway
assign load = multiply ( if lane then 0.5 else 1 )
  ( if estimated_traffic_class=6|7 then 1 else if estimated_traffic_class=5 then 0.6 else if estimated_traffic_class=4 then 0.1 else 0 )
assign stones = surface=cobblestone|sett
assign rough = or surface=gravel|unpaved|ground|dirt|grass|mud|sand|pebblestone smoothness=bad|very_bad|horrible
assign costfactor =
  if and and equal accesspenalty 0 equal onewaypenalty 0
    and lesser costfactor 9999 not or highway=steps route=ferry
  then min 9998
    add ( if stones then ( if rugged then 0 else if smooth then 4 else {stones} )
          else if rough then ( if rugged then 0 else if smooth then 3 else {rough} ) else 0 )
    add ( if or bikeway trackside then 0
          else if arterial then max ( if quiet then 5 else {traffic} ) multiply {load} load
          else if quiet then max ( if highway=tertiary then 1 else 0 ) multiply {quiet} load
          else multiply {load} load )
    add ( if or bikeway trackside then 0 else {ordinary} )
    ( {base} )
  else if and lesser costfactor 9999 or bicycle=no|dismount|use_sidepath greater onewaypenalty 0 then min 9999 add 35 costfactor
  else costfactor
# The engine only reports tags that a profile uses. The app shows this one.
assign trafficUsage = estimated_traffic_class=

"""
for name, climb, stones, rough, traffic, load, ordinary, base in [
    ('everyday', 0, .45, .2, .5, 2, .15, 'costfactor'),
    ('direct', 0, .1, 0, 0, 0, 0, 'if and ispaved lesser costfactor 3.5 then add 0.8 multiply 0.2 costfactor else costfactor'),
    ('relaxed', 45, 1, .6, 3, 3, .45, 'costfactor'),
    ('sport', 0, 2, 2.5, .85, 1.5, .12, 'if and ispaved lesser costfactor 3.5 then add 0.55 multiply 0.45 costfactor else costfactor'),
]:
    brf = source.replace('assign validForBikes = true', 'assign validForBikes = true\n'+switches)
    brf = brf.replace('---context:way', f'assign uphillcost = if flat then 110 else {climb}\n---context:way')
    if name == 'sport':
        brf = brf.replace('assign downhillcost       = 60','assign downhillcost       = 25')
    extra = weights.format(stones=stones,rough=rough,traffic=traffic,load=load,quiet=4,ordinary=ordinary,base=base)
    (assets / f'{name}.brf').write_text(brf.replace(marker, extra + marker))
