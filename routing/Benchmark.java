package btools.router;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Measures one profile on fixed trips. Started by benchmark.py, one process per profile. */
public class Benchmark {
    private static final Set<String> MAJOR = Set.of("primary", "primary_link", "secondary", "secondary_link", "trunk", "trunk_link");
    private static final Set<String> CARFREE = Set.of("path", "footway", "track", "pedestrian", "steps", "bridleway", "cycleway");
    private static final Set<String> ROUGH = Set.of("gravel", "unpaved", "ground", "dirt", "grass", "mud", "sand", "pebblestone", "cobblestone", "sett");
    private static final List<String> SIDES = List.of("cycleway", "cycleway:left", "cycleway:right", "cycleway:both");

    private static OsmNodeNamed point(String name, String lon, String lat) {
        OsmNodeNamed node = new OsmNodeNamed();
        node.name = name;
        node.ilon = (int) Math.round((Double.parseDouble(lon) + 180) * 1e6);
        node.ilat = (int) Math.round((Double.parseDouble(lat) + 90) * 1e6);
        return node;
    }

    private static int turns(OsmTrack track) {
        if (track.voiceHints == null) return 0;
        return (int) track.voiceHints.list.stream().filter(h -> h.cmd != VoiceHint.C && h.cmd != VoiceHint.BL).count();
    }

    // Arguments: folder with segment and profiles, profile name, file with lon lat lon lat per line.
    public static void main(String[] args) throws Exception {
        File assets = new File(args[0]).getAbsoluteFile();
        for (String line : Files.readAllLines(Path.of(args[2]))) {
            String[] p = line.split(" ");
            RoutingContext context = new RoutingContext();
            context.localFunction = new File(assets, args[1] + ".brf").getPath();
            // The estimates are measured even if the profile ignores them.
            context.keyValues = new HashMap<>(Map.of("processUnusedTags", "1"));
            context.memoryclass = 64;
            context.turnInstructionMode = 3;
            List<OsmNodeNamed> ends = new ArrayList<>(List.of(point("from", p[0], p[1]), point("to", p[2], p[3])));
            RoutingEngine engine = new RoutingEngine(null, null, assets, ends, context);
            engine.quite = true;
            engine.doRun(30_000);
            OsmTrack track = engine.getFoundTrack();
            if (engine.getErrorMessage() != null || track == null) {
                System.out.println("error " + engine.getErrorMessage());
                continue;
            }
            double major = 0, busy = 0, carfree = 0, rough = 0;
            int shape = 1;
            for (int i = 0; i < track.nodes.size(); i++) {
                OsmPathElement node = track.nodes.get(i);
                shape = 31 * (31 * shape + node.getILon()) + node.getILat();
                if (i == 0 || node.message == null || node.message.wayKeyValues == null) continue;
                double length = node.calcDistance(track.nodes.get(i - 1));
                Map<String, String> tags = new HashMap<>();
                for (String tag : node.message.wayKeyValues.split(" ")) {
                    int split = tag.indexOf('=');
                    if (split > 0) tags.put(tag.substring(0, split), tag.substring(split + 1));
                }
                String road = tags.getOrDefault("highway", "");
                boolean separate = CARFREE.contains(road) || SIDES.stream().anyMatch(s -> "track".equals(tags.get(s)))
                        || "yes".equals(tags.get("bicycle_road")) || "yes".equals(tags.get("cyclestreet"));
                boolean lane = SIDES.stream().anyMatch(s -> "lane".equals(tags.get(s)) || "share_busway".equals(tags.get(s)));
                int traffic = Integer.parseInt(tags.getOrDefault("estimated_traffic_class", "0"));
                if (separate) carfree += length;
                else if (MAJOR.contains(road)) major += length;
                if (!separate && !lane && traffic >= 5) busy += length;
                if (ROUGH.contains(tags.getOrDefault("surface", ""))) rough += length;
            }
            int seconds = Math.round(track.nodes.get(track.nodes.size() - 1).getTime());
            System.out.printf("ok %d %d %d %d %.0f %.0f %.0f %.0f %d%n", track.distance, seconds, track.ascend,
                    turns(track), major, busy, carfree, rough, shape);
        }
    }
}
