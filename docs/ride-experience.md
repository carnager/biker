# Biker after 1.5 · Ride experience review

This review describes Biker 1.5. Observations come from the Android code and synthetic replays against the compiled navigation logic. The [interactive ride study](ride-study.html) uses illustrative streets and cues. The four situation buttons change the mockup.

**Update for 1.6.** The app now keeps planned guidance through map gaps, adapts cue distances to speed, previews close turns and draws a directional line with a faded trail. The position marker updates independently of the route. The camera uses travel direction and holds its bearing at stops. The red compass tip points north. Tap it to switch orientations.

**Update for 1.7.** Destination search, shortcuts and recent places now lead the planner. Biker shows the selected profile before the other calculations finish, compares alternative routes and distinguishes designated cycleways, unpaved paths and steps on downloaded maps. Rerouting requires evidence of movement and checks a forward option when the initial result doubles back. Parallel paths within GPS uncertainty still need field evaluation. The tests cover the Wuppertal graph and synthetic fixes. They cannot establish which side of a road a real rider used.

**Field check.** With the phone mounted on the bike, start facing a known landmark. Stop, turn the handlebars, then set off again. At rest the marker may follow the phone while the map stays steady. If the heading is unreliable, expect a dot. While riding, switch to north-up and verify the marker still points along the road. Repeat near a bridge and after a real U-turn. Record any wrong turns, spins or delays and whether the problem affects the marker, the map or both. Road tests and energy measurements are still pending.

## The ride to design for

I leave the station in a hurry, take the cycleway I know, pass under a bridge, leave the cycleway at an unfamiliar exit, and ride the last few streets with my phone in my pocket. Biker earns my trust if it saves me effort at the station, leaves me alone on the familiar stretch, and gives me enough notice at the exit.

### 1 · Make a planned ride dependable offline

**Observed.** The planner can show *Losfahren* with coverage gaps. Collapsing the planner hides the download action. The navigation loop calls the combined map and graph coverage check before matching the GPS fix to the saved geometry. A missing map tile therefore suppresses even a perfectly usable turn.

Separate three capabilities in the data model and test them independently.

- A saved path and its maneuvers let the navigator match progress and announce turns while the rider stays on the path. A GPX track without maneuvers remains line guidance only.
- Detail tiles supply street context, local address lookup and points of interest. If a tile is missing, show the route on a muted background, mark the gap, and continue matching.
- Routing data lets the engine calculate a changed path. If it is unavailable after a deviation, keep the old line and the destination, mark automatic rerouting unavailable, and suppress turns that no longer match. Avoid retrying identical failures on a timer.

Show a persistent status beside the start action, including in the collapsed planner. Offer *Strecke offline speichern* for the actual route plus an optional margin for deviations. Show uncovered sections on the line. Distinguish coverage along the path from the ability to calculate arbitrary detours. Never promise that a detour will succeed just because a file exists.

Keep the user's panning download prompt during planning. During guidance, move optional download actions away from the next maneuver. Keep manual access while stopped. Never start a transfer without consent.

### 2 · Respect a rider's choice of cycleway

**Observed.** The matcher scores segments on the planned route. It has no competing hypothesis for an adjacent path. Its tolerance is the greater of 14 metres and 1.6 times reported accuracy. The existing tests cover a single drift and a confirmed switch about 39 metres away. A sustained offset inside the tolerance can remain invisible.

- Track a short history of lateral offset, travel direction, plausible progress and nearby connections. Compare the planned path with a plausible alternative when the evidence changes. A crossing on a different level is not a connection. GPS bearing alone cannot separate two parallel paths.
- At low confidence, keep a stable view and the last reliable route. Avoid issuing a precise maneuver specific to a road the rider may not be on. Resume when a junction, a turn or a series of reliable positions resolves the ambiguity. Do not invent certainty where both paths fit.
- When a change is credible, compare a legal forward route to the destination with a route back to the original path. Preserve outstanding stops and avoidances. A closed path, a one-way restriction or a dead end can still justify a reversal.
- Offer *Diesen Abschnitt bevorzugen* on a selected stretch after planning or after a ride. Preview the actual effect. Store it locally with an easy undo. No silent learning from a one-off detour, no city-specific exceptions.

**Acceptance.** A bridge crossing, stationary drift and a tunnel exit must not trigger repeated U-turns. A real switch at a connector must eventually produce correct guidance. Measure the distance between the first convincing fix and the first useful new cue. Score route correctness and false reroutes together.

### 3 · Get moving with fewer decisions

