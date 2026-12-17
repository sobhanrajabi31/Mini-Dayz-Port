package qa;

import com.minidayz.port.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * V2 headless gameplay reproducer for BUG-002:
 * Saving and loading while a Wait()-guarded player action (t172.vars[21] == 1)
 * is in flight clears Engine.waits without resetting t172.vars[21], permanently
 * softlocking the player even after the 5s wait duration elapses.
 */
public class Bug002SaveLoadActionSoftlockTest {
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

    private static double[] layerToScreen(Engine e, GameData.Layer ly, double lx, double lyPos) {
        double[] tl = e.screenToLayer(ly, 0, 0);
        double[] br = e.screenToLayer(ly, e.viewW, e.viewH);
        double sx = (lx - tl[0]) * e.viewW / (br[0] - tl[0]);
        double sy = (lyPos - tl[1]) * e.viewH / (br[1] - tl[1]);
        return new double[]{ sx, sy };
    }

    private static double[] centerScreen(Engine e, GameData.Inst inst) {
        double cx = inst.x + (0.5 - inst.hx) * inst.w;
        double cy = inst.y + (0.5 - inst.hy) * inst.h;
        return layerToScreen(e, inst.layer, cx, cy);
    }

    private static void tapInst(Engine e, GameData.Inst inst) {
        double[] sc = centerScreen(e, inst);
        if (!e.hit(inst, sc[0], sc[1])) {
            throw new IllegalStateException("tapInst missed target type=" + inst.type.index);
        }
        e.touchDown(0, sc[0], sc[1]);
        e.tick(DT);
        e.touchUp(0, sc[0], sc[1]);
        e.tick(DT);
    }

    private static void dragInstTo(Engine e, GameData.Inst src, GameData.Inst dst) {
        double[] s0 = centerScreen(e, src);
        double[] s1 = centerScreen(e, dst);
        e.touchDown(0, s0[0], s0[1]);
        e.tick(DT);
        e.touchMove(0, s1[0], s1[1]);
        e.tick(DT);
        e.touchUp(0, s1[0], s1[1]);
        e.tick(DT);
        e.tick(DT);
    }

    private static GameData.Inst spawnGroundItemById(Engine e, GameData.Inst pb, int itemId) {
        GameData.Type fam912 = e.data.types.get(912);
        for (GameData.Type t : fam912.members) {
            Integer off = t.famVarOff.get(fam912);
            if (off == null) continue;
            GameData.Inst tmp = e.create(t, pb.layer.name, pb.x, pb.y);
            if (tmp != null && tmp.vars != null && off + 2 < tmp.vars.length && (int) Values.num(tmp.vars[off + 2]) == itemId) {
                tmp.vars[off + 1] = 1.0;
                return tmp;
            }
            if (tmp != null) e.destroy(tmp);
        }
        throw new IllegalStateException("Ground item id=" + itemId + " not found");
    }

    private static String runScenario(boolean doSaveLoad) throws Exception {
        Engine e = bootMap();
        GameData.Inst pc = e.data.types.get(172).live.get(0);
        GameData.Inst pb = e.data.types.get(184).live.get(0);

        // SETUP: equip 50%-condition M4 and spawn 1-use Weapon Cleaning Kit on ground
        GameData.Type gunType = e.data.types.get(45);
        int famOff909 = gunType.famVarOff.get(e.data.types.get(909));
        GameData.Inst gun = e.create(gunType, pb.layer.name, pb.x, pb.y);
        gun.vars[famOff909 + 6] = 50.0;
        pc.vars[2] = (double) gun.uid;
        pc.vars[1] = 1.0;
        e.callFunction("items_update");

        GameData.Inst gItem = spawnGroundItemById(e, pb, 36);
        for (int i = 0; i < 6; i++) e.tick(DT);

        // Real input 1: open inventory (t490)
        GameData.Inst invBtn = null;
        for (GameData.Inst in : e.data.types.get(490).live) {
            if (!in.dead && in.visible) { invBtn = in; break; }
        }
        tapInst(e, invBtn);
        for (int i = 0; i < 20; i++) e.tick(DT);

        // Real input 2: drag pickpile (t6) onto Firearm (t1)
        GameData.Inst pickSlot = null;
        for (GameData.Inst s : e.data.types.get(6).live) {
            if (!s.dead && s.visible && s.vars != null && s.vars.length > 17
                    && "pickpile".equals(Values.str(s.vars[0]))
                    && (int) Values.num(s.vars[17]) == gItem.uid) {
                pickSlot = s;
                break;
            }
        }
        GameData.Inst firearmSlot = null;
        for (GameData.Inst s : e.data.types.get(1).live) {
            if (!s.dead && s.visible && s.vars != null && s.vars.length > 0
                    && "Firearm".equals(Values.str(s.vars[0]))) {
                firearmSlot = s;
                break;
            }
        }
        firearmSlot.frame = 1;
        dragInstTo(e, pickSlot, firearmSlot);

        // Real input 3: tap "Use" (t283) -> triggers Wait(5.0s) with pc.vars[21] = 1.0
        GameData.Inst useBtn = null;
        for (GameData.Inst b : e.data.types.get(283).live) {
            if (!b.dead && b.visible && b.vars != null && b.vars.length >= 2
                    && "Use".equals(Values.str(b.vars[0]))
                    && (int) Values.num(b.vars[1]) == pickSlot.uid) {
                useBtn = b;
                break;
            }
        }
        tapInst(e, useBtn);
        if (Values.num(pc.vars[21]) != 1.0) {
            throw new IllegalStateException("Expected pc.vars[21]==1.0 during Wait(5), got " + pc.vars[21]);
        }

        if (doSaveLoad) {
            byte[] snap = e.saveStateBytes();
            e.loadStateBytes(snap);
        }

        // Tick 6.0s (360 frames)
        for (int i = 0; i < 360; i++) e.tick(DT);

        GameData.Inst pcAfter = e.data.types.get(172).live.get(0);
        double lockAfter = Values.num(pcAfter.vars[21]);
        double relMag = Values.num(e.globals.get("Reloading_mag"));
        double invRel = Values.num(e.globals.get("inventory_reloader"));
        String hash = String.format(Locale.US, "v21=%.0f|relMag=%.0f|invRel=%.0f", lockAfter, relMag, invRel);

        if (lockAfter != 0.0 || relMag != 0.0 || invRel != 0.0) {
            throw new AssertionError("BUG-002 reproduced (Save/Load action softlock): " + hash);
        }
        return hash;
    }

    public static void main(String[] args) throws Exception {
        String h1 = runScenario(true);
        String h2 = runScenario(true);
        if (!h1.equals(h2)) {
            throw new AssertionError("Non-deterministic run: " + h1 + " vs " + h2);
        }
        String ctrl = runScenario(false);
        System.out.println("PASS: saveLoadCase=" + h1 + " (run-twice identical) | control=" + ctrl);
    }
}
