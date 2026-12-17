package qa;

import com.minidayz.port.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * V2 headless gameplay reproducer for BUG-001:
 * Dragging a ground Weapon Cleaning Kit (id=36) onto an equipped 100%-condition
 * primary firearm and tapping "Use" (t283) destroys the ground item when
 * item_activate returns "lol" in Engine.handleGroundSubMenuTap.
 */
public class Bug001GroundUseDestroysItemTest {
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
            throw new IllegalStateException("tapInst missed target type=" + inst.type.index + " at (" + sc[0] + "," + sc[1] + ")");
        }
        e.touchDown(0, sc[0], sc[1]);
        e.tick(DT);
        e.touchUp(0, sc[0], sc[1]);
        e.tick(DT);
    }

    private static void dragInstTo(Engine e, GameData.Inst src, GameData.Inst dst) {
        double[] s0 = centerScreen(e, src);
        double[] s1 = centerScreen(e, dst);
        if (!e.hit(src, s0[0], s0[1])) {
            throw new IllegalStateException("dragInstTo missed src type=" + src.type.index);
        }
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
        throw new IllegalStateException("Ground item id=" + itemId + " not found in FAM_t912");
    }

    private static String runScenario(boolean repairControl) throws Exception {
        Engine e = bootMap();
        GameData.Inst pc = e.data.types.get(172).live.get(0);
        GameData.Inst pb = e.data.types.get(184).live.get(0);

        // SETUP: equip primary firearm t45 with 100% (bug) or 50% (control) condition
        GameData.Type gunType = e.data.types.get(45);
        GameData.Type fam909 = e.data.types.get(909);
        int famOff909 = gunType.famVarOff.get(fam909);
        GameData.Inst gun = e.create(gunType, pb.layer.name, pb.x, pb.y);
        gun.vars[famOff909 + 6] = repairControl ? 50.0 : 100.0;
        pc.vars[2] = (double) gun.uid;
        pc.vars[1] = 1.0;
        e.callFunction("items_update");

        // SETUP: spawn 1-use Weapon Cleaning Kit (id=36) on ground at player's feet
        GameData.Type fam912 = e.data.types.get(912);
        GameData.Inst gItem = spawnGroundItemById(e, pb, 36);
        int off = gItem.type.famVarOff.get(fam912);
        for (int i = 0; i < 6; i++) e.tick(DT);

        // Real input 1: open inventory by tapping backpack button (t490)
        GameData.Inst invBtn = null;
        for (GameData.Inst in : e.data.types.get(490).live) {
            if (!in.dead && in.visible) { invBtn = in; break; }
        }
        if (invBtn == null) throw new IllegalStateException("Inventory button t490 not found");
        tapInst(e, invBtn);
        for (int i = 0; i < 20; i++) e.tick(DT);

        // Real input 2: drag ground pickpile slot (t6) onto equipped Firearm slot (t1)
        GameData.Inst pickSlot = null;
        for (GameData.Inst s : e.data.types.get(6).live) {
            if (!s.dead && s.visible && s.vars != null && s.vars.length > 17
                    && "pickpile".equals(Values.str(s.vars[0]))
                    && (int) Values.num(s.vars[17]) == gItem.uid) {
                pickSlot = s;
                break;
            }
        }
        if (pickSlot == null) throw new IllegalStateException("pickpile slot t6 for gItem not found");

        GameData.Inst firearmSlot = null;
        for (GameData.Inst s : e.data.types.get(1).live) {
            if (!s.dead && s.visible && s.vars != null && s.vars.length > 0
                    && "Firearm".equals(Values.str(s.vars[0]))) {
                firearmSlot = s;
                break;
            }
        }
        if (firearmSlot == null) throw new IllegalStateException("Firearm slot t1 not found");
        firearmSlot.frame = 1; // SETUP: ensure Firearm slot reflects equipped weapon
        dragInstTo(e, pickSlot, firearmSlot);

        // Real input 3: tap "Use" sub-menu button (t283)
        GameData.Inst useBtn = null;
        for (GameData.Inst b : e.data.types.get(283).live) {
            if (!b.dead && b.visible && b.vars != null && b.vars.length >= 2
                    && "Use".equals(Values.str(b.vars[0]))
                    && (int) Values.num(b.vars[1]) == pickSlot.uid) {
                useBtn = b;
                break;
            }
        }
        if (useBtn == null) throw new IllegalStateException("Use button t283 not found");
        if (gun.dead) throw new IllegalStateException("SETUP gun died prematurely");
        tapInst(e, useBtn);
        e.tick(DT);
        e.tick(DT);

        String hash = String.format(Locale.US, "cond=%.0f|dead=%s|uses=%.0f",
                Values.num(gun.vars[famOff909 + 6]), gItem.dead, Values.num(gItem.vars[off + 1]));

        if (repairControl) {
            if (Values.num(gun.vars[famOff909 + 6]) != 75.0 || !gItem.dead) {
                throw new AssertionError("Control failed: expected cond=75 & gItem.dead=true, got " + hash);
            }
        } else {
            if (gItem.dead || Values.num(gItem.vars[off + 1]) != 1.0 || Values.num(gun.vars[famOff909 + 6]) != 100.0) {
                throw new AssertionError("BUG-001 reproduced: ground Weapon Cleaning Kit destroyed on 'lol' -> " + hash);
            }
        }
        return hash;
    }

    public static void main(String[] args) throws Exception {
        String h1 = runScenario(false);
        String h2 = runScenario(false);
        if (!h1.equals(h2)) {
            throw new AssertionError("Non-deterministic run: " + h1 + " vs " + h2);
        }
        String ctrl = runScenario(true);
        System.out.println("PASS: bugCase=" + h1 + " (run-twice identical) | control=" + ctrl);
    }
}
