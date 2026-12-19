package qa;

import com.minidayz.port.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Verifies BUG-005:
 * 1) Zombies investigating a deployed tent (t391) via b_warn stop next to it and damage it instead of bouncing away.
 * 2) Tent noice(..., 1000) staggers warn_zed for far zombies instead of marching all of them in lockstep.
 * 3) Duplicate touchDown(id) and pageVisibility(false) never leave stuck touches on attack button t498.
 */
public final class Bug005ZombieTentWarnAttackTest {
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
            e.tick(1.0 / 60.0);
            if (Values.num(e.globals.get("level_loading")) == 0.0) break;
        }
        return e;
    }

    public static void main(String[] args) throws Exception {
        Engine e = bootMap();

        // 1) Stuck-touch hardening
        e.touchDown(0, 100.0, 100.0);
        e.touchDown(0, 105.0, 105.0);
        if (e.touches.size() != 1) {
            throw new AssertionError("Expected 1 touch for same pointer id, got " + e.touches.size());
        }
        e.pageVisibility(false);
        if (!e.touches.isEmpty()) {
            throw new AssertionError("Expected touches cleared on pageVisibility(false), got " + e.touches.size());
        }

        // 2) Create a spawner (t207) and zombie (t247) 420px from player so Turret doesn't lock onto player
        GameData.Inst pb = e.data.types.get(184).live.get(0);
        GameData.Inst sp = e.create(e.data.types.get(207), "zed_resp", pb.x + 420.0, pb.y);
        GameData.Inst zed = e.create(e.data.types.get(247), "zed_resp", pb.x + 420.0, pb.y);
        zed.vars[1] = (double) sp.uid;

        GameData.Inst tent = e.create(e.data.types.get(391), "Items_on_ground", zed.x + 28.0, zed.y);
        tent.vars[0] = 300.0;
        double startHp = Values.num(tent.vars[0]);

        int skinUid = (int) Values.num(zed.vars[2]);
        if (skinUid <= 0) throw new AssertionError("Expected auto-created skin t941 in zed.vars[2], got " + skinUid);

        e.callFunction("warn_zed", (double) skinUid, tent.x, tent.y, 0.0, 1.0);

        for (int i = 0; i < 45; i++) {
            e.tick(0.05);
        }

        if (zed.dead) throw new AssertionError("Zombie died unexpectedly during tent test");
        double dist = Math.hypot(zed.x - tent.x, zed.y - tent.y);
        double endHp = Values.num(tent.vars[0]);
        if (dist > 60.0) {
            throw new AssertionError("Zombie bounced away from tent under b_warn: dist=" + dist);
        }
        if (endHp >= startHp) {
            throw new AssertionError("Expected tent HP to decrease from " + startHp + ", got " + endHp);
        }

        // 3) Staggered tent noice: create 3 far zombies 250px away and verify not all enable b_warn on tick 0
        double[] offs = { 0.0, 40.0, -40.0 };
        GameData.Inst[] farZeds = new GameData.Inst[3];
        for (int k = 0; k < 3; k++) {
            GameData.Inst fz = e.create(e.data.types.get(247), "zed_resp", tent.x + 250.0, tent.y + offs[k]);
            fz.vars[1] = (double) sp.uid;
            fz.vars[0] = 0.0;
            fz.vars[3] = 0.0;
            fz.vars[4] = 0.0;
            farZeds[k] = fz;
        }
        e.callFunction("noice", tent.x, tent.y, 1000.0);
        int immediateEnabled = 0;
        for (int k = 0; k < 3; k++) {
            double[] bw = farZeds[k].beh.get("b_warn");
            if (bw != null && bw.length > 5 && bw[5] != 0.0) immediateEnabled++;
        }
        if (immediateEnabled == 3) {
            throw new AssertionError("Expected tent noice to stagger warn_zed, but all 3 enabled b_warn immediately");
        }
        for (int i = 0; i < 45; i++) e.tick(0.05);
        boolean anyMoved = false;
        for (int k = 0; k < 3; k++) {
            if (Math.hypot(farZeds[k].x - (tent.x + 250.0), farZeds[k].y - (tent.y + offs[k])) > 1.0) {
                anyMoved = true;
                break;
            }
        }
        if (!anyMoved) {
            throw new AssertionError("Expected staggered tent noice queue to drain and move zombies");
        }

        System.out.println("PASS Bug005ZombieTentWarnAttackTest: dist=" + String.format("%.1f", dist)
                + ", tentHp=" + startHp + "->" + endHp);
    }
}