- Open to *Wohin?*, home, work and recent destinations. Make *Von hier* editable. Reuse a sufficiently recent and accurate authorized fix. Request a fresh one only when needed. Preserve manual start selection, planning from another city and use without location permission.
- For a fresh install let a destination search or location lead into the correct download. Keep the worldwide catalog for browsing. Preserve the typed address across the download and retry it after the local index is ready. A town center must not silently become the requested street address.
- Calculate the chosen profile first. Show the result as soon as it is ready. Compare alternatives on demand or opportunistically, cancelling obsolete work. Today all four are calculated before display and the first different geometry is highlighted.
- Surface a meaningful difference, such as *3 Min. länger · 1,2 km weniger Hauptstraße*. Show the changed stretch when tapped. Use known surface and road data, mark unknown segments, and avoid inferring protection from a generic cycling tag. A short unpleasant connector may matter more than the overall cycleway percentage.
- On arrival, keep a small summary available after navigation stops. If recording is still active, offer to finish it or keep going. Offer *Rückweg planen* using a new calculation that respects one-way restrictions.

### 4 · Design around the next decision

The rider needs one dominant maneuver, one supporting cue and a stable map. Reserve a consistent position for the turn symbol and distance. Use shaped arrows with an actual bend, including a distinct fork and roundabout exit. Use a street name only when available and reliable. Show a short second instruction for close turns. Make the current location directional, low in the viewport when heading up, with enough road visible after the turn. Fade travelled geometry. Use shape and line pattern as well as color.

Hold the camera steady at traffic lights. After manual panning, expose a large return-to-ride control. Keep mute and recenter immediately accessible. Move the red end action away from navigation controls and offer undo for an accidental tap. A missing GPS fix should retain the last location with a clear stale indicator. Freeze the distance and suppress stale voice cues. Test bright and dark themes, large text, narrow screens and gloved operation.

**Timing experiment.** Use a smoothed moving speed with bounded look-ahead. Start by testing a preparation cue around 12–16 seconds before a decision and a short action cue around 4 seconds before it. Bound distances and use a conservative fallback when speed is unreliable. Account for speech duration, closely spaced junctions, intermediate side streets and stops. Never say “now” just because a timer expired. Group two turns if the second would otherwise interrupt the first. Verify spoken timing on a device with the actual offline voice.

### 5 · Spend energy where it helps

1. Split the moving location marker from the static route, stops and alternatives. The current map effect reconstructs the route geometry on fixes. A steady 30-minute ride at 1 Hz should produce zero route rebuilds caused solely by marker movement.
2. Keep navigation and speech in the service. Gate camera, map-source, and scale updates on visibility. On return, render the latest state once. Verify with counters because the map view already receives lifecycle callbacks.
3. Match a local window of route segments during normal progress. Reacquire more broadly after a lost fix or jump. Compare against full matching on loops, out-and-back paths and long GPX files.
4. Quantize notification distances away from turns. Always send maneuver, state and arrival changes immediately. Navigation and recording have separate listeners today. Profile their combined cost before merging. Two listeners do not establish twice the power draw.
5. Offer visible-map and screen-off voice use. Make voice availability obvious before departure. Keep visual guidance usable without speech. Tune GPS cadence only after measuring. The current saver requests four-second intervals away from turns and one second within 200 metres. Include speed, uncertainty and complex junctions in the next experiment.

## Replays and release checks

The following baseline observations used Biker 1.5's compiled Navigator with synthetic GPS fixes.

| Synthetic input | Observed behavior | Regression check to add |
| --- | --- | --- |
| Route from 7.2060° E through 7.2080° E at 51.26° N, then to 7.39° E, 51.27° N. Start and end tiles present, middle tile absent. Routing square present. Eastbound fixes from 7.20685° E in 0.0001° steps, 5 m reported accuracy. | A cue at 80 m, then 73 m, then no maneuver upon crossing into the missing tile. | Keep the cue and progress on the saved line. Repeat with no routing square and test an actual deviation separately. |
| Eastbound 300 m straight, then a left. Start on route and travel 5 m each second on a line 18 m north for 12 seconds. | At 6 m reported accuracy a reroute is requested on second 5. At 12 m the old turn is still shown on second 12. | Replay drift and real switches with the same offsets. Require evidence at connectors. The offset alone does not establish which path was used. |
| Same turn, perfect straight travel at 1 Hz and 5 m accuracy. | Final cue emitted 8.0 s before the turn at 10 km/h, 3.2 s at 25 km/h and 1.9 s at 35 km/h. | Record both cue emission and actual speech completion. Test acceleration, braking, two successive turns and a stop just before the junction. |

**Physical-device evaluation.** Repeat the same route with the same phone, brightness, radios, voice settings and downloaded maps. Alternate baseline and candidate order. Test screen on, screen off with voice, and navigation plus recording separately. Compare energy per hour, screen-on time, CPU time, map updates, GPS callbacks, wrong or late cues, and reroute delay. Log counters locally without storing raw tracks by default. A lower energy reading with missed instructions is a failed experiment.

**Suggested sequence.** First protect saved guidance and add the replay cases. Next split map updates and make cue timing and the ride display work together. Then simplify departure and route comparison. Validate alternate-path logic on ambiguous real tracks before making it the default.
