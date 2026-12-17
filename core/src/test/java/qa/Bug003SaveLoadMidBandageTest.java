package qa;

import com.minidayz.port.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * V2 headless reproducer for BUG-003:
 * Saving and loading mid-bandage (Wait(5.0s)) must preserve the pending Wait
 * so bleeding stops (t172.vars[22] == 0) and t172.vars[21] unlocks after 5s.
 */
public class Bug003SaveLoadMidBandageTest {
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

    private static String runScenario(boolean doSaveLoad) throws Exception {
        Engine e = bootMap();
        GameData.Inst pc = e.data.types.get(172).live.get(0);
        pc.vars[22] = 1.0; // SETUP: player is bleeding

        e.callFunction("item_activate", 26.0, 1.0); // Use 1 Rag -> Wait(5.0s)
        if (Values.num(pc.vars[21]) != 1.0 || Values.num(pc.vars[22]) != 1.0) {
            throw new IllegalStateException("Expected v21=1 and v22=1 after item_activate(26)");
        }

        if (doSaveLoad) {
            byte[] snap = e.saveStateBytes();
            e.loadStateBytes(snap);
        }

        for (int i = 0; i < 360; i++) e.tick(DT);

        GameData.Inst pcAfter = e.data.types.get(172).live.get(0);
        double lockAfter = Values.num(pcAfter.vars[21]);
        double bleedAfter = Values.num(pcAfter.vars[22]);
        String hash = String.format(Locale.US, "v21=%.0f|bleed=%.0f", lockAfter, bleedAfter);

        if (bleedAfter != 0.0 || lockAfter != 0.0) {
            throw new AssertionError("BUG-003 reproduced (mid-bandage Wait lost on Save/Load): " + hash);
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
