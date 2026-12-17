package qa;

import com.minidayz.port.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * V2 headless reproducer for BUG-004:
 * A zombie (t247) chasing a deployed Tent (t391) must stay at the tent and
 * attack it on the 0.70s melee cadence instead of flanking sideways for 1.25s.
 */
public class Bug004ZombieTentFlankTest {
    private static final double DT = 1.0 / 60.0;

    @SuppressWarnings("unchecked")
    private static Engine bootMap() throws Exception {
        String dataJs = new String(Files.readAllBytes(new File("android/assets/data.js").toPath()), StandardCharsets.UTF_8);
        if (!dataJs.isEmpty() && dataJs.charAt(0) == '\uFEFF') dataJs = dataJs.substring(1);
        List<String> refs = new ArrayList<String>();
        for (String ln : Files.readAllLines(new File("android/assets/refs.txt").toPath(), StandardCharsets.UTF_8)) {
            String t = ln.trim();
            if (!t.isEmpty()) refs.add(t);
        }
        Object root = Json.parseEmbedded(dataJs);
        GameData data = GameData.parse(root);
        EventModel ev = EventModel.parse(((Map<String, Object>) root).get("project"), refs);
        Engine e = new Engine(data, ev);
        e.viewW = 640;
        e.viewH = 360;
        e.startLayout("Map");
        for (int i = 0; i < 600; i++) {
            e.tick(DT);
            if (Values.num(e.globals.get("level_loading")) == 0.0
                    && !e.data.types.get(172).live.isEmpty()
                    && !e.data.types.get(184).live.isEmpty()) {
                break;
            }
        }
        return e;
    }

    private static String runScenario() throws Exception {
        Engine e = bootMap();
        GameData.Inst pb = e.data.types.get(184).live.get(0);
        double tx = pb.x + 120.0, ty = pb.y;

        GameData.Inst tent = e.create(e.data.types.get(391), pb.layer.name, tx, ty);
        tent.vars[0] = 100.0;
        tent.collisionsEnabled = true;

        GameData.Type skinType = e.data.types.get(941).members.get(0);
        GameData.Inst skin = e.create(skinType, pb.layer.name, tx - 42.0, ty);
        skin.vars[0] = 100.0;

        GameData.Inst eye = e.create(e.data.types.get(247), pb.layer.name, tx - 42.0, ty);
        eye.vars[2] = (double) skin.uid;
        skin.vars[1] = (double) eye.uid;
        double[] ts = eye.beh.get("Turret");
        if (ts == null || ts.length < 16) { ts = ts == null ? new double[16] : Arrays.copyOf(ts, 16); eye.beh.put("Turret", ts); }
        ts[8] = 1.0;
        ts[9] = (double) tent.uid;
        double[] bs = eye.beh.get("attack");
        if (bs == null) { bs = new double[12]; eye.beh.put("attack", bs); }
        bs[5] = 1.0;
        bs[0] = 90.0;
        bs[3] = 1.0;
        bs[6] = 0.0;
        eye.angle = 0.0;
        // Run Lib.bulletTick directly in a tight loop? No, check why eye died on tick 1: Zeds_common!
        // Use t714 or check what killed eye -> actually, Zeds_common kills t247 if its var[0] or var[1] is 0 or out of range? No, let's just print!
        for (int i = 0; i < 180; i++) e.tick(DT);

        if (eye.dead) throw new IllegalStateException("SETUP eye died prematurely");
        double hp = Values.num(tent.vars[0]);
        double dist = Math.hypot(eye.x - tent.x, eye.y - tent.y);
        String hash = String.format(Locale.US, "hp=%.0f|dist=%.1f", hp, dist);

        if (hp > 94.0 || dist > 45.0) {
            throw new AssertionError("BUG-004 reproduced (zombie flanked away from tent): " + hash);
        }
        return hash;
    }

    public static void main(String[] args) throws Exception {
        String h1 = runScenario();
        String h2 = runScenario();
        if (!h1.equals(h2)) {
            throw new AssertionError("Non-deterministic run: " + h1 + " vs " + h2);
        }
        System.out.println("PASS: " + h1 + " (run-twice identical)");
    }
}
