package com.minidayz.port;

import com.minidayz.port.EventModel.*;
import java.util.*;

/**
 * Executes the exported Construct 2 event sheets (phase 3).
 * Semantics follow the original runtime: selected-object lists (SOL) that conditions narrow and sub-events inherit,
 * triggers, "else", "wait", functions and a death row that is emptied after every top-level event.
 */
public final class Engine {
    public final GameData data; public final EventModel ev; public final String[] fn;
    public GameData.Layout layout;
    public double scrollX, scrollY, time, dt; public int tickCount;
    public double viewW, viewH;                       // visible area in layout units
    public final Map<String, Object> globals = new HashMap<String, Object>();
    public final Map<String, Integer> missing = new TreeMap<String, Integer>();   // functions the engine does not know yet
    public final List<String> trace = new ArrayList<String>();
    public final Lib lib = new Lib(this);
    /** Read-only access to the bundled game files (set by the host app). */
    public interface Assets { String readText(String path); }
    public Assets assets;
    public Runnable onExit;
    public void requestExit() { if (onExit != null) onExit.run(); }
    public void backButton() {
        if (layout != null && layout.name.equals("Menu") && isMenuOverlayVisible() && Values.num(globals.get("switching")) == 0) {
            String sec = Values.str(globals.get("menu_section"));
            if (sec.equalsIgnoreCase("character") || sec.equalsIgnoreCase("achievements")) menuOverlayClosing = true;
        }
        fire(typeOfPlugin(Lib.PL_BROWSER), "Browser.cnds.OnBackButton", null);
    }
    public void pageVisibility(boolean visible) {
        if (!visible) { touches.clear(); stickTouch = -1; }
        fire(typeOfPlugin(Lib.PL_BROWSER), visible ? "Browser.cnds.OnPageVisible" : "Browser.cnds.OnPageHidden", null);
    }
    final List<Object[]> queued = new ArrayList<Object[]>();         // triggers delivered at the start of the next tick
    final Deque<Loop> loops = new ArrayDeque<Loop>();
    /** A looping condition (Repeat, For, ForEach, While, XML ForEach...). */
    public abstract static class Loop { public int index = -1; public String name; public abstract boolean next(); public void iterEnd() {} }

    /** Port build revision displayed on the Main Menu (incremented with every update). */
    public static final String PORT_VERSION = "1.2.13-test";
    public static final int BTN_SHOW_FPS = 9901;
    static final List<GameData.Inst> EMPTY_SOL = Collections.emptyList();
    private static final Object[] EMPTY_ARGS = new Object[0];
    public volatile boolean showFps;
    public static final String MENU_COPYRIGHT = "Mini DAYZ © Bohemia Interactive  •  Android Java Port";
    private GameData.Inst menuCreditInst;
    private boolean unlocksCurrentDisabled, unlocksCharsAligned, menuOverlayClosing;
    private double menuOverlayAlpha = 0.0;
    private int lastReloadFullTick = -10, lastReloadNoAmmoTick = -10;
    public static final int K_NONE = 0, K_BULLET = 1, K_FADE = 2, K_EIGHTDIR = 3, K_PIN = 4, K_SCROLLTO = 5, K_DRAG = 6, K_DESTROYOUT = 7, K_SOLID = 8, K_BOUND = 9, K_CAR = 10, K_FLASH = 11, K_ROTATE = 12, K_SIN = 13, K_ANCHOR = 14, K_TIMER = 15, K_TURRET = 16;
    final List<GameData.Type> tickTypes = new ArrayList<GameData.Type>(), pinTypes = new ArrayList<GameData.Type>(), animTypes = new ArrayList<GameData.Type>();
    final List<GameData.Type> dragTypes = new ArrayList<GameData.Type>(), particleTypes = new ArrayList<GameData.Type>();
    final List<Object[]> scrollTypes = new ArrayList<Object[]>();                 // {type, behaviour name}
    final Map<Integer, GameData.Inst> uidMap = new HashMap<Integer, GameData.Inst>();
    final Map<String, String> lowerCache = new HashMap<String, String>();
    String lower(String x) { String r = lowerCache.get(x); if (r == null) { r = x.toLowerCase(); lowerCache.put(x, r); } return r; }
    final Map<String, Sheet> sheets = new HashMap<String, Sheet>();
    final List<Sheet> active = new ArrayList<Sheet>();
    final Map<String, List<Trig>> triggers = new HashMap<String, List<Trig>>();
    private final Map<String, List<Trig>> fnIndex = new HashMap<String, List<Trig>>();
    final Deque<Map<String, Object>> scopes = new ArrayDeque<Map<String, Object>>();
    final List<Wait> waits = new ArrayList<Wait>();
    private final Map<Event, Integer> eventToId = new IdentityHashMap<Event, Integer>();
    private final List<Event> idToEvent = new ArrayList<Event>();
    final List<GameData.Inst> deathRow = new ArrayList<GameData.Inst>();
    private final Set<GameData.Inst> deathRowSet = Collections.newSetFromMap(new IdentityHashMap<GameData.Inst, Boolean>());
    final Map<GameData.Type, GameData.Inst> defaults = new HashMap<GameData.Type, GameData.Inst>();
    final Map<String, Boolean> groupState = new HashMap<String, Boolean>();      // runtime overrides (lower-case name)
    final Map<String, Boolean> groupInitial = new HashMap<String, Boolean>();    // initial state from the event sheets
    private final Map<String, Integer> groupIds = new HashMap<String, Integer>();
    private boolean[] groupActive = new boolean[128];
    private boolean[] groupInitArr = new boolean[128];
    private int groupCount;
    private GameData.Layer lyBuildings, lyBuildingsBg, lyBuildingsBaseTop, lyItemsOnGround, lyRain, lyGuiElements, lyMenuElements, lyUpdateElements, lyAchieves, lyTest;
    private void cacheLayoutLayers() {
        lyBuildings = lyBuildingsBg = lyBuildingsBaseTop = lyItemsOnGround = lyRain = lyGuiElements = lyMenuElements = lyUpdateElements = lyAchieves = lyTest = null;
        if (layout == null) return;
        for (int k = 0, n = layout.layers.size(); k < n; k++) {
            GameData.Layer l = layout.layers.get(k);
            String nm = l.name;
            if (nm.equalsIgnoreCase("Buildings")) lyBuildings = l;
            else if (nm.equalsIgnoreCase("Buildings_bg")) lyBuildingsBg = l;
            else if (nm.equalsIgnoreCase("Buildings_base_top")) lyBuildingsBaseTop = l;
            else if (nm.equalsIgnoreCase("items_on_ground")) lyItemsOnGround = l;
            else if (nm.equalsIgnoreCase("Rain")) lyRain = l;
            else if (nm.equalsIgnoreCase("GUI_elements")) lyGuiElements = l;
            else if (nm.equalsIgnoreCase("menu_elements")) lyMenuElements = l;
            else if (nm.equalsIgnoreCase("update_elements")) lyUpdateElements = l;
            else if (nm.equalsIgnoreCase("achieves")) lyAchieves = l;
            else if (nm.equalsIgnoreCase("test")) lyTest = l;
        }
    }
    private int getOrCreateGroupId(String lowerName) {
        Integer id = groupIds.get(lowerName);
        if (id != null) return id;
        int nid = groupCount++;
        if (nid >= groupActive.length) {
            int cap = groupActive.length * 2;
            groupActive = Arrays.copyOf(groupActive, cap);
            groupInitArr = Arrays.copyOf(groupInitArr, cap);
        }
        groupIds.put(lowerName, nid);
        return nid;
    }
    private void syncGroupArrayFromMaps() {
        System.arraycopy(groupInitArr, 0, groupActive, 0, groupCount);
        for (Map.Entry<String, Boolean> en : groupState.entrySet()) {
            int id = getOrCreateGroupId(en.getKey());
            groupActive[id] = Boolean.TRUE.equals(en.getValue());
        }
    }
    private void resetCondCaches(List<Event> evs) {
        for (int k = 0, n = evs.size(); k < n; k++) {
            Event e = evs.get(k);
            if (e.kind != EventModel.EV_BLOCK) continue;
            for (int i = 0, cn = e.conds.size(); i < cn; i++) {
                Cnd c = e.conds.get(i);
                c.nextEveryTime = Double.NaN;
                c.lastTriggerTick = -10;
            }
            if (!e.subs.isEmpty()) resetCondCaches(e.subs);
        }
    }
    String pendingLayout; int nextUid = 1000000; boolean elseRan;
    public Map<String, Integer> fnCalls;                                 // debugging: how often each function was called
    /** Calls a game function by name (like the Function plugin's Call function action). */
    private static final class PendingTentWarn { double fireAt; Object[] args; PendingTentWarn(double f, Object[] a) { fireAt = f; args = a; } }
    private final List<PendingTentWarn> tentWarnQueue = new ArrayList<PendingTentWarn>();
    private boolean inTentNoice;
    private boolean isTentNoiceCall(Object[] args) {
        if (layout == null || !layout.name.equals("Map") || args == null || args.length < 3 || Values.num(args[2]) < 900.0 || data.types.size() <= 391) return false;
        double nx = Values.num(args[0]), ny = Values.num(args[1]);
        List<GameData.Inst> tents = data.types.get(391).live;
        for (int k = 0, n = tents.size(); k < n; k++) {
            GameData.Inst t = tents.get(k);
            if (!t.dead && Math.hypot(t.x - nx, t.y - ny) <= 24.0) return true;
        }
        return false;
    }
    public void callFunction(String name, Object... args) { invokeFunction(typeOfPlugin(Lib.PL_FUNCTION), name, args); }
    public final List<GameData.Type> solidTypes = new ArrayList<GameData.Type>();   // object types with the Solid behaviour
    public double shakeMag, shakeStart, shakeEnd; public int shakeMode;      // scrollto.Shake
    public AudioOut audio;                                              // sound output of the platform (null = silent)
    public double timeScale = 1;                                       // System: Set time scale
    String pendingSave, pendingLoad;
    public interface StateStore { void put(String slot, byte[] data); byte[] get(String slot); }
    public StateStore stateStore;
    // trigger / evaluation context
    Object[] trigPayload; GameData.Inst trigInst; Cnd trigCnd;
    int ownerType = -1, solIndex;
    static final class FuncFrame { final Object[] args; Object retVal = 0.0; Object lastChildRetVal = 0.0; FuncFrame(Object[] a) { args = a; } }
    final Deque<FuncFrame> funcStack = new ArrayDeque<FuncFrame>();
    Object topReturnValue = 0.0;
    Object[] currentCallArgs() { FuncFrame f = funcStack.peek(); return f == null ? null : f.args; }
    void setCurrentReturnValue(Object v) { FuncFrame f = funcStack.peek(); if (f != null) f.retVal = v; else topReturnValue = v; }
    Object getLastReturnValue() { FuncFrame f = funcStack.peek(); return f != null ? f.lastChildRetVal : topReturnValue; }
    void invokeFunction(int fnObjType, String name, Object[] args) {
        // Special Game Modes are deferred until the core Survival base is complete
        if (layout != null && layout.name.equals("Menu") && "menu_draw_new_game_gamemode".equalsIgnoreCase(name)) {
            callFunction("menu_draw_new");
            return;
        }
        // Prevent delayed startup/loader timers (e.g. Tutorial_map_finished Wait(1)) from spawning Main Menu buttons behind an open Achievements/Characters/Weapons overlay
        if (layout != null && layout.name.equals("Menu") && "menu_draw_main".equalsIgnoreCase(name) && isMenuOverlayVisible()) {
            return;
        }
        // Hide in-game pause menu immediately when clear_pause_menu is called (avoid 0.1s empty menu panel flash while Wait(0.1) absorbs tap)
        if (layout != null && layout.name.equals("Map") && "clear_pause_menu".equalsIgnoreCase(name)) {
            int[] pauseTypes = { 654, 408, 633, 846, 431, 720, 721, 623 };
            for (int ti = 0; ti < pauseTypes.length; ti++) {
                List<GameData.Inst> pl = data.types.get(pauseTypes[ti]).live;
                for (int k = 0, n = pl.size(); k < n; k++) {
                    GameData.Inst pi = pl.get(k);
                    if (!pi.dead && pi.layer != null && (pi.layer.name.equalsIgnoreCase("GUI_elements")
                            || pi.layer.name.equalsIgnoreCase("GUI_overs") || pi.layer.name.equalsIgnoreCase("GUI")
                            || pi.layer.name.equalsIgnoreCase("test"))) {
                        pi.visible = false;
                    }
                }
            }
        }
        // Track Map/Notebook Pad lifecycle directly (Draw_pad waits 0.1s before calling Pad_load_page, while its caller sets Pad_on=1 immediately)
        boolean inPlayLayout = layout != null && (layout.name.equals("Map") || layout.name.equals("Tutorial"));
        if (inPlayLayout && "Check_ammo_inventory".equalsIgnoreCase(name) && args != null && args.length > 0) {
            int ammoId = (int) Values.num(args[0]);
            GameData.Inst pc = firstLive(172);
            GameData.Inst wpn = getActiveHeldWeapon(pc);
            int maxMag = getActiveHeldWeaponMaxMag(pc);
            if (wpn != null && maxMag > 0 && wpn.vars != null && wpn.vars.length > 3 && Values.num(wpn.vars[3]) >= maxMag) {
                if (lastReloadFullTick != tickCount) {
                    lastReloadFullTick = tickCount;
                    logLocalizedClient(32, 255, 255, 255);
                }
                return;
            }
            if (ammoId == 51) {
                if (!inventoryHasItem(pc, 51)) {
                    if (inventoryHasItem(pc, 52)) return;
                    lastReloadNoAmmoTick = tickCount;
                }
            } else if (ammoId == 52) {
                if (Values.num(globals.get("Reloading_mag")) != 0
                        || lastReloadFullTick == tickCount
                        || lastReloadNoAmmoTick == tickCount) {
                    return;
                }
            }
        }
        if (inPlayLayout) {
            if ("Draw_pad".equalsIgnoreCase(name)) {
                padPageLoaded = false;
                padCloseAnim = 0.0;
            } else if ("Clear_pad".equalsIgnoreCase(name)) {
                padPageLoaded = false;
                padCloseAnim = 0.0;
                hideMinimapPlayerMarker();
            }
        }
        if (inTentNoice && "warn_zed".equalsIgnoreCase(name) && args != null && args.length >= 5) {
            GameData.Inst inst0 = byUid((int) Values.num(args[0]));
            double tx = Values.num(args[1]), ty = Values.num(args[2]);
            if (inst0 == null || inst0.dead || Math.hypot(inst0.x - tx, inst0.y - ty) > 48.0) {
                tentWarnQueue.add(new PendingTentWarn(time + Math.random() * 1.8, Arrays.copyOf(args, args.length)));
                return;
            }
        }
        FuncFrame frame = new FuncFrame(args);
        funcStack.push(frame);
        boolean prevTentNoice = inTentNoice;
        if ("noice".equalsIgnoreCase(name) && isTentNoiceCall(args)) inTentNoice = true;
        try {
            fire(fnObjType, "Function.cnds.OnFunction", null, name);
            if (inPlayLayout && ("item_activate".equalsIgnoreCase(name) || "item_activate2".equalsIgnoreCase(name))) {
                syncWeaponInvariants();
        spawnTentTestItem();
            } else if (inPlayLayout && "Pad_load_page".equalsIgnoreCase(name)) {
                padPageLoaded = true;
            } else if (layout != null && layout.name.equals("Menu") && "menu_draw_options".equalsIgnoreCase(name)) {
                injectMenuShowFpsButton();
            } else if (inPlayLayout && "Options".equalsIgnoreCase(name)) {
                injectPauseShowFpsButton();
            }
        } finally {
            inTentNoice = prevTentNoice;
            funcStack.pop();
            FuncFrame parent = funcStack.peek();
            if (parent != null) parent.lastChildRetVal = frame.retVal;
            else topReturnValue = frame.retVal;
        }
    }
    EventModel.Event curEvent; int curActIndex;
    /** Optional profiler: inclusive nanoseconds and call counts per function name (desktop tooling). */
    public Map<String, long[]> prof;
    private void profAdd(String name, long t0) { long[] r = prof.get(name); if (r == null) { r = new long[2]; prof.put(name, r); } r[0] += System.nanoTime() - t0; r[1]++; }

    // ---------------------------------------------------------------- touch input (screen coordinates in layout units / dp)
    public static final class TouchPt { public int id; public double x, y, sx, sy, t0, time; public boolean tap = true; public int index; }
    public final List<TouchPt> touches = new ArrayList<TouchPt>();
    public TouchPt lastTouch; double lastTapTime = -10, lastTapX, lastTapY; int touchCounter;
    public double mouseX, mouseY;

    public void touchDown(int id, double sx, double sy) {
        for (int k = touches.size() - 1; k >= 0; k--) if (touches.get(k).id == id) touches.remove(k);
        TouchPt t = new TouchPt(); t.id = id; t.x = sx; t.y = sy; t.sx = sx; t.sy = sy; t.t0 = time; t.index = touches.size(); touches.add(t); lastTouch = t;
        mouseX = sx; mouseY = sy;
        // Handle native Show FPS toggle button in Main Menu Options and In-Game Pause/Options
        if (layout != null && data.types.size() > 623) {
            List<GameData.Inst> fpsBtns = data.types.get(623).live;
            for (int k = 0; k < fpsBtns.size(); k++) {
                GameData.Inst b = fpsBtns.get(k);
                if (b.dead || !b.visible || b.opacity <= 0.15) continue;
                int bid = (b.vars != null && b.vars.length > 0) ? (int) Values.num(b.vars[0]) : -1;
                if (bid == BTN_SHOW_FPS && hit(b, sx, sy)) {
                    toggleShowFps();
                    t.tap = false;
                    return;
                }
            }
        }
        // Block disabled Main Menu buttons & prevent click-through onto hidden menu_elements while Achievements/Characters/Weapons is open
        // Iterate live instances directly (not picked/SOL, which may be stale between ticks)
        if (layout != null && layout.name.equals("Menu")) {
            boolean overlayVis = isMenuOverlayVisible();
            boolean switchingNow = Values.num(globals.get("switching")) != 0;
            // Ignore rapid taps on Close X (t656) while a transition is still running (prevents menu_achieves_open race that spawns Main Menu behind Achievements)
            if (switchingNow) {
                List<GameData.Inst> xBtns = data.types.get(656).live;
                for (int k = 0; k < xBtns.size(); k++) {
                    if (hit(xBtns.get(k), sx, sy)) {
                        t.tap = false;
                        return;
                    }
                }
            }
            if (overlayVis) {
                for (int k = 0; k < layout.layers.size(); k++) {
                    GameData.Layer ly = layout.layers.get(k);
                    if (ly.name.equalsIgnoreCase("menu_elements")) { ly.visible = false; break; }
                }
            }
            List<GameData.Inst> mBtns = data.types.get(623).live;
            for (int k = 0; k < mBtns.size(); k++) {
                GameData.Inst b = mBtns.get(k);
                if (!hit(b, sx, sy)) continue;
                int bid = (b.vars != null && b.vars.length > 0) ? (int) Values.num(b.vars[0]) : -1;
                boolean onMenuEl = b.layer != null && b.layer.name.equalsIgnoreCase("menu_elements");
                if (bid == 1001 || (unlocksCurrentDisabled && bid == 228) || (onMenuEl && b.opacity <= 0.15)) {
                    t.tap = false;
                    return;
                }
            }
        }
        List<GameData.Inst> subHits = (layout != null && layout.name.equals("Map")) ? hits(data.types.get(283), sx, sy) : null;
        boolean hitSubMenu = subHits != null && !subHits.isEmpty();
        floatStickDown(id, sx, sy);
        if (!hitSubMenu) lib.dragDown(id, sx, sy);
        if (hitSubMenu && handleGroundSubMenuTap(subHits)) {
            t.tap = false;
            return;
        }
        fire(typeOfPlugin(11), "Touch.cnds.OnTouchObject", null, (double) id);
        if (hitSubMenu) t.tap = false; // prevent finger-up tap from re-opening an empty sub_menu_title on the slot underneath
        if (layout != null && (layout.name.equals("Map") || layout.name.equals("Tutorial")) && data.types.size() > 515) {
            GameData.Inst rBtn = firstLive(515);
            if (rBtn != null && rBtn.visible && hit(rBtn, sx, sy)) {
                GameData.Inst pc = firstLive(172);
                if (pc != null && pc.vars != null && pc.vars.length > 26
                        && (int) Values.num(pc.vars[3]) == 1 && (int) Values.num(pc.vars[1]) == 14
                        && Values.num(pc.vars[21]) == 0 && Values.num(pc.vars[26]) == 0
                        && Values.num(globals.get("Building_mode")) == 0
                        && Values.num(globals.get("Reloading_mag")) == 0) {
                    callFunction("Check_ammo_inventory", 58.0);
                }
            }
        }
        int mt = typeOfPlugin(Lib.PL_MOUSE);
        if (mt >= 0) {
            fire(mt, "Mouse.cnds.OnAnyClick", null, 0.0, 0.0);
            fire(mt, "Mouse.cnds.OnObjectClicked", null, 0.0, 0.0);
        }
    }
    public void touchMove(int id, double sx, double sy) {
        mouseX = sx; mouseY = sy;
        for (TouchPt t : touches) if (t.id == id) { t.x = sx; t.y = sy; lastTouch = t; if (Math.hypot(sx - t.sx, sy - t.sy) > 15) t.tap = false; }
        lib.dragMove(id, sx, sy);
    }
    public void touchUp(int id, double sx, double sy) {
        mouseX = sx; mouseY = sy;
        for (TouchPt t : new ArrayList<TouchPt>(touches)) if (t.id == id) {
            t.x = sx; t.y = sy; lastTouch = t;
            lib.dragMove(id, sx, sy); lib.updatePins(); lib.dragUp(id);
            if (id == stickTouch) stickTouch = -1;
            boolean tap = t.tap && time - t.t0 < 0.5 && Math.hypot(sx - t.sx, sy - t.sy) <= 15;
            int tt = typeOfPlugin(11);
            if (tap) {
                if (layout != null && layout.name.equals("Menu") && isMenuOverlayVisible() && Values.num(globals.get("switching")) == 0) {
                    List<GameData.Inst> xBtns = data.types.get(656).live;
                    for (int k = 0; k < xBtns.size(); k++) {
                        if (hit(xBtns.get(k), sx, sy)) { menuOverlayClosing = true; break; }
                    }
                }
                fire(tt, "Touch.cnds.OnTapGesture", null, (double) id);
                fire(tt, "Touch.cnds.OnTapGestureObject", null, (double) id);
                if (time - lastTapTime < 0.5 && Math.hypot(sx - lastTapX, sy - lastTapY) < 40) {
                    fire(tt, "Touch.cnds.OnDoubleTapGestureObject", null, (double) id);
                    int mt = typeOfPlugin(Lib.PL_MOUSE);
                    if (mt >= 0) fire(mt, "Mouse.cnds.OnObjectClicked", null, 0.0, 1.0);
                }
                lastTapTime = time; lastTapX = sx; lastTapY = sy;
            }
            fire(tt, "Touch.cnds.OnNthTouchEnd", null, (double) id, (double) t.index);
            touches.remove(t);
        }
    }

    // ------------------------------------------------------------------ save / load state (System: SaveState / LoadState)
    static void putVal(java.io.DataOutputStream o, Object v) throws java.io.IOException {
        if (v instanceof String) { o.writeByte(1); o.writeUTF((String) v); } else { o.writeByte(0); o.writeDouble(Values.num(v)); }
    }
    static Object getVal(java.io.DataInputStream in) throws java.io.IOException { return in.readByte() == 1 ? (Object) in.readUTF() : (Object) in.readDouble(); }
    private static void putStr(java.io.DataOutputStream o, String s) throws java.io.IOException { o.writeBoolean(s != null); if (s != null) o.writeUTF(s); }
    private static String getStr(java.io.DataInputStream in) throws java.io.IOException { return in.readBoolean() ? in.readUTF() : null; }

    private void writeInst(java.io.DataOutputStream o, GameData.Inst i) throws java.io.IOException {
        o.writeInt(i.type.index); o.writeInt(i.uid);
        o.writeDouble(i.x); o.writeDouble(i.y); o.writeDouble(i.w); o.writeDouble(i.h); o.writeDouble(i.angle); o.writeDouble(i.opacity);
        o.writeBoolean(i.visible); o.writeBoolean(i.collisionsEnabled); putStr(o, i.anim); o.writeInt(i.frame); o.writeDouble(i.animAcc); o.writeDouble(i.animSpeed); o.writeBoolean(i.animStopped);
        o.writeInt(i.vars.length); for (Object v : i.vars) putVal(o, v);
        o.writeInt(i.beh.size()); for (Map.Entry<String, double[]> b : i.beh.entrySet()) { o.writeUTF(b.getKey()); o.writeInt(b.getValue().length); for (double d : b.getValue()) o.writeDouble(d); }
        putStr(o, i.text); putStr(o, i.font); putStr(o, i.color); o.writeInt(i.halign); o.writeInt(i.valign); o.writeInt(i.lineOffset);
        o.writeBoolean(i.tiles != null); if (i.tiles != null) { o.writeInt(i.mapW); o.writeInt(i.mapH); o.writeInt(i.tiles.length); for (int t : i.tiles) o.writeInt(t); }
        o.writeInt(i.partners == null ? 0 : i.partners.size()); if (i.partners != null) for (GameData.Inst p : i.partners) o.writeInt(p.uid);
        lib.saveExtra(o, i);
    }
    private GameData.Inst readInst(java.io.DataInputStream in, List<int[]> partnerUids, List<GameData.Inst> order, boolean v2) throws java.io.IOException {
        GameData.Type t = data.types.get(in.readInt()); int uid = in.readInt();
        GameData.Inst tpl = defaults.get(t); GameData.Inst i;
        if (tpl != null) i = tpl.copy(); else { i = new GameData.Inst(); i.type = t; }
        i.uid = uid; i.dead = false; i.textCache = null; i.partners = null; i.acache = null; i.afr = null;
        i.x = in.readDouble(); i.y = in.readDouble(); i.w = in.readDouble(); i.h = in.readDouble(); i.angle = in.readDouble(); i.opacity = in.readDouble();
        i.visible = in.readBoolean(); i.collisionsEnabled = v2 ? in.readBoolean() : true; i.anim = getStr(in); i.frame = in.readInt(); i.animAcc = in.readDouble(); i.animSpeed = in.readDouble(); i.animStopped = in.readBoolean();
        int nv = in.readInt(); i.vars = new Object[nv]; for (int k = 0; k < nv; k++) i.vars[k] = getVal(in);
        int nb = in.readInt(); i.beh = new HashMap<String, double[]>(); for (int k = 0; k < nb; k++) { String nm = in.readUTF(); double[] d = new double[in.readInt()]; for (int q = 0; q < d.length; q++) d[q] = in.readDouble(); i.beh.put(nm, d); }
        i.text = getStr(in); i.font = getStr(in); i.color = getStr(in); i.halign = in.readInt(); i.valign = in.readInt(); i.lineOffset = in.readInt();
        if (in.readBoolean()) { i.mapW = in.readInt(); i.mapH = in.readInt(); i.tiles = new int[in.readInt()]; for (int k = 0; k < i.tiles.length; k++) i.tiles[k] = in.readInt(); }
        int np = in.readInt(); int[] pu = new int[np]; for (int k = 0; k < np; k++) pu[k] = in.readInt(); partnerUids.add(pu); order.add(i);
        lib.loadExtra(in, i);
        return i;
    }
    public byte[] saveStateBytes() throws java.io.IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream o = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.util.zip.GZIPOutputStream(bo), 1 << 16));
        o.writeInt(0x4D445A34); o.writeUTF(layout.name);
        o.writeDouble(scrollX); o.writeDouble(scrollY); o.writeDouble(time); o.writeInt(nextUid); o.writeDouble(timeScale); o.writeBoolean(elseRan);
        o.writeInt(globals.size()); for (Map.Entry<String, Object> g : globals.entrySet()) { o.writeUTF(g.getKey()); putVal(o, g.getValue()); }
        o.writeInt(groupState.size()); for (Map.Entry<String, Boolean> g : groupState.entrySet()) { o.writeUTF(g.getKey()); o.writeBoolean(g.getValue()); }
        o.writeInt(layout.layers.size());
        Set<GameData.Inst> placed = Collections.newSetFromMap(new IdentityHashMap<GameData.Inst, Boolean>());
        for (GameData.Layer y : layout.layers) {
            o.writeUTF(y.name); o.writeBoolean(y.visible); o.writeDouble(y.opacity); o.writeDouble(y.scale);
            List<GameData.Inst> l = new ArrayList<GameData.Inst>(); for (GameData.Inst i : y.insts) if (!i.dead && !i.type.isFamily && placed.add(i)) l.add(i);
            o.writeInt(l.size()); for (GameData.Inst i : l) writeInst(o, i);
        }
        List<GameData.Inst> rest = new ArrayList<GameData.Inst>();
        for (GameData.Type t : data.types) if (!t.isFamily && !Lib.isSingleton(t.plugin)) for (GameData.Inst i : t.live) if (!i.dead && !placed.contains(i)) rest.add(i);
        o.writeInt(rest.size()); for (GameData.Inst i : rest) writeInst(o, i);
        lib.saveBehLists(o);
        o.writeInt(waits.size());
        for (int wi = 0; wi < waits.size(); wi++) {
            Wait w = waits.get(wi);
            Integer eid = eventToId.get(w.e);
            o.writeInt(eid == null ? -1 : eid);
            o.writeDouble(w.until);
            o.writeInt(w.nextAct);
            o.writeInt(w.sol.size());
            for (Map.Entry<GameData.Type, List<GameData.Inst>> en : w.sol.entrySet()) {
                o.writeInt(en.getKey().index);
                List<GameData.Inst> lst = en.getValue();
                o.writeInt(lst.size());
                for (int li = 0; li < lst.size(); li++) o.writeInt(lst.get(li).uid);
            }
            o.writeBoolean(w.scope != null);
            if (w.scope != null) {
                o.writeInt(w.scope.size());
                for (Map.Entry<String, Object> en : w.scope.entrySet()) {
                    o.writeUTF(en.getKey()); putVal(o, en.getValue());
                }
            }
        }
        o.close(); return bo.toByteArray();
    }
    public void loadStateBytes(byte[] b) throws java.io.IOException {
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(b)), 1 << 16));
        int magic = in.readInt(); if (magic != 0x4D445A31 && magic != 0x4D445A32 && magic != 0x4D445A33 && magic != 0x4D445A34) throw new java.io.IOException("bad save"); boolean v2 = magic >= 0x4D445A32; boolean v3 = magic >= 0x4D445A33; boolean v4 = magic >= 0x4D445A34;
        String lname = in.readUTF(); GameData.Layout src = data.layout(lname); if (src == null) throw new java.io.IOException("layout " + lname);
        double sx = in.readDouble(), sy = in.readDouble(), tm = in.readDouble(); int nu = in.readInt(); double ts = in.readDouble(); boolean er = in.readBoolean();
        Map<String, Object> g = new HashMap<String, Object>(); int ng = in.readInt(); for (int k = 0; k < ng; k++) { String key = in.readUTF(); g.put(key, getVal(in)); }
        Map<String, Boolean> gs = new HashMap<String, Boolean>(); int ngs = in.readInt(); for (int k = 0; k < ngs; k++) { String key = in.readUTF(); gs.put(key, in.readBoolean()); }
        // --- the world is rebuilt: nothing of the running layout survives
        for (GameData.Type t : data.types) { t.live.clear(); t.sol = EMPTY_SOL; t.solAll = true; }
        waits.clear(); deathRow.clear(); deathRowSet.clear(); scopes.clear(); funcStack.clear(); topReturnValue = 0.0; touches.clear(); queued.clear(); uidMap.clear();
        tentWarnQueue.clear(); inTentNoice = false;
        lib.resetState();
        layout = src.copy();
        List<int[]> pus = new ArrayList<int[]>(); List<GameData.Inst> order = new ArrayList<GameData.Inst>();
        int nl = in.readInt();
        for (int k = 0; k < nl; k++) {
            String yn = in.readUTF(); boolean vis = in.readBoolean(); double op = in.readDouble(), sc = in.readDouble();
            GameData.Layer y = null; for (GameData.Layer cand : layout.layers) if (cand.name.equals(yn)) y = cand;
            if (y == null) y = layout.layers.get(0);
            y.visible = vis; y.opacity = op; y.scale = sc; y.insts.clear();
            int ni = in.readInt(); for (int q = 0; q < ni; q++) { GameData.Inst i = readInst(in, pus, order, v2); i.layer = y; y.insts.add(i); }
        }
        layout.nonWorld.clear();
        int nr = in.readInt(); for (int q = 0; q < nr; q++) { GameData.Inst i = readInst(in, pus, order, v2); i.layer = null; layout.nonWorld.add(i); }
        for (GameData.Inst i : order) { addLive(i); uidMap.put(i.uid, i); }
        for (int k = 0; k < order.size(); k++) {                                   // container links
            int[] pu = pus.get(k); if (pu.length == 0) continue;
            List<GameData.Inst> grp = new ArrayList<GameData.Inst>(); for (int u : pu) { GameData.Inst p = uidMap.get(u); if (p != null) grp.add(p); }
            order.get(k).partners = grp;
        }
        for (GameData.Type t : data.types) if (Lib.isSingleton(t.plugin)) { GameData.Inst i = new GameData.Inst(); i.type = t; i.uid = nextUid++; i.vars = new Object[t.instVarCount]; t.live.add(i); }
        globals.clear(); globals.putAll(g); groupState.clear(); groupState.putAll(gs);
        syncGroupArrayFromMaps();
        for (int k = 0; k < ev.sheets.size(); k++) resetCondCaches(ev.sheets.get(k).events);
        cacheLayoutLayers();
        scrollX = sx; scrollY = sy; time = tm; nextUid = Math.max(nextUid, nu); timeScale = ts; elseRan = er;
        active.clear(); activate(layout.sheet);
        if (v3) lib.loadBehLists(in);
        if (v4) {
            int nw = in.readInt();
            for (int wi = 0; wi < nw; wi++) {
                int eid = in.readInt();
                double until = in.readDouble();
                int nextAct = in.readInt();
                int nsol = in.readInt();
                Wait w = new Wait();
                w.until = until;
                w.nextAct = nextAct;
                w.e = (eid >= 0 && eid < idToEvent.size()) ? idToEvent.get(eid) : null;
                for (int si = 0; si < nsol; si++) {
                    GameData.Type ty = data.types.get(in.readInt());
                    int cnt = in.readInt();
                    List<GameData.Inst> lst = new ArrayList<GameData.Inst>(cnt);
                    for (int li = 0; li < cnt; li++) {
                        GameData.Inst inst = uidMap.get(in.readInt());
                        if (inst != null && !inst.dead) lst.add(inst);
                    }
                    w.sol.put(ty, lst);
                }
                if (in.readBoolean()) {
                    int nsc = in.readInt();
                    w.scope = new HashMap<String, Object>(nsc);
                    for (int sci = 0; sci < nsc; sci++) w.scope.put(in.readUTF(), getVal(in));
                }
                if (w.e != null) waits.add(w);
            }
        }
        lib.fixTimers(tm);
        invWasOpen = false; invAnim = 1.0; invSlideT = 1.0; invDimAlpha = 0.0; invDimInst = null;
        padWasOpen = false; padReady = false; padPageLoaded = false; padCloseSoundPlayed = false; padAnim = 1.0; padCloseAnim = 0.0; padCurOffY = 0.0; padDimAlpha = 0.0; padDimInst = null;
        pauseWasOpen = false; pauseAnim = 1.0; pauseCurOffY = 0.0; pauseDimAlpha = 0.0; pauseDimInst = null;
        perkWasOpen = false; perkAnim = 1.0; perkCurOffY = 0.0; perkDimAlpha = 0.0; perkDimInst = null; perkLastTab = -1; perkBaseOp.clear();
        wasInCar = false; lastDrivenCarUid = -1;
        tentTestItemSpawned = false;
        lastReloadFullTick = -10; lastReloadNoAmmoTick = -10;
        if (!v4 || waits.isEmpty()) {
            GameData.Inst loadedPc = firstLive(172);
            if (loadedPc != null && loadedPc.vars != null && loadedPc.vars.length > 21) loadedPc.vars[21] = 0.0;
            if (globals.containsKey("Reloading_mag")) globals.put("Reloading_mag", 0.0);
            if (globals.containsKey("inventory_reloader")) globals.put("inventory_reloader", 0.0);
        }
        seenZedEyes.clear();
        sweptTrees.clear();
        sweptBushes.clear();
        for (int k = 0; k < order.size(); k++) {
            GameData.Inst zi = order.get(k);
            if (!zi.dead && isZombieEye(zi.type.index)) seenZedEyes.add(zi.uid);
        }
        lib.markSolidGridDirty();
    }

    // ------------------------------------------------------------------ floating joystick (port feature)
    /** The joystick appears under the finger wherever the player touches free ground and disappears when the finger is lifted. */
    public boolean floatingStick = true;
    private int stickTouch = -1;
    private static final int T_BASE = 670, T_HANDLE = 671, T_SHADOW = 672, T_MARK = 685;
    private static final String[] UI_LAYERS = {"GUI_controls", "GUI", "Rust_layer", "GUI_overs", "GUI_drag", "Gui_counters", "GUI_elements", "GUI_hint"};
    private GameData.Inst firstLive(int type) { for (GameData.Inst i : data.types.get(type).live) if (!i.dead) return i; return null; }
    /** Non-interactive HUD overlays / effects on UI layers that must never block the floating joystick (e.g. rain_fade, fade_sprite, stat bars). */
    private static boolean isUiOverlay(int ti) {
        return ti == T_BASE || ti == T_HANDLE || ti == T_SHADOW || ti == T_MARK
                || ti == 663 || ti == 333 || ti == 280 || ti == 538 || ti == 683 || ti == 282 || ti == 285 || ti == 400
                || ti == 617 || ti == 746 || ti == 877 || ti == 187 || ti == 733 || ti == 708 || ti == 866 || ti == 869
                || ti == 873 || ti == 874 || ti == 794 || ti == 700 || ti == 2 || ti == 3 || ti == 8 || ti == 11 || ti == 15
                || ti == 16 || ti == 17 || ti == 20 || ti == 21 || ti == 23 || ti == 27 || ti == 25 || ti == 26 || ti == 462 || ti == 463;
    }
    /** True when a visible interactive GUI button or modal panel is under the screen point. */
    public boolean uiHit(double sx, double sy) {
        for (GameData.Layer ly : layout.layers) {
            boolean ui = false; for (String n : UI_LAYERS) if (n.equalsIgnoreCase(ly.name)) ui = true;
            if (!ui || !ly.visible) continue;
            for (GameData.Inst i : ly.insts) {
                if (i.dead || !i.visible || i.opacity <= 0.02 || i.w < 6 || i.h < 6) continue;
                int ti = i.type.index;
                if (isUiOverlay(ti)) continue;
                if (i.type.plugin != GameData.P_SPRITE && i.type.plugin != GameData.P_NINEPATCH) continue;
                if (hit(i, sx, sy)) return true;
            }
        }
        return false;
    }
    private void floatStickDown(int id, double sx, double sy) {
        if (touches.size() <= 1) stickTouch = -1;
        if (!floatingStick || stickTouch != -1 || layout == null || !layout.name.equals("Map") || !isGroupActive("Movement_stick")) return;
        GameData.Inst b = firstLive(T_BASE), h = firstLive(T_HANDLE), s = firstLive(T_SHADOW);
        if (b == null || h == null || uiHit(sx, sy)) return;
        double[] p = screenToLayer(b.layer, sx, sy);
        for (GameData.Inst i : new GameData.Inst[]{b, h, s}) {
            if (i == null) continue;
            i.x = p[0] + (i.hx - 0.5) * i.w; i.y = p[1] + (i.hy - 0.5) * i.h; i.visible = true;
        }
        stickTouch = id;
    }
    private static final String[] ALL_UNLOCK_VARS = {
        "char_unlock_4", "char_unlock_5", "char_unlock_6", "char_unlock_7", "char_unlock_8", "char_unlock_9",
        "char_unlock_10", "char_unlock_11", "char_unlock_12", "char_unlock_13", "char_unlock_14", "char_unlock_15",
        "mac10_unlock", "saiga12_unlock", "aug_unlock", "sv98_unlock", "vss_unlock"
    };
    private static final String[] ALL_UNLOCK_STORAGE_KEYS = {
        "char_4", "char_5", "char_6", "char_7", "char_8", "char_9",
        "char_10", "char_11", "char_12", "char_13", "char_14", "char_15",
        "mac10_unlock", "saiga12_unlock", "aug_unlock", "sv98_unlock", "vss_unlock"
    };

    /** Keeps all 15 characters and all 5 unlockable weapons unlocked by default (spawning in-world via native rarity/difficulty tables) and ensures Player_skin_type is a valid index 1..15. */
    private void ensureAllUnlocksAndValidSkin() {
        for (int k = 0; k < ALL_UNLOCK_VARS.length; k++) {
            globals.put(ALL_UNLOCK_VARS[k], 1.0);
        }
        for (int k = 0; k < ALL_UNLOCK_STORAGE_KEYS.length; k++) {
            String key = ALL_UNLOCK_STORAGE_KEYS[k];
            if (!"1".equals(lib.storage.get(key))) {
                lib.storage.put(key, "1");
                if (lib.persist != null) lib.persist.put(key, "1");
            }
        }
        int skin = (int) Math.round(Values.num(globals.get("Player_skin_type")));
        if (skin < 1 || skin > 15) {
            skin = 1;
            lib.storage.put("Player_skin", "1");
            if (lib.persist != null) lib.persist.put("Player_skin", "1");
        }
        globals.put("Player_skin_type", (double) skin);
    }

    /** True when the Achievements, Characters, or Weapons full-screen overlay is visibly open on the Menu layout. */
    private boolean isMenuOverlayVisible() {
        if (layout == null || !layout.name.equals("Menu")) return false;
        GameData.Layer achLy = null;
        for (int k = 0; k < layout.layers.size(); k++) {
            if (layout.layers.get(k).name.equalsIgnoreCase("achieves")) { achLy = layout.layers.get(k); break; }
        }
        if (achLy == null) return false;
        List<GameData.Inst> bgs = data.types.get(654).live;
        for (int k = 0; k < bgs.size(); k++) {
            GameData.Inst b = bgs.get(k);
            if (!b.dead && b.layer == achLy && b.x > -500 && b.y > -500) return true;
        }
        List<GameData.Inst> frames = data.types.get(734).live;
        for (int k = 0; k < frames.size(); k++) {
            GameData.Inst fr = frames.get(k);
            if (!fr.dead && fr.layer == achLy) return true;
        }
        return false;
    }

    /** Updates Main Menu version badge, persistent centered bottom copyright footer, and responsive Unlocks/Achievements layout & Current button state. */
    private void syncMenuUi() {
        if (layout == null || !layout.name.equals("Menu")) return;
        ensureAllUnlocksAndValidSkin();
        GameData.Layer ul = null, testLy = null, achLy = null, menuElLy = null;
        for (int k = 0; k < layout.layers.size(); k++) {
            GameData.Layer ly = layout.layers.get(k);
            if (ly.name.equalsIgnoreCase("update_elements")) ul = ly;
            else if (ly.name.equalsIgnoreCase("test")) testLy = ly;
            else if (ly.name.equalsIgnoreCase("achieves")) achLy = ly;
            else if (ly.name.equalsIgnoreCase("menu_elements")) menuElLy = ly;
        }
        if (ul == null) return;
        String sec = Values.str(globals.get("menu_section"));
        // Always-visible version badge & copyright footer on topmost 'test' layer across all Menu sub-menus
        GameData.Layer footerLy = testLy != null ? testLy : ul;
        double[] ftl = screenToLayer(footerLy, 0, 0);
        double[] fbr = screenToLayer(footerLy, viewW, viewH);
        GameData.Inst ver = firstLive(751);
        if (ver != null) {
            if (ver.layer != footerLy) {
                if (ver.layer != null) ver.layer.insts.remove(ver);
                ver.layer = footerLy;
                footerLy.insts.add(ver);
            }
            String portTxt = "Port v" + PORT_VERSION;
            if (!portTxt.equals(ver.text)) { ver.text = portTxt; ver.textCache = null; }
            ver.font = "11pt Arial";
            ver.color = "rgb(255,255,255)";
            ver.halign = 0; ver.valign = 0;
            ver.w = 170; ver.h = 26; ver.hx = 0; ver.hy = 0;
            ver.x = ftl[0] + 10; ver.y = ftl[1] + 6;
            ver.visible = true;
            ver.opacity = 0.9;
        }
        if (menuCreditInst == null || menuCreditInst.dead) {
            GameData.Inst c = new GameData.Inst();
            c.type = data.types.get(751);
            c.uid = nextUid++;
            c.text = MENU_COPYRIGHT;
            c.font = "10pt Arial";
            c.color = "rgb(235,235,235)";
            c.halign = 1; c.valign = 1;
            c.hx = 0; c.hy = 0;
            c.w = 560; c.h = 24;
            c.opacity = 0.88;
            c.visible = true;
            c.layer = footerLy;
            footerLy.insts.add(c);
            menuCreditInst = c;
        }
        double fvw = Math.max(200, fbr[0] - ftl[0]);
        menuCreditInst.w = Math.min(560, fvw - 20);
        menuCreditInst.h = 24;
        menuCreditInst.x = ftl[0] + (fvw - menuCreditInst.w) * 0.5;
        menuCreditInst.y = fbr[1] - 36; // dead-center vertically inside the 48px solid black bottom strip [fbr-48..fbr]
        menuCreditInst.visible = true;

        // Dim & visually disable the Special Game Modes button (t623 v0==1001) until the core Survival base is finalized
        List<GameData.Inst> menuBtns = data.types.get(623).live;
        List<GameData.Inst> menuLbls = data.types.get(408).live;
        for (int k = 0; k < menuBtns.size(); k++) {
            GameData.Inst b = menuBtns.get(k);
            if (b.dead || b.layer == null || !b.layer.name.equalsIgnoreCase("menu_elements")) continue;
            if (b.vars != null && b.vars.length > 0 && (int) Values.num(b.vars[0]) == 1001) {
                b.opacity = 0.42;
                double ipx = lib.imagePoint(b, 1.0, true), ipy = lib.imagePoint(b, 1.0, false);
                for (int j = 0; j < menuLbls.size(); j++) {
                    GameData.Inst lb = menuLbls.get(j);
                    if (!lb.dead && lb.layer == b.layer && Math.abs(lb.x - ipx) < 12.0 && Math.abs(lb.y - ipy) < 16.0) {
                        lb.opacity = 0.42;
                    }
                }
            }
        }

        // Safe close X button, clean Unlocks (Characters / Weapons) centering without touching achieves layer scale (keeps Achievements intact & zero shrink-flash)
        if (achLy == null) return;
        achLy.scale = 1.0;
        GameData.Inst achBg = null;
        List<GameData.Inst> allBgs = data.types.get(654).live;
        for (int k = 0; k < allBgs.size(); k++) {
            GameData.Inst b = allBgs.get(k);
            if (!b.dead && b.layer == achLy && (b.vars == null || b.vars.length == 0 || (int) Values.num(b.vars[0]) == 1)) {
                achBg = b;
                break;
            }
        }
        boolean achPanelOnScreen = achBg != null && achBg.x > -500 && achBg.y > -500;
        boolean switchingNow = Values.num(globals.get("switching")) != 0;
        // Self-heal stale menu_achieves_open when Achievements panel is off-screen so re-opening Achievements can never wipe out the Main Menu
        if (!achPanelOnScreen && !switchingNow) {
            if (Values.num(globals.get("menu_achieves_open")) != 0) {
                globals.put("menu_achieves_open", 0.0);
            }
            if (sec.equalsIgnoreCase("achievements")) {
                globals.put("menu_achieves_open", 0.0);
                globals.put("menu_section", "main");
                sec = "main";
                boolean hasMenuBtn = false;
                if (menuElLy != null) {
                    for (int k = 0; k < menuBtns.size(); k++) {
                        GameData.Inst b = menuBtns.get(k);
                        if (!b.dead && b.layer == menuElLy) { hasMenuBtn = true; break; }
                    }
                }
                if (!hasMenuBtn) callFunction("menu_draw_main");
            }
        }
        boolean inChars = sec.equalsIgnoreCase("character");
        boolean inWeapons = sec.equalsIgnoreCase("weapons");
        boolean inAch = achPanelOnScreen || (sec.equalsIgnoreCase("achievements") && switchingNow);
        boolean inOverlay = inChars || inWeapons || inAch;
        boolean overlayOnScreen = isMenuOverlayVisible();
        if (achPanelOnScreen && !inChars && !inWeapons && !sec.equalsIgnoreCase("achievements")) {
            globals.put("menu_section", "achievements");
        }
        // Hide menu_elements ONLY once the overlay panel is actually on-screen (lets Unlocks buttons fade out smoothly during the 0.3s open transition!)
        if (menuElLy != null) {
            menuElLy.visible = !overlayOnScreen;
            if (overlayOnScreen && !switchingNow) {
                for (int k = menuBtns.size() - 1; k >= 0; k--) {
                    GameData.Inst b = menuBtns.get(k);
                    if (!b.dead && b.layer == menuElLy) destroy(b);
                }
                for (int k = menuLbls.size() - 1; k >= 0; k--) {
                    GameData.Inst lb = menuLbls.get(k);
                    if (!lb.dead && lb.layer == menuElLy) destroy(lb);
                }
            }
        }
        // Smooth 0.18s fade-in / fade-out on the achieves layer for Characters, Weapons, and Achievements overlays
        if (overlayOnScreen) {
            double step = Math.min(0.05, Math.max(0.0, dt)) / 0.18;
            if (menuOverlayClosing && switchingNow) {
                menuOverlayAlpha = Math.max(0.0, menuOverlayAlpha - step);
            } else {
                menuOverlayClosing = false;
                menuOverlayAlpha = Math.min(1.0, menuOverlayAlpha + step);
            }
            achLy.opacity = menuOverlayAlpha;
        } else {
            menuOverlayAlpha = 0.0;
            menuOverlayClosing = false;
            achLy.opacity = 1.0;
        }
        if (!inOverlay) {
            unlocksCurrentDisabled = false;
            unlocksCharsAligned = false;
            centerMenuScreen(menuElLy, ul, testLy);
            return;
        }
        double[] atl = screenToLayer(achLy, 0, 0);
        double[] abr = screenToLayer(achLy, viewW, viewH);
        double aw = abr[0] - atl[0];
        double availH = Math.max(220.0, (abr[1] - 48.0) - atl[1]);
        double cx = (atl[0] + abr[0]) * 0.5;
        double cy = atl[1] + availH * 0.5;

        // Keep Close X button (t656, 65x64, hot 0.89,0.11) comfortably inside the top-right screen margin in all 3 screens
        List<GameData.Inst> closes = data.types.get(656).live;
        for (int k = 0; k < closes.size(); k++) {
            GameData.Inst xbtn = closes.get(k);
            if (xbtn.dead || xbtn.layer != achLy) continue;
            xbtn.x = abr[0] - 12.0;
            xbtn.y = atl[1] + 12.0;
        }

        if (inAch) {
            // Keep Achievement description (t354) below the persistent top-left Port version badge, and Overall stats (t355) + counters (t362) cleanly below t354
            GameData.Inst desc = firstLive(354);
            GameData.Inst stats = firstLive(355);
            if (desc != null && stats != null && desc.layer == achLy && stats.layer == achLy && desc.x > -500 && stats.x > -500) {
                boolean moved = false;
                double minDescY = atl[1] + 28.0;
                if (desc.y < minDescY) { desc.y = minDescY; moved = true; }
                double descH = TextLayout.estimate(desc)[1];
                if (desc.h < descH + 6.0) desc.h = descH + 6.0;
                double minStatsY = desc.y + descH + 14.0;
                if (stats.y < minStatsY) {
                    stats.y = minStatsY;
                    moved = true;
                }
                if (moved) {
                    List<GameData.Inst> nums = data.types.get(362).live;
                    for (int k = 0; k < nums.size(); k++) {
                        GameData.Inst nm = nums.get(k);
                        if (nm.dead || nm.layer != achLy) continue;
                        double idx = (nm.vars != null && nm.vars.length > 0) ? Values.num(nm.vars[0]) : 1.0;
                        nm.x = stats.x + stats.w;
                        nm.y = stats.y + 18.0 * idx;
                    }
                    if (achBg != null && achBg.layer == achLy) lib.refreshPinsTo(achBg);
                }
            }
        }

        if (inChars || inWeapons) {
            // Keep Unlocks background (t654 with v0==2) neatly sized above the 48px bottom copyright strip
            List<GameData.Inst> bgs = data.types.get(654).live;
            for (int k = 0; k < bgs.size(); k++) {
                GameData.Inst bg = bgs.get(k);
                if (bg.dead || bg.layer != achLy || bg.x < -500) continue;
                if (bg.vars != null && bg.vars.length > 0 && (int) Values.num(bg.vars[0]) == 2) {
                    bg.x = cx; bg.y = cy; bg.w = aw + 6.0; bg.h = availH + 4.0;
                }
            }
            // Center description text (t677: h=100, hy=0.5, valign=0 -> top = y - 50) clearly below portrait row
            List<GameData.Inst> descs = data.types.get(677).live;
            for (int k = 0; k < descs.size(); k++) {
                GameData.Inst dt = descs.get(k);
                if (dt.dead || dt.layer != achLy) continue;
                dt.w = Math.min(520.0, aw - 48.0);
                dt.x = cx;
                dt.y = inChars ? (cy + 48.0) : (cy + 50.0);
                dt.halign = 1;
            }
            // Center Select/Current button (t623 v0==228), align its label (t408 v0==1) to exact ImagePoint 1, and enforce Current disabled lock
            GameData.Inst selFrame = null;
            List<GameData.Inst> frames = data.types.get(734).live;
            for (int k = 0; k < frames.size(); k++) {
                GameData.Inst fr = frames.get(k);
                if (!fr.dead && fr.layer == achLy && fr.vars != null && fr.vars.length > 1 && Values.num(fr.vars[1]) != 0) {
                    selFrame = fr; break;
                }
            }
            int equippedSkin = (int) Values.num(globals.get("Player_skin_type"));
            List<GameData.Inst> btns = data.types.get(623).live;
            GameData.Inst selectBtn = null;
            double btnY = Math.min(inChars ? (cy + 104.0) : (cy + 102.0), (abr[1] - 48.0) - (inChars ? 24.0 : 26.0));
            for (int k = 0; k < btns.size(); k++) {
                GameData.Inst b = btns.get(k);
                if (!b.dead && b.layer == achLy && b.vars != null && b.vars.length > 0 && (int) Values.num(b.vars[0]) == 228) {
                    selectBtn = b;
                    break;
                }
            }
            // On initial open of Characters, Menu_Events highlights the equipped character without setting v1 or spawning the disabled Current button — create it immediately
            if (inChars && selFrame == null && selectBtn == null && frames.size() >= 10) {
                for (int k = 0; k < frames.size(); k++) {
                    GameData.Inst fr = frames.get(k);
                    if (!fr.dead && fr.layer == achLy && fr.vars != null && fr.vars.length > 1 && (int) Values.num(fr.vars[0]) == equippedSkin) {
                        fr.vars[1] = 1.0;
                        selFrame = fr;
                        selectBtn = create(data.types.get(623), achLy.name, cx, btnY);
                        if (selectBtn.vars != null && selectBtn.vars.length > 0) selectBtn.vars[0] = 228.0;
                        selectBtn.opacity = 0.45;
                        GameData.Inst lbl = create(data.types.get(408), achLy.name, lib.imagePoint(selectBtn, 1.0, true), lib.imagePoint(selectBtn, 1.0, false));
                        if (lbl.vars != null && lbl.vars.length > 0) lbl.vars[0] = 1.0;
                        String curTxt = "Current";
                        GameData.Inst uiArr = firstLive(536);
                        if (uiArr != null) {
                            Object v = lib.objExp("Arr.exps.At", uiArr.type, uiArr, new Object[]{ 64.0 }, null);
                            String sv = Values.str(v);
                            if (sv != null && !sv.isEmpty() && !"0".equals(sv)) curTxt = sv;
                        }
                        lbl.text = curTxt;
                        lbl.textCache = null;
                        lbl.opacity = 0.45;
                        break;
                    }
                }
            }
            boolean isCurrent = inChars && selFrame != null && selFrame.vars.length > 0 && ((int) Values.num(selFrame.vars[0]) == equippedSkin);
            unlocksCurrentDisabled = isCurrent;
            if (selectBtn != null) {
                selectBtn.x = cx;
                selectBtn.y = btnY;
                selectBtn.opacity = isCurrent ? 0.45 : 1.0;
            }
            List<GameData.Inst> labels = data.types.get(408).live;
            for (int k = 0; k < labels.size(); k++) {
                GameData.Inst lb = labels.get(k);
                if (lb.dead || lb.layer != achLy) continue;
                if (selectBtn != null && lb.vars != null && lb.vars.length > 0 && (int) Values.num(lb.vars[0]) == 1) {
                    lb.x = lib.imagePoint(selectBtn, 1.0, true);
                    lb.y = lib.imagePoint(selectBtn, 1.0, false);
                    lb.opacity = isCurrent ? 0.45 : 1.0;
                }
            }

            if (inWeapons) {
                // Center the 5 static weapon portraits (t850) + frames (t734) horizontally and vertically
                List<GameData.Inst> wpns = data.types.get(850).live;
                double minX = 1e18, maxX = -1e18, sumY = 0; int cnt = 0;
                for (int k = 0; k < wpns.size(); k++) {
                    GameData.Inst w = wpns.get(k);
                    if (w.dead || w.layer != achLy) continue;
                    if (w.x < minX) minX = w.x; if (w.x > maxX) maxX = w.x;
                    sumY += w.y; cnt++;
                }
                if (cnt > 0) {
                    double dx = cx - (minX + maxX) * 0.5;
                    double dy = Math.max(atl[1] + 54.0, cy - 58.0) - (sumY / cnt);
                    if (Math.abs(dx) > 0.5 || Math.abs(dy) > 0.5) {
                        for (int k = 0; k < wpns.size(); k++) { GameData.Inst w = wpns.get(k); if (!w.dead && w.layer == achLy) { w.x += dx; w.y += dy; } }
                        for (int k = 0; k < frames.size(); k++) { GameData.Inst fr = frames.get(k); if (!fr.dead && fr.layer == achLy) { fr.x += dx; fr.y += dy; } }
                    }
                }
                List<GameData.Inst> strips = data.types.get(825).live;
                for (int k = 0; k < strips.size(); k++) { GameData.Inst st = strips.get(k); if (!st.dead && st.layer == achLy) { st.x = cx; st.y = cy; st.w = aw; st.h = availH; } }
            } else if (inChars) {
                // Align the 15-character carousel using t734 frame centers (hot 0.51,0.49) immediately on creation so Char 1 starts cleanly inside the left margin and leaves generous clearance above description text
                List<GameData.Inst> chars = data.types.get(595).live;
                GameData.Inst strip = null;
                List<GameData.Inst> strips = data.types.get(825).live;
                for (int k = 0; k < strips.size(); k++) if (!strips.get(k).dead && strips.get(k).layer == achLy) { strip = strips.get(k); break; }
                int liveFrames = 0;
                double minX = 1e18, maxX = -1e18, sumY = 0;
                for (int k = 0; k < frames.size(); k++) {
                    GameData.Inst fr = frames.get(k);
                    if (fr.dead || fr.layer != achLy) continue;
                    if (fr.x < minX) minX = fr.x; if (fr.x > maxX) maxX = fr.x;
                    sumY += fr.y; liveFrames++;
                }
                if (liveFrames >= 10 && strip != null && !unlocksCharsAligned) {
                    double targetLeft = atl[0] + 68.0;
                    double targetY = Math.max(atl[1] + 106.0, cy - 42.0);
                    double dx = targetLeft - minX;
                    double dy = targetY - (sumY / liveFrames);
                    for (int k = 0; k < chars.size(); k++) { GameData.Inst ch = chars.get(k); if (!ch.dead && ch.layer == achLy) { ch.x += dx; ch.y += dy; } }
                    for (int k = 0; k < frames.size(); k++) { GameData.Inst fr = frames.get(k); if (!fr.dead && fr.layer == achLy) { fr.x += dx; fr.y += dy; } }
                    double span = Math.max(0.0, maxX - minX);
                    double travel = Math.max(0.0, span - Math.max(100.0, aw - 136.0));
                    double[] tlT = screenToLayer(testLy != null ? testLy : achLy, 0, 0);
                    double[] brT = screenToLayer(testLy != null ? testLy : achLy, viewW, viewH);
                    strip.x = tlT[0];
                    strip.y = cy;
                    strip.h = availH;
                    strip.w = 2.0 * ((brT[0] - tlT[0]) + travel);
                    lib.refreshPinsTo(strip);
                    unlocksCharsAligned = true;
                }
                // Anchor description text (t677) and Select/Current button (t623) cleanly below the actual portrait frame bottoms so they never overlap
                double maxFrameBot = -1e18;
                for (int k = 0; k < frames.size(); k++) {
                    GameData.Inst fr = frames.get(k);
                    if (fr.dead || fr.layer != achLy) continue;
                    double bot = fr.y + (1.0 - fr.hy) * Math.abs(fr.h);
                    if (bot > maxFrameBot) maxFrameBot = bot;
                }
                if (maxFrameBot > -1e17) {
                    double descTop = maxFrameBot + 10.0;
                    for (int k = 0; k < descs.size(); k++) {
                        GameData.Inst dt = descs.get(k);
                        if (dt.dead || dt.layer != achLy) continue;
                        dt.y = descTop + dt.hy * Math.abs(dt.h);
                    }
                    double charBtnY = Math.min((abr[1] - 48.0) - 22.0, Math.max(descTop + 98.0, cy + 124.0));
                    if (selectBtn != null) {
                        selectBtn.y = charBtnY;
                        for (int k = 0; k < labels.size(); k++) {
                            GameData.Inst lb = labels.get(k);
                            if (lb.dead || lb.layer != achLy) continue;
                            if (lb.vars != null && lb.vars.length > 0 && (int) Values.num(lb.vars[0]) == 1) {
                                lb.x = lib.imagePoint(selectBtn, 1.0, true);
                                lb.y = lib.imagePoint(selectBtn, 1.0, false);
                            }
                        }
                    }
                }
            }
        }
    }
    private boolean padWasOpen, padReady, padPageLoaded, padCloseSoundPlayed;
    private double padAnim = 1.0, padCloseAnim = 0.0, padCurOffY = 0.0, padDimAlpha = 0.0;
    private GameData.Inst padDimInst;
    private static final int[] PAD_CHROME_TYPES = { 607, 430, 606, 428, 604, 605, 429, 752, 512, 624, 684, 700, 794, 869, 873, 874, 623, 408 };
    private static boolean isPinnedToAny(GameData.Inst in) {
        if (in == null || in.beh == null) return false;
        double[] p1 = in.beh.get("Pin");
        if (p1 != null && p1.length >= 5) return true;
        double[] p2 = in.beh.get("Pin2");
        return p2 != null && p2.length >= 5;
    }
    /** Marks an instance's Fade behavior as already completed so it never fights custom UI opacity curves. */
    private static void disableFadeBehavior(GameData.Inst in) {
        if (in == null || in.beh == null) return;
        double[] f = in.beh.get("Fade");
        if (f != null && f.length >= 6) f[5] = 3.0;
    }
    /** Immediately hides and parks the minimap player red-X marker (t624) so it never lingers alone after Clear_pad or during Pad loading. */
    private void hideMinimapPlayerMarker() {
        if (data == null || data.types.size() <= 624) return;
        List<GameData.Inst> markers = data.types.get(624).live;
        for (int k = 0, n = markers.size(); k < n; k++) {
            GameData.Inst m = markers.get(k);
            if (!m.dead) {
                m.visible = false;
                m.opacity = 0.0;
                m.x = -1000.0;
                m.y = -1000.0;
            }
        }
    }
    /** Keeps invisible minimap pin anchor (t513) hidden, suppresses the blank paper & red-X flash during Draw_pad's 0.1s load wait,
     *  then reveals/dismisses the complete Map/Notebook Pad (paper + minimap + red X + tabs + markers) in 100% locked unison over a smooth dark backdrop. */
    private void syncMapPadUi() {
        if (layout == null || (!layout.name.equals("Map") && !layout.name.equals("Tutorial"))) return;
        // t513 (minimap_dragger) is purely a Pin anchor on Gui_counters behind t603; keeping it invisible avoids any dark bar behind LOCAL MAP
        List<GameData.Inst> draggers = data.types.get(513).live;
        GameData.Inst onScreenDragger = null;
        for (int k = 0, n = draggers.size(); k < n; k++) {
            GameData.Inst dr = draggers.get(k);
            if (!dr.dead) {
                dr.visible = false;
                if (onScreenDragger == null && dr.x > -400 && dr.y > -400) onScreenDragger = dr;
            }
        }
        GameData.Inst pad = null;
        List<GameData.Inst> pads = data.types.get(603).live;
        for (int k = 0, n = pads.size(); k < n; k++) {
            GameData.Inst p = pads.get(k);
            if (!p.dead && p.layer != null && p.layer.name.equalsIgnoreCase("GUI_elements")) { pad = p; break; }
        }
        double stepDt = dt > 0 ? dt : 0.016;
        if (pad != null) {
            disableFadeBehavior(pad);
            boolean contentLoaded = padPageLoaded || onScreenDragger != null;
            if (!padWasOpen) {
                padWasOpen = true;
                padReady = contentLoaded;
                padCloseSoundPlayed = false;
                padAnim = 0.0;
                padCloseAnim = 0.0;
                padCurOffY = 0.0;
                invDimAlpha = 0.0; pauseDimAlpha = 0.0; perkDimAlpha = 0.0;
                if (padReady) lib.playSimpleSound("pad_open", 0.0);
            }
            if (!padReady && contentLoaded) {
                padReady = true;
                padAnim = 0.0;
                padCloseAnim = 0.0;
                padCurOffY = 0.0;
                lib.playSimpleSound("pad_open", 0.0);
            }
            boolean padClosing = padReady && Values.num(globals.get("Pad_switching")) != 0;
            double padOp;
            if (!padReady) {
                // Hold the blank paper & tabs completely hidden during Draw_pad's 0.1s Wait before Pad_load_page populates the page (zero blank-sheet flash!)
                padOp = 0.0;
                pad.visible = false;
                pad.opacity = 0.0;
                padDimAlpha = Math.min(0.45, padDimAlpha + stepDt * (0.45 / 0.20));
            } else if (padClosing) {
                if (!padCloseSoundPlayed) {
                    padCloseSoundPlayed = true;
                    lib.playSimpleSound("pad_open", 0.0);
                }
                // Smoothly glide down & fade out the entire Pad (paper + minimap + markers + red X) during the 0.1s close window before Clear_pad destroys it
                pad.visible = true;
                padCloseAnim = Math.min(1.0, padCloseAnim + stepDt / 0.10);
                double invC = 1.0 - padCloseAnim;
                padOp = invC * invC;
                double wantOffY = padCloseAnim * 10.0;
                double deltaY = wantOffY - padCurOffY;
                if (Math.abs(deltaY) > 1e-4) {
                    pad.y += deltaY;
                    if (onScreenDragger != null) onScreenDragger.y += deltaY;
                    for (int ti = 0; ti < PAD_CHROME_TYPES.length; ti++) {
                        int tid = PAD_CHROME_TYPES[ti];
                        if (tid == 512 || tid == 624) continue; // t512 follows t513 via Pin; t624 is locked directly to onScreenDragger below
                        List<GameData.Inst> list = data.types.get(tid).live;
                        for (int k = 0, n = list.size(); k < n; k++) {
                            GameData.Inst in = list.get(k);
                            if (in.dead || in.layer == null || !in.layer.name.equalsIgnoreCase("GUI_elements")) continue;
                            if (!isPinnedToAny(in)) in.y += deltaY;
                        }
                    }
                    padCurOffY = wantOffY;
                }
                pad.opacity = padOp;
                padDimAlpha = Math.max(0.0, padDimAlpha - stepDt * (0.45 / 0.16));
            } else {
                pad.visible = true;
                padCloseAnim = 0.0;
                if (padAnim < 1.0) {
                    padAnim = Math.min(1.0, padAnim + stepDt / 0.18);
                    double rem = 1.0 - padAnim;
                    double ease = 1.0 - rem * rem * rem;
                    double wantOffY = (1.0 - ease) * 16.0;
                    double deltaY = wantOffY - padCurOffY;
                    if (Math.abs(deltaY) > 1e-4) {
                        pad.y += deltaY;
                        if (onScreenDragger != null) onScreenDragger.y += deltaY;
                        for (int ti = 0; ti < PAD_CHROME_TYPES.length; ti++) {
                            int tid = PAD_CHROME_TYPES[ti];
                            if (tid == 512 || tid == 624) continue;
                            List<GameData.Inst> list = data.types.get(tid).live;
                            for (int k = 0, n = list.size(); k < n; k++) {
                                GameData.Inst in = list.get(k);
                                if (in.dead || in.layer == null || !in.layer.name.equalsIgnoreCase("GUI_elements")) continue;
                                if (!isPinnedToAny(in)) in.y += deltaY;
                            }
                        }
                        padCurOffY = wantOffY;
                    }
                    pad.opacity = ease;
                } else {
                    if (Math.abs(padCurOffY) > 1e-4) {
                        double deltaY = -padCurOffY;
                        pad.y += deltaY;
                        if (onScreenDragger != null) onScreenDragger.y += deltaY;
                        for (int ti = 0; ti < PAD_CHROME_TYPES.length; ti++) {
                            int tid = PAD_CHROME_TYPES[ti];
                            if (tid == 512 || tid == 624) continue;
                            List<GameData.Inst> list = data.types.get(tid).live;
                            for (int k = 0, n = list.size(); k < n; k++) {
                                GameData.Inst in = list.get(k);
                                if (in.dead || in.layer == null || !in.layer.name.equalsIgnoreCase("GUI_elements")) continue;
                                if (!isPinnedToAny(in)) in.y += deltaY;
                            }
                        }
                        padCurOffY = 0.0;
                    }
                    pad.opacity = 1.0;
                }
                padOp = pad.opacity;
                padDimAlpha = Math.min(0.45, padDimAlpha + stepDt * (0.45 / 0.20));
            }
            for (int ti = 0; ti < PAD_CHROME_TYPES.length; ti++) {
                int tid = PAD_CHROME_TYPES[ti];
                if (tid == 624) continue;
                List<GameData.Inst> list = data.types.get(tid).live;
                for (int k = 0, n = list.size(); k < n; k++) {
                    GameData.Inst in = list.get(k);
                    if (in.dead || in.layer == null || !in.layer.name.equalsIgnoreCase("GUI_elements")) continue;
                    in.opacity = padOp;
                }
            }
            // Lock minimap player red-X marker (t624) directly to onScreenDragger every tick (eliminating Every(0.1) late pop-in & drift)
            GameData.Inst pcb = firstLive(172);
            boolean showMarker = padReady && padOp > 0.01 && onScreenDragger != null
                    && Values.num(globals.get("inBunker")) == 0 && pcb != null;
            if (showMarker) {
                double mx = onScreenDragger.x + (pcb.x - 700.0) / 51.0;
                double my = onScreenDragger.y + (pcb.y - 320.0) / 51.0;
                List<GameData.Inst> markers = data.types.get(624).live;
                GameData.Layer padLy = pad.layer;
                for (int k = 0, n = markers.size(); k < n; k++) {
                    GameData.Inst m = markers.get(k);
                    if (m.dead) continue;
                    m.x = mx;
                    m.y = my;
                    m.opacity = padOp;
                    m.visible = true;
                    if (padLy != null && m.layer == padLy) {
                        int sz = padLy.insts.size();
                        if (sz > 0 && padLy.insts.get(sz - 1) != m) {
                            padLy.insts.remove(m);
                            padLy.insts.add(m);
                        }
                    }
                }
            } else {
                hideMinimapPlayerMarker();
            }
        } else {
            if (padWasOpen) {
                padWasOpen = false;
                padReady = false;
                padPageLoaded = false;
                padCloseSoundPlayed = false;
                padAnim = 1.0;
                padCloseAnim = 0.0;
                padCurOffY = 0.0;
            }
            // Always keep red-X marker hidden when Pad is closed so Game_events' Every(0.1) timer can never flash it on screen
            hideMinimapPlayerMarker();
            // Keep off-screen minimap tiles at 0 opacity while Pad is closed so they never flash opaque for 1 frame on re-open
            List<GameData.Inst> tiles = data.types.get(512).live;
            for (int k = 0, n = tiles.size(); k < n; k++) {
                GameData.Inst tl = tiles.get(k);
                if (!tl.dead && tl.layer != null && tl.layer.name.equalsIgnoreCase("GUI_elements")) tl.opacity = 0.0;
            }
            if (padDimAlpha > 0.0) {
                padDimAlpha = Math.max(0.0, padDimAlpha - stepDt * (0.45 / 0.16));
            }
        }
        // Maintain smooth darkened backdrop dim behind t603 on layer GUI_elements (not added to t333.live so event-sheet Destroy calls never affect it)
        if (padDimAlpha > 0.004) {
            GameData.Layer padLy = pad != null && pad.layer != null ? pad.layer : null;
            if (padLy == null) {
                for (int k = 0; k < layout.layers.size(); k++) if (layout.layers.get(k).name.equalsIgnoreCase("GUI_elements")) { padLy = layout.layers.get(k); break; }
            }
            if (padLy != null) {
                if (padDimInst == null || padDimInst.dead || padDimInst.layer != padLy) {
                    GameData.Type t333 = data.types.get(333);
                    GameData.Inst tpl = defaults.get(t333);
                    GameData.Inst dim = tpl != null ? tpl.copy() : new GameData.Inst();
                    dim.type = t333; dim.uid = nextUid++; dim.dead = false;
                    dim.visible = true; dim.angle = 0; dim.hx = 0; dim.hy = 0;
                    dim.layer = padLy;
                    int idx = pad != null ? padLy.insts.indexOf(pad) : 0;
                    if (idx < 0) idx = 0;
                    padLy.insts.add(idx, dim);
                    padDimInst = dim;
                } else if (pad != null) {
                    int dimIdx = padLy.insts.indexOf(padDimInst);
                    int padIdx = padLy.insts.indexOf(pad);
                    if (padIdx >= 0 && dimIdx != padIdx - 1) {
                        padLy.insts.remove(padDimInst);
                        padIdx = padLy.insts.indexOf(pad);
                        padLy.insts.add(Math.max(0, padIdx), padDimInst);
                    }
                }
                double[] tl = screenToLayer(padLy, 0, 0), br = screenToLayer(padLy, viewW, viewH);
                padDimInst.x = tl[0] - 40.0; padDimInst.y = tl[1] - 40.0;
                padDimInst.w = (br[0] - tl[0]) + 80.0; padDimInst.h = (br[1] - tl[1]) + 80.0;
                padDimInst.opacity = padDimAlpha;
                padDimInst.visible = true;
            }
        } else if (padDimInst != null) {
            padDimInst.visible = false;
            padDimInst.opacity = 0.0;
        }
    }
    /** Picks the strictly closest valid interactable across ALL 8 interaction categories (items, gear, bunkers, bushes, car trunks, waterpumps, drivable cars, trees)
     *  so the interact button (t505) never prefers a farther object due to loot_checker2's fixed overwrite order, and updates responsively every tick. */
    private void syncNearestInteraction() {
        if (layout == null || (!layout.name.equals("Map") && !layout.name.equals("Tutorial"))) return;
        if (!isGroupActive("loot_checker2")) return;
        GameData.Inst btn = firstLive(505), pb = firstLive(184), pcb = firstLive(172);
        if (btn == null || pb == null || pcb == null) return;
        boolean isMap = layout.name.equals("Map");
        if (isMap && pb.y < -400) return;
        double px = pb.x, py = pb.y;
        int bestAction = 0;
        double bestDist = Double.MAX_VALUE;
        GameData.Inst bestTrunk = null;

        // 5: ground inventory item (t912)
        List<GameData.Inst> l912 = data.types.get(912).live;
        for (int k = 0, n = l912.size(); k < n; k++) {
            GameData.Inst it = l912.get(k);
            if (it.dead || (isMap && it.y < -400)) continue;
            double d = Math.hypot(it.x - px, it.y - py);
            if (d > 100.0 || d >= bestDist) continue;
            if (lib.hasLosTo(pb, "interactor", it) || lib.overlaps(pcb, it)) { bestDist = d; bestAction = 5; }
        }
        // 6: ground gear/weapon item (t909: v0==0 && v5<=0)
        List<GameData.Inst> l909 = data.types.get(909).live;
        for (int k = 0, n = l909.size(); k < n; k++) {
            GameData.Inst it = l909.get(k);
            if (it.dead || (isMap && it.y < -400)) continue;
            if (it.vars == null || it.vars.length <= 5 || Values.num(it.vars[0]) != 0 || Values.num(it.vars[5]) > 0) continue;
            double d = Math.hypot(it.x - px, it.y - py);
            if (d > 100.0 || d >= bestDist) continue;
            if (lib.hasLosTo(pb, "interactor", it) || lib.overlaps(pcb, it)) { bestDist = d; bestAction = 6; }
        }
        // 1: bunker / boat / special interact (t940 — nearest t940 overall must have v1!=0 to match t505 tap's PickDistance)
        GameData.Inst near940 = null; double near940D = Double.MAX_VALUE;
        List<GameData.Inst> l940 = data.types.get(940).live;
        for (int k = 0, n = l940.size(); k < n; k++) {
            GameData.Inst it = l940.get(k);
            if (it.dead || (isMap && it.y < -400)) continue;
            double d = Math.hypot(it.x - px, it.y - py);
            if (d < near940D) { near940D = d; near940 = it; }
        }
        if (near940 != null && near940D <= 100.0 && near940D < bestDist
                && near940.vars != null && near940.vars.length > 1 && Values.num(near940.vars[1]) != 0
                && lib.hasLosTo(pb, "interactor", near940)) {
            bestDist = near940D; bestAction = 1;
        }
        // 2: berry bush (t287 — nearest t287 overall must have frame==1 to match t505 tap's PickDistance)
        GameData.Inst near287 = null; double near287D = Double.MAX_VALUE;
        List<GameData.Inst> l287 = data.types.get(287).live;
        for (int k = 0, n = l287.size(); k < n; k++) {
            GameData.Inst it = l287.get(k);
            if (it.dead || (isMap && it.y < -400)) continue;
            double d = Math.hypot(it.x - px, it.y - py);
            if (d < near287D) { near287D = d; near287 = it; }
        }
        if (near287 != null && near287D <= 100.0 && near287D < bestDist
                && near287.frame == 1 && lib.hasLosTo(pb, "interactor", near287)) {
            bestDist = near287D; bestAction = 2;
        }
        // 3: car trunk / hood (t232)
        GameData.Inst near232 = null; double near232D = Double.MAX_VALUE;
        List<GameData.Inst> l232 = data.types.get(232).live;
        for (int k = 0, n = l232.size(); k < n; k++) {
            GameData.Inst it = l232.get(k);
            if (it.dead || (isMap && it.y < -400)) continue;
            double d = Math.hypot(it.x - px, it.y - py);
            if (d < near232D) { near232D = d; near232 = it; }
        }
        if (near232 != null && near232D <= 55.0 && near232D < bestDist
                && (lib.hasLosTo(pb, "interactor", near232) || lib.overlaps(pcb, near232))) {
            bestDist = near232D; bestAction = 3; bestTrunk = near232;
        }
        // 4: waterpump (t435)
        GameData.Inst near435 = null; double near435D = Double.MAX_VALUE;
        List<GameData.Inst> l435 = data.types.get(435).live;
        for (int k = 0, n = l435.size(); k < n; k++) {
            GameData.Inst it = l435.get(k);
            if (it.dead || (isMap && it.y < -400)) continue;
            double d = Math.hypot(it.x - px, it.y - py);
            if (d < near435D) { near435D = d; near435 = it; }
        }
        if (near435 != null && near435D <= 100.0 && near435D < bestDist
                && lib.hasLosTo(pb, "interactor", near435)) {
            bestDist = near435D; bestAction = 4;
        }
        // 8: drivable car / vehicle interact (t854)
        GameData.Inst near854 = null; double near854D = Double.MAX_VALUE;
        List<GameData.Inst> l854 = data.types.get(854).live;
        for (int k = 0, n = l854.size(); k < n; k++) {
            GameData.Inst it = l854.get(k);
            if (it.dead || (isMap && it.y < -400)) continue;
            double d = Math.hypot(it.x - px, it.y - py);
            if (d < near854D) { near854D = d; near854 = it; }
        }
        if (near854 != null && near854D <= 100.0 && near854D < bestDist
                && (lib.hasLosTo(pb, "interactor", near854) || lib.overlaps(pcb, near854))) {
            bestDist = near854D; bestAction = 8;
        }
        // 7: chop tree (t336 frame 10, only when holding an axe: pcb.v3==0 && (pcb.v4==1 || pcb.v4==5))
        if (pcb.vars != null && pcb.vars.length > 4 && Values.num(pcb.vars[3]) == 0
                && (Values.num(pcb.vars[4]) == 1 || Values.num(pcb.vars[4]) == 5)) {
            List<GameData.Inst> l336 = data.types.get(336).live;
            for (int k = 0, n = l336.size(); k < n; k++) {
                GameData.Inst it = l336.get(k);
                if (it.dead || it.frame != 10 || (isMap && it.y < -400)) continue;
                double d = Math.hypot(it.x - px, it.y - py);
                if (d > 100.0 || d >= bestDist) continue;
                if (lib.hasLosTo(pb, "interactor", it)) { bestDist = d; bestAction = 7; }
            }
        }

        globals.put("avalible_interaction", (double) bestAction);
        if (bestAction > 0) {
            btn.opacity = 1.0;
            btn.frame = bestAction;
        } else {
            btn.opacity = 0.5;
            btn.frame = 6;
        }
        for (int k = 0, n = l232.size(); k < n; k++) {
            GameData.Inst tr = l232.get(k);
            if (!tr.dead) tr.visible = (bestAction == 3 && tr == bestTrunk);
        }
    }
    private boolean invWasOpen;
    private double invAnim = 1.0, invSlideT = 1.0, invDimAlpha = 0.0, invTargetY = 0.0;
    private GameData.Inst invDimInst;
    private static final int[] INV_FADE_TYPES = { 22, 489, 495, 496, 497, 491, 492, 493, 494, 1, 5, 19, 24, 6, 763, 764, 769, 925 };
    /** Adds tactile backpack audio (geardrop1 on open, geardrop2 on close), a smooth darkened backdrop dim, and a weighty cubic ease-out rise + fade on inventory open. */
    private void syncInventoryFeel() {
        if (layout == null || (!layout.name.equals("Map") && !layout.name.equals("Tutorial"))) return;
        GameData.Inst bg = firstLive(22);
        boolean invNowOpen = (bg != null && bg.x > -400 && bg.y > -400);
        if (invNowOpen && !invWasOpen) {
            invWasOpen = true;
            invAnim = 0.0;
            invSlideT = 0.0;
            invTargetY = bg.y;
            padDimAlpha = 0.0; pauseDimAlpha = 0.0; perkDimAlpha = 0.0;
            lib.playSimpleSound("geardrop1", -2.5);
        } else if (!invNowOpen && invWasOpen) {
            invWasOpen = false;
            invAnim = 1.0;
            invSlideT = 1.0;
            resetInventoryOpacity();
            lib.playSimpleSound("geardrop2", -2.5);
        }
        double stepDt = dt > 0 ? dt : 0.016;
        if (invNowOpen) {
            if (invSlideT < 1.0) {
                invSlideT = Math.min(1.0, invSlideT + stepDt / 0.09);
                double rem = 1.0 - invSlideT;
                double ease = 1.0 - rem * rem * rem;
                bg.y = invTargetY + (1.0 - ease) * 24.0;
            }
            if (invAnim < 1.0) {
                invAnim = Math.min(1.0, invAnim + stepDt / 0.22);
                double rem = 1.0 - invAnim;
                double ease = 1.0 - rem * rem * rem;
                applyInventoryOpacity(ease);
            }
            invDimAlpha = Math.min(0.45, invDimAlpha + stepDt * (0.45 / 0.22));
        } else if (invDimAlpha > 0.0) {
            invDimAlpha = Math.max(0.0, invDimAlpha - stepDt * (0.45 / 0.18));
        }
        // Maintain dark backdrop dim behind t22 on layer GUI (not added to t333.live so event-sheet Destroy calls never affect it)
        if (invDimAlpha > 0.004) {
            GameData.Layer guiLy = bg != null && bg.layer != null ? bg.layer : null;
            if (guiLy == null) {
                for (int k = 0; k < layout.layers.size(); k++) if (layout.layers.get(k).name.equalsIgnoreCase("GUI")) { guiLy = layout.layers.get(k); break; }
            }
            if (guiLy != null) {
                if (invDimInst == null || invDimInst.dead || invDimInst.layer != guiLy) {
                    GameData.Type t333 = data.types.get(333);
                    GameData.Inst tpl = defaults.get(t333);
                    GameData.Inst dim = tpl != null ? tpl.copy() : new GameData.Inst();
                    dim.type = t333; dim.uid = nextUid++; dim.dead = false;
                    dim.visible = true; dim.angle = 0; dim.hx = 0; dim.hy = 0;
                    dim.layer = guiLy;
                    int idx = bg != null ? guiLy.insts.indexOf(bg) : 0;
                    if (idx < 0) idx = 0;
                    guiLy.insts.add(idx, dim);
                    invDimInst = dim;
                }
                double[] tl = screenToLayer(guiLy, 0, 0), br = screenToLayer(guiLy, viewW, viewH);
                invDimInst.x = tl[0] - 40.0; invDimInst.y = tl[1] - 40.0;
                invDimInst.w = (br[0] - tl[0]) + 80.0; invDimInst.h = (br[1] - tl[1]) + 80.0;
                invDimInst.opacity = invDimAlpha;
                invDimInst.visible = true;
            }
        } else if (invDimInst != null) {
            invDimInst.visible = false;
            invDimInst.opacity = 0.0;
        }
    }
    private void applyInventoryOpacity(double op) {
        for (int ti = 0; ti < INV_FADE_TYPES.length; ti++) {
            int tid = INV_FADE_TYPES[ti];
            if (tid >= data.types.size()) continue;
            List<GameData.Inst> list = data.types.get(tid).live;
            for (int k = 0, n = list.size(); k < n; k++) {
                GameData.Inst in = list.get(k);
                if (in.dead || in.x < -400 || in.y < -400) continue;
                in.opacity = op;
            }
        }
    }
    private void resetInventoryOpacity() {
        for (int ti = 0; ti < INV_FADE_TYPES.length; ti++) {
            int tid = INV_FADE_TYPES[ti];
            if (tid >= data.types.size()) continue;
            List<GameData.Inst> list = data.types.get(tid).live;
            for (int k = 0, n = list.size(); k < n; k++) {
                GameData.Inst in = list.get(k);
                if (!in.dead) in.opacity = 1.0;
            }
        }
    }
    private double rawDt = 0.016;
    private void toggleShowFps() {
        showFps = !showFps;
        lib.savePortPref("port_show_fps", showFps ? "1" : "0");
        lib.playSimpleSound("pad_page", -2.5);
        String label = showFps ? "Show FPS: ON" : "Show FPS: OFF";
        List<GameData.Inst> lbls = data.types.get(408).live;
        for (int k = 0; k < lbls.size(); k++) {
            GameData.Inst l = lbls.get(k);
            if (!l.dead && l.vars != null && l.vars.length > 0 && (int) Values.num(l.vars[0]) == BTN_SHOW_FPS) {
                l.text = label;
                l.textCache = null;
            }
        }
    }

    /** Locks the Mini DAYZ logo (t404) cleanly in the top sky/city header and vertically centers the active menu button stack in the open band above the 48px copyright bar. */
    private void centerMenuScreen(GameData.Layer menuElLy, GameData.Layer ul, GameData.Layer testLy) {
        if (layout == null || !layout.name.equals("Menu")) return;
        // Identify which layer holds the currently active menu buttons (menu_elements for normal menus, test for menu_draw_stick)
        GameData.Layer btnLy = null;
        List<GameData.Inst> allBtns = data.types.get(623).live;
        List<GameData.Inst> activeBtns = new ArrayList<GameData.Inst>(8);
        for (int k = 0, n = allBtns.size(); k < n; k++) {
            GameData.Inst b = allBtns.get(k);
            if (b.dead || !b.visible || b.layer == null || b.y < 0) continue;
            if (b.layer == menuElLy) {
                btnLy = menuElLy;
                activeBtns.add(b);
            }
        }
        if (activeBtns.isEmpty() && testLy != null) {
            for (int k = 0, n = allBtns.size(); k < n; k++) {
                GameData.Inst b = allBtns.get(k);
                if (b.dead || !b.visible || b.layer != testLy || b.y < 0) continue;
                btnLy = testLy;
                activeBtns.add(b);
            }
        }
        if (activeBtns.isEmpty() || btnLy == null) return;

        double[] tl = screenToLayer(btnLy, 0, 0);
        double[] br = screenToLayer(btnLy, viewW, viewH);

        // Check if the Mini DAYZ title logo (t404) is visible and stationary (not mid-slide during from_loader / loader_pic_setup)
        GameData.Inst logo = null;
        if (ul != null && btnLy == menuElLy) {
            List<GameData.Inst> logos = data.types.get(404).live;
            for (int k = 0, n = logos.size(); k < n; k++) {
                GameData.Inst lg = logos.get(k);
                if (lg.dead || !lg.visible || lg.opacity <= 0.05 || lg.layer != ul) continue;
                double[] bst = lg.beh.get("Bullet");
                boolean sliding = bst != null && bst.length > 5 && bst[5] != 0;
                if (!sliding) { logo = lg; break; }
            }
        }

        // Keep t404 pinned in the top dark red/black sky header across all sub-menus (never drag it down into the map)
        if (logo != null) {
            double[] ulTl = screenToLayer(ul, 0, 0);
            double logoH = Math.abs(logo.h);
            double targetLogoCenterScreenY = Math.max(36.0, Math.min(44.0, viewH * 0.115));
            double targetLogoY = ulTl[1] + targetLogoCenterScreenY + (logo.hy - 0.5) * logoH;
            if (Math.abs(logo.y - targetLogoY) > 0.25) logo.y = targetLogoY;
        }

        double bandTop = logo != null ? (tl[1] + 82.0) : (tl[1] + 16.0);
        double bandBot = br[1] - 48.0; // leave exact clearance above the 48px black copyright footer
        double bandH = Math.max(110.0, bandBot - bandTop);

        // Pair each button with its label (t408) before shifting
        List<GameData.Inst> allLbls = data.types.get(408).live;
        List<GameData.Inst> pairedLbls = new ArrayList<GameData.Inst>(activeBtns.size());
        for (int k = 0; k < activeBtns.size(); k++) {
            GameData.Inst b = activeBtns.get(k);
            int bid = (b.vars != null && b.vars.length > 0) ? (int) Values.num(b.vars[0]) : -1;
            GameData.Inst match = null;
            double bestD = 32.0;
            for (int j = 0, ln = allLbls.size(); j < ln; j++) {
                GameData.Inst lb = allLbls.get(j);
                if (lb.dead || lb.layer != btnLy) continue;
                if (bid == BTN_SHOW_FPS && lb.vars != null && lb.vars.length > 0 && (int) Values.num(lb.vars[0]) == bid) {
                    match = lb; break;
                }
                double dx = Math.abs(lb.x - b.x), dy = Math.abs((lb.y + (0.5 - lb.hy) * lb.h) - (b.y + (0.5 - b.hy) * b.h));
                if (dx < 50.0 && dy < bestD) { bestD = dy; match = lb; }
            }
            pairedLbls.add(match);
        }

        // Detect single-column stack vs multi-column (e.g. menu_draw_language) and gently compact pitch if too tall
        boolean singleCol = true;
        double refX = activeBtns.get(0).x;
        for (int k = 1; k < activeBtns.size(); k++) {
            if (Math.abs(activeBtns.get(k).x - refX) > 20.0) { singleCol = false; break; }
        }
        if (singleCol && activeBtns.size() >= 2) {
            int bn = activeBtns.size();
            for (int i = 1; i < bn; i++) {
                GameData.Inst kb = activeBtns.get(i), kl = pairedLbls.get(i);
                int j = i - 1;
                while (j >= 0 && activeBtns.get(j).y > kb.y) {
                    activeBtns.set(j + 1, activeBtns.get(j));
                    pairedLbls.set(j + 1, pairedLbls.get(j));
                    j--;
                }
                activeBtns.set(j + 1, kb);
                pairedLbls.set(j + 1, kl);
            }
            double bh = Math.abs(activeBtns.get(0).h);
            double maxBtnSpan = bandH - 10.0;
            double wantPitch = Math.min(34.0, Math.max(26.0, (maxBtnSpan - bh) / (bn - 1)));
            double targetPitch = Math.min(34.0, Math.max(28.0, Values.num(globals.get("Menu_btn_margins"))));
            if (targetPitch <= 10.0) targetPitch = 32.0;
            if ((bn - 1) * targetPitch + bh > maxBtnSpan) targetPitch = wantPitch;
            double y0 = activeBtns.get(0).y;
            for (int k = 0; k < bn; k++) {
                double ny = y0 + k * targetPitch;
                double ddy = ny - activeBtns.get(k).y;
                if (Math.abs(ddy) > 0.25) {
                    activeBtns.get(k).y = ny;
                    GameData.Inst lb = pairedLbls.get(k);
                    if (lb != null) lb.y += ddy;
                }
            }
        }

        double minTop = 1e18, maxBot = -1e18;
        for (int k = 0; k < activeBtns.size(); k++) {
            GameData.Inst b = activeBtns.get(k);
            double ah = Math.abs(b.h);
            double top = b.y - b.hy * ah;
            double bot = top + ah;
            if (top < minTop) minTop = top;
            if (bot > maxBot) maxBot = bot;
        }
        double btnSpan = maxBot - minTop;
        double targetBtnTop = bandTop + Math.max(0.0, (bandH - btnSpan) * 0.5);
        double shiftY = targetBtnTop - minTop;
        if (Math.abs(shiftY) > 0.25) {
            for (int k = 0; k < activeBtns.size(); k++) {
                activeBtns.get(k).y += shiftY;
                GameData.Inst lb = pairedLbls.get(k);
                if (lb != null) lb.y += shiftY;
            }
        }
        // Keep unlock notification badges (t745 / t851) anchored to ImagePoint 2 of Unlocks button (t623 v0==20)
        if (btnLy == menuElLy && data.types.size() > 851) {
            GameData.Inst unlocksBtn = null;
            for (int k = 0; k < activeBtns.size(); k++) {
                GameData.Inst b = activeBtns.get(k);
                if (b.vars != null && b.vars.length > 0 && (int) Values.num(b.vars[0]) == 20) { unlocksBtn = b; break; }
            }
            if (unlocksBtn != null) {
                double bx2 = lib.imagePoint(unlocksBtn, 2.0, true), by2 = lib.imagePoint(unlocksBtn, 2.0, false);
                List<GameData.Inst> l745 = data.types.get(745).live;
                for (int k = 0; k < l745.size(); k++) { GameData.Inst ic = l745.get(k); if (!ic.dead && ic.layer == menuElLy) { ic.x = bx2; ic.y = by2; } }
                List<GameData.Inst> l851 = data.types.get(851).live;
                for (int k = 0; k < l851.size(); k++) { GameData.Inst ic = l851.get(k); if (!ic.dead && ic.layer == menuElLy) { ic.x = bx2; ic.y = by2; } }
            }
        }
    }

    /** Adds a native "Show FPS: ON/OFF" button to Main Menu Options right above Back (t623 v0==5). */
    private void injectMenuShowFpsButton() {
        List<GameData.Inst> btns = data.types.get(623).live;
        GameData.Inst backBtn = null;
        for (int k = 0; k < btns.size(); k++) {
            GameData.Inst b = btns.get(k);
            if (b.dead || b.layer == null || !b.layer.name.equalsIgnoreCase("menu_elements")) continue;
            int bid = (b.vars != null && b.vars.length > 0) ? (int) Values.num(b.vars[0]) : -1;
            if (bid == BTN_SHOW_FPS) return;
            if (bid == 5) backBtn = b;
        }
        if (backBtn == null) return;
        double margin = Values.num(globals.get("Menu_btn_margins"));
        if (margin <= 10.0) margin = 48.0;
        double slotY = backBtn.y;
        GameData.Inst backLbl = null, refLbl = null;
        List<GameData.Inst> lbls = data.types.get(408).live;
        for (int k = 0; k < lbls.size(); k++) {
            GameData.Inst l = lbls.get(k);
            if (l.dead || l.layer == null || !l.layer.name.equalsIgnoreCase("menu_elements")) continue;
            if (refLbl == null) refLbl = l;
            if (Math.abs(l.x - backBtn.x) < 40.0 && Math.abs(l.y - slotY) < 25.0) backLbl = l;
        }
        backBtn.y += margin;
        if (backLbl != null) backLbl.y += margin;

        GameData.Inst btn = create(data.types.get(623), "menu_elements", backBtn.x, slotY);
        if (btn == null) return;
        btn.w = backBtn.w; btn.h = backBtn.h; btn.anim = backBtn.anim; btn.frame = backBtn.frame;
        if (btn.vars == null || btn.vars.length == 0) btn.vars = new Object[]{ (double) BTN_SHOW_FPS };
        else btn.vars[0] = (double) BTN_SHOW_FPS;

        GameData.Inst lbl = create(data.types.get(408), "menu_elements", btn.x, btn.y - btn.h * btn.hy);
        if (lbl != null) {
            if (refLbl != null) {
                lbl.font = refLbl.font; lbl.color = refLbl.color; lbl.lineOffset = refLbl.lineOffset;
            }
            lbl.w = btn.w; lbl.h = btn.h; lbl.hx = 0.5; lbl.hy = 0.0; lbl.halign = 1; lbl.valign = 1;
            lbl.text = showFps ? "Show FPS: ON" : "Show FPS: OFF";
            lbl.textCache = null;
            if (lbl.vars == null || lbl.vars.length == 0) lbl.vars = new Object[]{ (double) BTN_SHOW_FPS };
            else lbl.vars[0] = (double) BTN_SHOW_FPS;
        }
    }

    /** Adds a native "Show FPS: ON/OFF" button into the unused ImagePoint 4 slot of the in-game Options panel (t431). */
    private void injectPauseShowFpsButton() {
        GameData.Inst panel = null;
        List<GameData.Inst> panels = data.types.get(431).live;
        for (int k = 0; k < panels.size(); k++) {
            GameData.Inst p = panels.get(k);
            if (!p.dead && p.layer != null && p.layer.name.equalsIgnoreCase("GUI_elements") && p.x > -400 && p.y > -400) {
                panel = p; break;
            }
        }
        if (panel == null) return;
        GameData.Inst refBtn = null;
        List<GameData.Inst> btns = data.types.get(623).live;
        for (int k = 0; k < btns.size(); k++) {
            GameData.Inst b = btns.get(k);
            if (b.dead || b.layer == null || !b.layer.name.equalsIgnoreCase("GUI_elements")) continue;
            int bid = (b.vars != null && b.vars.length > 0) ? (int) Values.num(b.vars[0]) : -1;
            if (bid == BTN_SHOW_FPS) return;
            if (refBtn == null || bid == 4) refBtn = b;
        }
        GameData.Inst refLbl = null;
        List<GameData.Inst> lbls = data.types.get(408).live;
        for (int k = 0; k < lbls.size(); k++) {
            GameData.Inst l = lbls.get(k);
            if (!l.dead && l.layer != null && l.layer.name.equalsIgnoreCase("GUI_elements") && l.x > -400 && l.y > -400) {
                refLbl = l; break;
            }
        }
        double bx = lib.imagePoint(panel, 4.0, true), by = lib.imagePoint(panel, 4.0, false);
        GameData.Inst btn = create(data.types.get(623), "GUI_elements", bx, by);
        if (btn == null) return;
        if (refBtn != null) {
            btn.w = refBtn.w; btn.h = refBtn.h; btn.anim = refBtn.anim; btn.frame = refBtn.frame;
        }
        if (btn.vars == null || btn.vars.length == 0) btn.vars = new Object[]{ (double) BTN_SHOW_FPS };
        else btn.vars[0] = (double) BTN_SHOW_FPS;

        GameData.Inst lbl = create(data.types.get(408), "GUI_elements", btn.x, btn.y - btn.h * btn.hy);
        if (lbl != null) {
            if (refLbl != null) {
                lbl.font = refLbl.font; lbl.color = refLbl.color; lbl.lineOffset = refLbl.lineOffset;
            }
            lbl.w = btn.w; lbl.h = btn.h; lbl.hx = 0.5; lbl.hy = 0.0; lbl.halign = 1; lbl.valign = 1;
            lbl.text = showFps ? "Show FPS: ON" : "Show FPS: OFF";
            lbl.textCache = null;
            if (lbl.vars == null || lbl.vars.length == 0) lbl.vars = new Object[]{ (double) BTN_SHOW_FPS };
            else lbl.vars[0] = (double) BTN_SHOW_FPS;
        }
    }

    private boolean pauseWasOpen;
    private double pauseAnim = 1.0, pauseCurOffY = 0.0, pauseDimAlpha = 0.0;
    private GameData.Inst pauseDimInst;
    private static final int[] PAUSE_UI_TYPES = { 623, 408, 654, 633, 720, 721, 846 };
    /** Adds the same smooth darkened backdrop dim, sleek cubic ease-out rise & fade, and subtle tactile audio to the Pause/Settings menu (t279 -> t431), using unscaled rawDt so it animates smoothly even when timeScale=0. */
    private void syncPauseMenuFeel() {
        if (layout == null || (!layout.name.equals("Map") && !layout.name.equals("Tutorial"))) return;
        GameData.Inst panel = null;
        List<GameData.Inst> panels = data.types.get(431).live;
        for (int k = 0, n = panels.size(); k < n; k++) {
            GameData.Inst p = panels.get(k);
            if (!p.dead && p.layer != null && p.layer.name.equalsIgnoreCase("GUI_elements") && p.x > -400 && p.y > -400) {
                panel = p;
                break;
            }
        }
        double stepDt = rawDt > 0 ? rawDt : 0.016;
        if (panel != null) {
            if (!pauseWasOpen) {
                pauseWasOpen = true;
                pauseAnim = 0.0;
                pauseCurOffY = 0.0;
                invDimAlpha = 0.0; padDimAlpha = 0.0; perkDimAlpha = 0.0;
                lib.playSimpleSound("pad_page", -2.0);
            }
            if (pauseAnim < 1.0) {
                pauseAnim = Math.min(1.0, pauseAnim + stepDt / 0.18);
                double rem = 1.0 - pauseAnim;
                double ease = 1.0 - rem * rem * rem;
                double wantOffY = (1.0 - ease) * 18.0;
                double deltaY = wantOffY - pauseCurOffY;
                if (Math.abs(deltaY) > 1e-4) {
                    panel.y += deltaY;
                    for (int ti = 0; ti < PAUSE_UI_TYPES.length; ti++) {
                        List<GameData.Inst> list = data.types.get(PAUSE_UI_TYPES[ti]).live;
                        for (int k = 0, n = list.size(); k < n; k++) {
                            GameData.Inst in = list.get(k);
                            if (in.dead || in.layer == null || !in.layer.name.equalsIgnoreCase("GUI_elements")) continue;
                            if (!isPinnedToAny(in)) in.y += deltaY;
                        }
                    }
                    pauseCurOffY = wantOffY;
                }
                panel.opacity = ease;
                for (int ti = 0; ti < PAUSE_UI_TYPES.length; ti++) {
                    List<GameData.Inst> list = data.types.get(PAUSE_UI_TYPES[ti]).live;
                    for (int k = 0, n = list.size(); k < n; k++) {
                        GameData.Inst in = list.get(k);
                        if (in.dead || in.layer == null || !in.layer.name.equalsIgnoreCase("GUI_elements")) continue;
                        in.opacity = ease;
                    }
                }
            }
            pauseDimAlpha = Math.min(0.45, pauseDimAlpha + stepDt * (0.45 / 0.18));
        } else {
            if (pauseWasOpen) {
                pauseWasOpen = false;
                pauseAnim = 1.0;
                pauseCurOffY = 0.0;
                lib.playSimpleSound("pad_page", -3.0);
            }
            if (pauseDimAlpha > 0.0) {
                pauseDimAlpha = Math.max(0.0, pauseDimAlpha - stepDt * (0.45 / 0.16));
            }
        }
        if (pauseDimAlpha > 0.004) {
            GameData.Layer pLy = panel != null && panel.layer != null ? panel.layer : null;
            if (pLy == null) {
                for (int k = 0; k < layout.layers.size(); k++) if (layout.layers.get(k).name.equalsIgnoreCase("GUI_elements")) { pLy = layout.layers.get(k); break; }
            }
            if (pLy != null) {
                if (pauseDimInst == null || pauseDimInst.dead || pauseDimInst.layer != pLy) {
                    GameData.Type t333 = data.types.get(333);
                    GameData.Inst tpl = defaults.get(t333);
                    GameData.Inst dim = tpl != null ? tpl.copy() : new GameData.Inst();
                    dim.type = t333; dim.uid = nextUid++; dim.dead = false;
                    dim.visible = true; dim.angle = 0; dim.hx = 0; dim.hy = 0;
                    dim.layer = pLy;
                    int idx = panel != null ? pLy.insts.indexOf(panel) : 0;
                    if (idx < 0) idx = 0;
                    pLy.insts.add(idx, dim);
                    pauseDimInst = dim;
                } else if (panel != null) {
                    int dimIdx = pLy.insts.indexOf(pauseDimInst);
                    int panIdx = pLy.insts.indexOf(panel);
                    if (panIdx >= 0 && dimIdx != panIdx - 1) {
                        pLy.insts.remove(pauseDimInst);
                        panIdx = pLy.insts.indexOf(panel);
                        pLy.insts.add(Math.max(0, panIdx), pauseDimInst);
                    }
                }
                double[] tl = screenToLayer(pLy, 0, 0), br = screenToLayer(pLy, viewW, viewH);
                pauseDimInst.x = tl[0] - 40.0; pauseDimInst.y = tl[1] - 40.0;
                pauseDimInst.w = (br[0] - tl[0]) + 80.0; pauseDimInst.h = (br[1] - tl[1]) + 80.0;
                pauseDimInst.opacity = pauseDimAlpha;
                pauseDimInst.visible = true;
            }
        } else if (pauseDimInst != null) {
            pauseDimInst.visible = false;
            pauseDimInst.opacity = 0.0;
        }
    }
    private boolean perkWasOpen;
    private int perkLastTab = -1;
    private double perkAnim = 1.0, perkCurOffY = 0.0, perkDimAlpha = 0.0;
    private GameData.Inst perkDimInst;
    private final Map<Integer, Double> perkBaseOp = new HashMap<Integer, Double>();
    private static final int[] PERK_UI_TYPES = { 625, 654, 544, 598, 648, 408, 543, 597, 747, 748, 749 };
    /** Adds the same smooth darkened backdrop dim, cubic ease-out rise & fade (preserving unlearned perk icon opacity), and tactile audio to the Perks & Stats menu (perkmenu_on / Perkmenu_tab). */
    private void syncPerksMenuFeel() {
        if (layout == null || (!layout.name.equals("Map") && !layout.name.equals("Tutorial"))) return;
        boolean isOpen = Values.num(globals.get("perkmenu_on")) != 0;
        int curTab = (int) Values.num(globals.get("Perkmenu_tab"));
        double stepDt = rawDt > 0 ? rawDt : 0.016;
        if (isOpen) {
            if (!perkWasOpen) {
                perkWasOpen = true;
                perkLastTab = curTab;
                perkAnim = 0.0;
                perkCurOffY = 0.0;
                perkBaseOp.clear();
                invDimAlpha = 0.0; padDimAlpha = 0.0; pauseDimAlpha = 0.0;
                lib.playSimpleSound("pad_page", -2.0);
            } else if (curTab != perkLastTab) {
                perkLastTab = curTab;
                perkAnim = 0.30;
                perkCurOffY = 0.0;
                perkBaseOp.clear();
                lib.playSimpleSound("pad_page", -4.0);
            }
            if (perkAnim < 1.0) {
                perkAnim = Math.min(1.0, perkAnim + stepDt / 0.18);
                double rem = 1.0 - perkAnim;
                double ease = 1.0 - rem * rem * rem;
                double wantOffY = (1.0 - ease) * 18.0;
                double deltaY = wantOffY - perkCurOffY;
                for (int ti = 0; ti < PERK_UI_TYPES.length; ti++) {
                    List<GameData.Inst> list = data.types.get(PERK_UI_TYPES[ti]).live;
                    for (int k = 0, n = list.size(); k < n; k++) {
                        GameData.Inst in = list.get(k);
                        if (in.dead || in == perkDimInst || in.layer == null || !in.layer.name.equalsIgnoreCase("GUI_elements")) continue;
                        if (Math.abs(deltaY) > 1e-4 && !isPinnedToAny(in)) in.y += deltaY;
                        Double base = perkBaseOp.get(in.uid);
                        if (base == null) {
                            base = in.opacity;
                            perkBaseOp.put(in.uid, base);
                        }
                        in.opacity = base * ease;
                    }
                }
                perkCurOffY = wantOffY;
            }
            perkDimAlpha = Math.min(0.45, perkDimAlpha + stepDt * (0.45 / 0.18));
        } else {
            if (perkWasOpen) {
                perkWasOpen = false;
                perkLastTab = -1;
                perkAnim = 1.0;
                perkCurOffY = 0.0;
                perkBaseOp.clear();
                lib.playSimpleSound("pad_page", -3.0);
            }
            if (perkDimAlpha > 0.0) {
                perkDimAlpha = Math.max(0.0, perkDimAlpha - stepDt * (0.45 / 0.16));
            }
        }
        if (perkDimAlpha > 0.004) {
            GameData.Layer pLy = lyGuiElements;
            if (pLy == null) {
                for (int k = 0; k < layout.layers.size(); k++) if (layout.layers.get(k).name.equalsIgnoreCase("GUI_elements")) { pLy = layout.layers.get(k); break; }
            }
            if (pLy != null) {
                int minIdx = pLy.insts.size();
                for (int ti = 0; ti < 2; ti++) {
                    List<GameData.Inst> anchors = data.types.get(PERK_UI_TYPES[ti]).live;
                    for (int k = 0, n = anchors.size(); k < n; k++) {
                        GameData.Inst a = anchors.get(k);
                        if (a.dead || a.layer != pLy) continue;
                        int idx = pLy.insts.indexOf(a);
                        if (idx >= 0 && idx < minIdx) minIdx = idx;
                    }
                }
                if (minIdx == pLy.insts.size()) minIdx = 0;
                if (perkDimInst == null || perkDimInst.dead || perkDimInst.layer != pLy) {
                    GameData.Type t333 = data.types.get(333);
                    GameData.Inst tpl = defaults.get(t333);
                    GameData.Inst dim = tpl != null ? tpl.copy() : new GameData.Inst();
                    dim.type = t333; dim.uid = nextUid++; dim.dead = false;
                    dim.visible = true; dim.angle = 0; dim.hx = 0; dim.hy = 0;
                    dim.layer = pLy;
                    pLy.insts.add(Math.max(0, minIdx), dim);
                    perkDimInst = dim;
                } else {
                    int dimIdx = pLy.insts.indexOf(perkDimInst);
                    if (dimIdx > minIdx) {
                        pLy.insts.remove(perkDimInst);
                        if (minIdx > pLy.insts.size()) minIdx = pLy.insts.size();
                        pLy.insts.add(Math.max(0, minIdx), perkDimInst);
                    }
                }
                double[] tl = screenToLayer(pLy, 0, 0), br = screenToLayer(pLy, viewW, viewH);
                perkDimInst.x = tl[0] - 40.0; perkDimInst.y = tl[1] - 40.0;
                perkDimInst.w = (br[0] - tl[0]) + 80.0; perkDimInst.h = (br[1] - tl[1]) + 80.0;
                perkDimInst.opacity = perkDimAlpha;
                perkDimInst.visible = true;
            }
        } else if (perkDimInst != null) {
            perkDimInst.visible = false;
            perkDimInst.opacity = 0.0;
        }
    }
    private void updateStick() {
        if (!floatingStick || layout == null || !layout.name.equals("Map")) return;
        boolean show = stickTouch != -1;
        for (int t : new int[]{T_BASE, T_HANDLE, T_SHADOW}) for (GameData.Inst i : data.types.get(t).live) i.visible = show;
    }
    private boolean wasInCar;
    private int lastDrivenCarUid = -1;
    /** Keeps vehicle entry/exit clean (safe door-side exit unstuck, clears floating joystick on entry, spaces coupled pedals cleanly, and keeps fuel/HP bars & warning icons live). */
    private void syncVehicleState() {
        if (layout == null || !layout.name.equals("Map")) return;
        GameData.Inst pc = firstLive(172), pb = firstLive(184);
        if (pc == null || pb == null) return;
        boolean inCar = pc.vars != null && pc.vars.length > 44 && Values.num(pc.vars[44]) != 0;
        int carUid = pc.vars != null && pc.vars.length > 45 ? (int) Values.num(pc.vars[45]) : -1;
        if (inCar) {
            if (!wasInCar) {
                wasInCar = true;
                stickTouch = -1; // dismiss floating joystick immediately on entering a vehicle
            }
            if (carUid > 0) lastDrivenCarUid = carUid;
            GameData.Inst car = carUid > 0 ? byUid(carUid) : null;
            // Continuously sync vehicle Fuel bar (t462), HP bar (t463), and warning icons (t25 disable, t26 no-fuel) every tick
            if (car != null && !car.dead && car.vars != null && car.vars.length >= 6) {
                double hp = Math.max(0.0, Values.num(car.vars[1]));
                double maxHp = Math.max(1.0, Values.num(car.vars[2]));
                double fuel = Math.max(0.0, Values.num(car.vars[3]));
                double maxFuel = Math.max(1.0, Values.num(car.vars[4]));
                boolean broken = Values.num(car.vars[5]) != 0 || hp < maxHp * 0.25;
                double fuelH = Math.max(0.0, Math.min(70.0, (70.0 / maxFuel) * fuel));
                double hpH = Math.max(0.0, Math.min(70.0, (70.0 / maxHp) * hp));
                List<GameData.Inst> fBars = data.types.get(462).live;
                for (int k = 0, n = fBars.size(); k < n; k++) {
                    GameData.Inst b = fBars.get(k);
                    if (!b.dead && b.layer != null && b.layer.name.equalsIgnoreCase("GUI_controls")) b.h = fuelH;
                }
                List<GameData.Inst> hBars = data.types.get(463).live;
                for (int k = 0, n = hBars.size(); k < n; k++) {
                    GameData.Inst b = hBars.get(k);
                    if (!b.dead && b.layer != null && b.layer.name.equalsIgnoreCase("GUI_controls")) b.h = hpH;
                }
                boolean lowFuel = fuel <= 0.5 || fuelH < 15.0;
                List<GameData.Inst> disIcons = data.types.get(25).live;
                for (int k = 0, n = disIcons.size(); k < n; k++) {
                    GameData.Inst ic = disIcons.get(k);
                    if (!ic.dead && ic.layer != null && ic.layer.name.equalsIgnoreCase("GUI_controls")) ic.visible = broken;
                }
                List<GameData.Inst> nfIcons = data.types.get(26).live;
                for (int k = 0, n = nfIcons.size(); k < n; k++) {
                    GameData.Inst ic = nfIcons.get(k);
                    if (!ic.dead && ic.layer != null && ic.layer.name.equalsIgnoreCase("GUI_controls")) ic.visible = lowFuel;
                }
            }
            // Ensure stick_pos_X/Y have sane on-screen defaults and keep gas/reverse pedals (t802/t803) & wheel buttons (t800/t801) cleanly spaced without EVER overlapping
            GameData.Layer uiLy = null;
            for (int k = 0; k < layout.layers.size(); k++) {
                if (layout.layers.get(k).name.equalsIgnoreCase("GUI_elements")) { uiLy = layout.layers.get(k); break; }
            }
            if (uiLy != null) {
                double[] tl = screenToLayer(uiLy, 0, 0), br = screenToLayer(uiLy, viewW, viewH);
                double sx = Values.num(globals.get("stick_pos_X")), sy = Values.num(globals.get("stick_pos_Y"));
                double minX = tl[0] + 64.0, maxX = br[0] - 64.0;
                double minY = tl[1] + 96.0, maxY = br[1] - 96.0;
                if (sx < minX || sx > maxX) globals.put("stick_pos_X", tl[0] + Math.max(76.0, (br[0] - tl[0]) * 0.14));
                if (sy < minY || sy > maxY) globals.put("stick_pos_Y", tl[1] + (br[1] - tl[1]) * 0.62);
                // Space gas (t802) and reverse (t803) as a coupled vertical pair with a crisp 12px gap
                GameData.Inst gas = null, rev = null;
                for (GameData.Inst b : data.types.get(802).live) if (!b.dead && b.layer == uiLy) { gas = b; break; }
                for (GameData.Inst b : data.types.get(803).live) if (!b.dead && b.layer == uiLy) { rev = b; break; }
                if (gas != null && rev != null) {
                    double gh = Math.abs(gas.h), rh = Math.abs(rev.h), gap = 12.0;
                    double halfSpan = (gh + rh + gap) * 0.5;
                    double pairX = Math.max(tl[0] + Math.abs(gas.w) * 0.5 + 12.0, Math.min(br[0] - Math.abs(gas.w) * 0.5 - 12.0, gas.x));
                    double pairCy = (gas.y + rev.y) * 0.5;
                    pairCy = Math.max(tl[1] + halfSpan + 10.0, Math.min(br[1] - halfSpan - 10.0, pairCy));
                    gas.x = pairX; rev.x = pairX;
                    gas.y = pairCy - halfSpan + gas.hy * gh;
                    rev.y = pairCy + halfSpan - (1.0 - rev.hy) * rh;
                }
                // Keep steering buttons (t800 left, t801 right) cleanly separated side-by-side & exit button (t804) inside bounds
                GameData.Inst wL = null, wR = null, exitB = null;
                for (GameData.Inst b : data.types.get(800).live) if (!b.dead && b.layer == uiLy) { wL = b; break; }
                for (GameData.Inst b : data.types.get(801).live) if (!b.dead && b.layer == uiLy) { wR = b; break; }
                for (GameData.Inst b : data.types.get(804).live) if (!b.dead && b.layer == uiLy) { exitB = b; break; }
                if (wL != null && wR != null) {
                    double rW = Math.abs(wR.w), lW = Math.abs(wL.w), wGap = 14.0;
                    double rRight = br[0] - 14.0;
                    wR.x = rRight - (1.0 - wR.hx) * rW;
                    double lRight = (rRight - rW) - wGap;
                    wL.x = lRight - (1.0 - wL.hx) * lW;
                    double wy = Math.max(tl[1] + Math.abs(wL.h) * 0.5 + 12.0, Math.min(br[1] - Math.abs(wL.h) * 0.5 - 12.0, wL.y));
                    wL.y = wy; wR.y = wy;
                }
                if (exitB != null) {
                    double ew = Math.abs(exitB.w), eh = Math.abs(exitB.h);
                    double left = exitB.x - exitB.hx * ew, top = exitB.y - exitB.hy * eh;
                    if (left < tl[0] + 8.0) exitB.x += (tl[0] + 8.0) - left;
                    else if (left + ew > br[0] - 8.0) exitB.x -= (left + ew) - (br[0] - 8.0);
                    if (top < tl[1] + 8.0) exitB.y += (tl[1] + 8.0) - top;
                    else if (top + eh > br[1] - 8.0) exitB.y -= (top + eh) - (br[1] - 8.0);
                }
            }
        } else if (wasInCar) {
            wasInCar = false;
            // Player just exited a vehicle: Game_events leaves t184 at the center of the solid car body!
            // Place t184 cleanly outside the side door (left/right perpendicular to car angle) on guaranteed solid-free ground.
            if (lib.solidHit(pb)) {
                GameData.Inst car = lastDrivenCarUid > 0 ? byUid(lastDrivenCarUid) : null;
                double ang = (car != null && !car.dead) ? car.angle : 0.0;
                double cx = (car != null && !car.dead) ? car.x : pb.x;
                double cy = (car != null && !car.dead) ? car.y : pb.y;
                double px = -Math.sin(ang), py = Math.cos(ang); // perpendicular (door side)
                double fx = Math.cos(ang), fy = Math.sin(ang);  // forward/backward fallback
                double[] dists = { 34.0, 44.0, 56.0, 68.0 };
                double[][] dirs = { { px, py }, { -px, -py }, { fx, fy }, { -fx, -fy } };
                boolean freed = false;
                for (int ri = 0; ri < dists.length && !freed; ri++) {
                    for (int di = 0; di < dirs.length; di++) {
                        pb.x = cx + dirs[di][0] * dists[ri];
                        pb.y = cy + dirs[di][1] * dists[ri];
                        if (!lib.solidHit(pb) && !overlapsOutdoorBuilding(pb.x, pb.y, 10.0, 10.0, 4.0)) {
                            freed = true;
                            break;
                        }
                    }
                }
                if (!freed) {
                    pb.x = cx; pb.y = cy;
                    lib.pushOutSolidNearest(pb, 80);
                }
                pc.x = pb.x; pc.y = pb.y;
                syncPlayerRig();
            }
            lastDrivenCarUid = -1;
        }
    }
    /** Returns true when the night darkness overlay (t231) is actively darkened to >= 50% opacity (or inside an underground bunker). */
    public boolean isDarkEnoughForStealth() {
        if (Values.num(globals.get("inBunker")) != 0.0) return true;
        if (data.types.size() <= 231) return true;
        List<GameData.Inst> nights = data.types.get(231).live;
        for (int k = 0, n = nights.size(); k < n; k++) {
            GameData.Inst o = nights.get(k);
            if (!o.dead && o.visible && o.w > 10.0) {
                return o.opacity >= 0.50;
            }
        }
        return false;
    }

    /** Ensures active night darkness overlay (t231), NVG tint (t701), and fullscreen fade covers (t333 on Loading/Death/Menu) cover ultra-wide Android viewports completely. */
    private void syncNightOverlayBounds() {
        if (layout == null) return;
        if (data.types.size() > 333) {
            List<GameData.Inst> fades = data.types.get(333).live;
            for (int k = 0, n = fades.size(); k < n; k++) {
                GameData.Inst o = fades.get(k);
                if (o.dead || !o.visible || o.opacity <= 0.004 || o.layer == null || o == invDimInst || o == padDimInst || o == pauseDimInst) continue;
                String ln = o.layer.name;
                boolean coverLayer = ln.equalsIgnoreCase("Deadscreen") || ln.equalsIgnoreCase("fade")
                        || ln.equalsIgnoreCase("menu_elements") || ln.equalsIgnoreCase("update_elements");
                if (coverLayer && Math.abs(o.w) > 100.0 && Math.abs(o.h) > 100.0) {
                    double[] tl = screenToLayer(o.layer, 0, 0), br = screenToLayer(o.layer, viewW, viewH);
                    double wantW = (br[0] - tl[0]) + 80.0;
                    double wantH = (br[1] - tl[1]) + 80.0;
                    o.w = wantW; o.h = wantH;
                    o.x = (tl[0] - 40.0) + o.hx * wantW;
                    o.y = (tl[1] - 40.0) + o.hy * wantH;
                }
            }
        }
        if (!layout.name.equals("Map") && !layout.name.equals("Tutorial")) return;
        double baseW = Math.max(viewW, 100.0);
        double baseH = Math.max(viewH, 100.0);
        if (data.types.size() > 231) {
            List<GameData.Inst> nights = data.types.get(231).live;
            for (int k = 0, n = nights.size(); k < n; k++) {
                GameData.Inst o = nights.get(k);
                if (o.dead || !o.visible || o.opacity <= 0.004 || o.w <= 10.0) continue;
                double sc = (o.layer != null && o.layer.scale > 0.0) ? o.layer.scale : 1.0;
                double minW = baseW / sc + 160.0;
                double minH = baseH / sc + 160.0;
                if (o.w < minW) o.w = minW;
                if (o.h < minH) o.h = minH;
                if (o.layer != null && o.layer.insts.size() > 1 && o.layer.insts.get(0) != o) {
                    o.layer.insts.remove(o);
                    o.layer.insts.add(0, o);
                }
            }
        }
        if (data.types.size() > 701) {
            List<GameData.Inst> nvgs = data.types.get(701).live;
            for (int k = 0, n = nvgs.size(); k < n; k++) {
                GameData.Inst o = nvgs.get(k);
                if (o.dead || !o.visible || o.opacity <= 0.004 || o.w <= 100.0) continue;
                double sc = (o.layer != null && o.layer.scale > 0.0) ? o.layer.scale : 1.0;
                double minW = baseW / sc + 160.0;
                double minH = baseH / sc + 160.0;
                if (o.w < minW) o.w = minW;
                if (o.h < minH) o.h = minH;
            }
        }
    }

    /** Runs right after lib.updatePins(): anchors car hood smoke (t816) above the car body & rear tire dirt (t807) behind the wheels,
     *  and adds smooth sub-30-degree visual angle interpolation + engine/road suspension bounce to t805 (UAZ) and t813 (Volga). */
    private void syncVehicleVisuals() {
        if (layout == null || !layout.name.equals("Map")) return;
        GameData.Layer smokeLy = null, dirtLy = null;
        for (int k = 0; k < layout.layers.size(); k++) {
            GameData.Layer l = layout.layers.get(k);
            if (l.name.equalsIgnoreCase("Rain")) smokeLy = l;
            else if (l.name.equalsIgnoreCase("items_on_ground")) dirtLy = l;
        }
        GameData.Inst pc = firstLive(172);
        boolean inCar = pc != null && pc.vars != null && pc.vars.length > 44 && Values.num(pc.vars[44]) != 0;
        int drivenUid = (inCar && pc.vars.length > 45) ? (int) Values.num(pc.vars[45]) : -1;

        // 1. Fluid sub-frame visual tilt & lively engine/suspension motion for UAZ (t805->t806) and Volga (t813->t812)
        int[] baseIds = { 806, 812 };
        int[] bodyIds = { 805, 813 };
        for (int vi = 0; vi < 2; vi++) {
            List<GameData.Inst> cars = data.types.get(baseIds[vi]).live;
            int bodyTid = bodyIds[vi];
            for (int k = 0, n = cars.size(); k < n; k++) {
                GameData.Inst car = cars.get(k);
                if (car.dead || car.y < -400) continue;
                GameData.Inst body = null;
                if (car.partners != null) {
                    for (int pi = 0; pi < car.partners.size(); pi++) {
                        GameData.Inst p = car.partners.get(pi);
                        if (p != null && !p.dead && p.type.index == bodyTid) { body = p; break; }
                    }
                }
                if (body == null) continue;
                double[] cst = car.beh.get("Vehicle");
                double spd = (cst != null && cst.length > Lib.C_S) ? cst[Lib.C_S] : 0.0;
                double maxSpd = (cst != null && cst.length > 0 && cst[0] > 1.0) ? cst[0] : 225.0;
                double moveAng = (cst != null && cst.length > Lib.C_M) ? cst[Lib.C_M] : car.angle;
                double absSpd = Math.abs(spd);
                double spdFrac = Math.min(1.0, absSpd / maxSpd);
                boolean fuelOk = car.vars != null && car.vars.length > 5 && Values.num(car.vars[3]) > 0 && Values.num(car.vars[5]) == 0;
                boolean engineRunning = (car.uid == drivenUid) && fuelOk;

                // Smooth residual tilt within each 30-degree sprite frame (makes turning feel continuous instead of rigid 30-degree snaps!)
                double deg = ((Math.toDegrees(car.angle) % 360.0) + 360.0) % 360.0;
                double snapped = Math.round(deg / 30.0) * 30.0;
                double residualDeg = deg - snapped;
                if (residualDeg > 180.0) residualDeg -= 360.0;
                if (residualDeg < -180.0) residualDeg += 360.0;
                // Add subtle steering drift lean when carving a turn at speed
                double driftDiff = Math.atan2(Math.sin(car.angle - moveAng), Math.cos(car.angle - moveAng));
                double leanDeg = Math.max(-3.0, Math.min(3.0, Math.toDegrees(driftDiff) * 0.14 * spdFrac));
                double vibDeg = engineRunning ? Math.sin(time * (22.0 + spdFrac * 18.0)) * (0.35 + spdFrac * 1.1) : 0.0;
                body.angle = Math.toRadians(residualDeg * 0.45 + leanDeg + vibDeg);

                // Subtle idle engine rumble + lively road suspension bounce while moving
                if (engineRunning || absSpd > 8.0) {
                    double idleHum = engineRunning ? Math.sin(time * 36.0) * 0.40 : 0.0;
                    double roadBounce = spdFrac > 0.03 ? (Math.sin(time * (14.0 + spdFrac * 12.0)) * 1.15 * spdFrac) : 0.0;
                    body.y += idleHum + roadBounce;
                }
            }
        }

        // 2. Anchor damaged-car hood smoke (t816) directly to each car's live rotated "smoke" image point & render ABOVE the car roof
        List<GameData.Inst> smokes = data.types.get(816).live;
        for (int k = 0, n = smokes.size(); k < n; k++) {
            GameData.Inst sm = smokes.get(k);
            if (sm.dead || sm.y < -400 || sm.vars == null || sm.vars.length == 0) continue;
            int ownerUid = (int) Values.num(sm.vars[0]);
            GameData.Inst car = ownerUid > 0 ? byUid(ownerUid) : null;
            if (car == null || car.dead) continue;
            sm.x = lib.imagePoint(car, "smoke", true);
            sm.y = lib.imagePoint(car, "smoke", false) - 8.0;
            sm.angle = Math.toRadians(270.0); // always rise cleanly upward
            if (smokeLy != null && sm.layer != smokeLy) {
                if (sm.layer != null) sm.layer.insts.remove(sm);
                smokeLy.insts.add(sm);
                sm.layer = smokeLy;
            }
        }

        // 3. Keep car tire dirt (t807) on ground layer & shooting directly backward opposite car heading
        List<GameData.Inst> dirts = data.types.get(807).live;
        for (int k = 0, n = dirts.size(); k < n; k++) {
            GameData.Inst dtP = dirts.get(k);
            if (dtP.dead || dtP.y < -400 || dtP.vars == null || dtP.vars.length == 0) continue;
            int ownerUid = (int) Values.num(dtP.vars[0]);
            GameData.Inst car = ownerUid > 0 ? byUid(ownerUid) : null;
            if (car == null || car.dead) continue;
            dtP.angle = car.angle + Math.PI;
            if (dirtLy != null && dtP.layer != dirtLy) {
                if (dtP.layer != null) dtP.layer.insts.remove(dtP);
                dirtLy.insts.add(dtP);
                dtP.layer = dirtLy;
            }
        }
    }
    /** Ensures player skin, hands, and worn clothing never stay stuck on a looping run_* animation while the player is stationary. */
    private void syncIdlePlayerAnims() {
        if (layout == null || !layout.name.equals("Map")) return;
        GameData.Inst pb = firstLive(184), pc = firstLive(172);
        if (pb == null || pc == null) return;
        if (pc.vars.length <= 37 || Values.num(pc.vars[37]) != 0 || Values.num(pc.vars[21]) != 0) return;
        double[] ed = pb.beh.get("AltMove");
        if (ed != null && ed.length > 8 && (Math.abs(ed[7]) > 1 || Math.abs(ed[8]) > 1)) return;
        boolean stuckRun = false;
        GameData.Inst skin = pb.vars.length > 0 ? byUid((int) Values.num(pb.vars[0])) : null;
        GameData.Inst hands = pb.vars.length > 1 ? byUid((int) Values.num(pb.vars[1])) : null;
        if (skin != null && skin.anim != null && skin.anim.startsWith("run_")) stuckRun = true;
        if (!stuckRun && hands != null && hands.anim != null && hands.anim.startsWith("run_")) stuckRun = true;
        if (!stuckRun) {
            GameData.Type fam909 = data.types.get(909);
            for (int k = 0; k < fam909.live.size(); k++) {
                GameData.Inst it = fam909.live.get(k);
                if (it.dead || it.vars.length == 0 || Values.num(it.vars[0]) != 1) continue;
                if (it.anim != null && (it.anim.startsWith("run_") || it.anim.startsWith("h_run_"))) { stuckRun = true; break; }
            }
        }
        if (stuckRun) callFunction("animation_redraw");
    }
    /** Keeps player's own skin (pb.v0) and hands (pb.v1) cleanly pinned to t184(player_base) and free of bot Pin2 interference. */
    private void syncPlayerRig() {
        if (layout == null || !layout.name.equals("Map")) return;
        GameData.Inst pb = firstLive(184);
        if (pb == null) return;
        GameData.Inst skin = pb.vars.length > 0 ? byUid((int) Values.num(pb.vars[0])) : null;
        if (skin != null && !skin.dead && skin != pb) {
            double[] p2 = skin.beh.get("Pin2");
            if (p2 != null && p2.length >= 5) skin.beh.put("Pin2", new double[0]);
            double[] p1 = skin.beh.get("Pin");
            if (p1 == null || p1.length < 5 || (int) p1[0] != pb.uid) {
                skin.beh.put("Pin", new double[]{pb.uid, 1, 0, 0, 0});
            }
            skin.x = pb.x; skin.y = pb.y;
        }
        GameData.Inst hands = pb.vars.length > 1 ? byUid((int) Values.num(pb.vars[1])) : null;
        if (hands != null && !hands.dead && hands != pb) {
            double[] p1 = hands.beh.get("Pin");
            if (p1 == null || p1.length < 5 || (int) p1[0] != pb.uid) {
                hands.beh.put("Pin", new double[]{pb.uid, 1, 0, 0, 0});
            }
            hands.x = pb.x; hands.y = pb.y;
        }
    }
    private static int primaryMaxMag(int wId) {
        switch (wId) {
            case 2: case 44: return 5;
            case 3: case 5: case 6: case 7: case 10: case 16: case 19: case 21: case 25: case 27: return 30;
            case 4: return 2;
            case 8: case 15: case 18: case 29: return 10;
            case 9: case 11: return 6;
            case 13: case 14: return 1;
            case 17: return 7;
            case 20: return 18;
            case 22: case 26: return 40;
            case 23: case 28: case 30: return 20;
            case 24: return 8;
            default: return -1;
        }
    }
    private static int pistolMaxMag(int pId) {
        switch (pId) {
            case 1: return 15;
            case 2: case 10: return 7;
            case 3: return 6;
            case 4: return 18;
            case 5: return 10;
            case 6: return 2;
            case 7: return 5;
            case 8: return 12;
            case 9: return 30;
            case 11: case 12: return 8;
            default: return -1;
        }
    }
    private GameData.Inst getActiveHeldWeapon(GameData.Inst pc) {
        if (pc == null || pc.vars == null || pc.vars.length <= 43) return null;
        int mode = (int) Values.num(pc.vars[3]);
        if (mode == 1) return byUid((int) Values.num(pc.vars[2]));
        if (mode == 2) return byUid((int) Values.num(pc.vars[42]));
        return null;
    }
    private int getActiveHeldWeaponMaxMag(GameData.Inst pc) {
        if (pc == null || pc.vars == null || pc.vars.length <= 43) return -1;
        int mode = (int) Values.num(pc.vars[3]);
        if (mode == 1) return primaryMaxMag((int) Values.num(pc.vars[1]));
        if (mode == 2) return pistolMaxMag((int) Values.num(pc.vars[43]));
        return -1;
    }
    private boolean inventoryHasItem(GameData.Inst pc, int itemId) {
        if (pc == null || pc.vars == null || pc.vars.length <= 20) return false;
        GameData.Inst hands = firstLive(381);
        if (hands != null && lib.arrContains(hands, itemId)) return true;
        int[][] slotSpecs = {
            { 19, 20, 924, 185 }, // Pants
            { 17, 18, 916, 219 }, // Outerwear
            { 11, 12, 921, 267 }, // Vest
            {  9, 10, 913, 189 }  // Backpack
        };
        for (int s = 0; s < slotSpecs.length; s++) {
            int[] sp = slotSpecs[s];
            if (Values.num(pc.vars[sp[0]]) <= 0) continue;
            GameData.Inst eq = byUid((int) Values.num(pc.vars[sp[1]]));
            if (eq == null || eq.dead || eq.vars == null || eq.vars.length == 0) continue;
            GameData.Inst arrInst = byUid((int) Values.num(eq.vars[0]));
            if (arrInst != null && !arrInst.dead && lib.arrContains(arrInst, itemId)) return true;
        }
        return false;
    }
    private void logLocalizedClient(int logIndex, int r, int g, int b) {
        String msg = (logIndex == 32) ? "Weapon fully loaded." : (logIndex == 9 ? "No more ammo." : "");
        if (data.types.size() > 537) {
            GameData.Inst logArr = firstLive(537);
            if (logArr != null) {
                String s = Values.str(lib.objExp("Arr.exps.At", logArr.type, logArr, new Object[]{ (double) logIndex }, null));
                if (s != null && !s.isEmpty() && !"0".equals(s)) msg = s;
            }
        }
        int rgb = (r & 255) | ((g & 255) << 8) | ((b & 255) << 16);
        callFunction("client_log", msg, (double) rgb);
    }
    private boolean tentTestItemSpawned;
    // TEMP v1.2.13-test: remove before official v1.2.13 release
    private void spawnTentTestItem() {
        if (tentTestItemSpawned || layout == null || !layout.name.equals("Map") || Values.num(globals.get("level_loading")) != 0.0) return;
        GameData.Inst pb = firstLive(184);
        if (pb == null || pb.dead || pb.y <= 0) return;
        tentTestItemSpawned = true;
        callFunction("Spawn_drop", 456.0, pb.x + 36.0, pb.y, 100.0);
    }
    /** Enforces 1-arrow clip bounds on Bow (t109) / Crossbow (t110) and cleans up solid colliders (t336 fr25) of broken barricades (t560). */
    private void syncWeaponInvariants() {
        if (layout == null || (!layout.name.equals("Map") && !layout.name.equals("Tutorial"))) return;
        int[] bowTypes = { 109, 110 };
        for (int bi = 0; bi < bowTypes.length; bi++) {
            int tid = bowTypes[bi];
            if (data.types.size() <= tid) continue;
            List<GameData.Inst> list = data.types.get(tid).live;
            for (int k = 0, n = list.size(); k < n; k++) {
                GameData.Inst bw = list.get(k);
                if (bw.dead || bw.vars == null || bw.vars.length <= 3) continue;
                double v3 = Values.num(bw.vars[3]);
                double clamped = Math.max(0.0, Math.min(1.0, Math.floor(v3 + 1e-6)));
                if (Math.abs(v3 - clamped) > 1e-6) bw.vars[3] = clamped;
            }
        }
        GameData.Inst pc = firstLive(172);
        if (pc != null && !pc.dead && pc.vars != null && pc.vars.length > 2) {
            GameData.Inst pri = byUid((int) Values.num(pc.vars[2]));
            if (pri != null && !pri.dead) {
                if (pri.type.index == 110 && (int) Values.num(pc.vars[1]) != 14) pc.vars[1] = 14.0;
                else if (pri.type.index == 109 && (int) Values.num(pc.vars[1]) != 13) pc.vars[1] = 13.0;
            }
        }
        if (data.types.size() > 336) {
            List<GameData.Inst> cols = data.types.get(336).live;
            for (int k = cols.size() - 1; k >= 0; k--) {
                GameData.Inst col = cols.get(k);
                if (col.dead || col.frame != 25 || col.y < -400 || col.vars == null || col.vars.length == 0) continue;
                GameData.Inst owner = byUid((int) Values.num(col.vars[0]));
                if (owner == null || owner.dead || (owner.type.index == 560 && "broken".equals(owner.anim))) {
                    destroy(col);
                }
            }
        }
    }
    /** Synchronizes ground and equipped clothing heat bonus (FAM_t909 v8 = maxHeat*cond/100) and player stats t172 vars[27/28/29] when item condition changes. */
    private void syncClothingHeat() {
        if (layout == null || !layout.name.equals("Map") || data.types.size() <= 909) return;
        GameData.Type fam909 = data.types.get(909);
        List<GameData.Inst> clothes = fam909.live;
        for (int k = 0, n = clothes.size(); k < n; k++) {
            GameData.Inst it = clothes.get(k);
            if (it.dead || it.vars == null) continue;
            Integer off = it.type.famVarOff.get(fam909);
            if (off == null) continue;
            int condIdx = off + 6, heatIdx = off + 8, maxIdx = off + 9;
            if (maxIdx >= it.vars.length) continue;
            double maxHeat = Values.num(it.vars[maxIdx]);
            if (maxHeat < 0.0) continue;
            double cond = Math.max(0.0, Math.min(100.0, Values.num(it.vars[condIdx])));
            double wantHeat = (maxHeat / 100.0) * cond;
            if (Math.abs(Values.num(it.vars[heatIdx]) - wantHeat) > 1e-4) {
                it.vars[heatIdx] = wantHeat;
            }
        }
        GameData.Inst pc = firstLive(172);
        if (pc != null && !pc.dead && pc.vars != null && pc.vars.length > 29) {
            int[] uidVars = { 8, 18, 20 };
            int[] heatVars = { 27, 28, 29 };
            for (int s = 0; s < 3; s++) {
                int uid = (int) Values.num(pc.vars[uidVars[s]]);
                if (uid <= 0) continue;
                GameData.Inst eq = byUid(uid);
                if (eq == null || eq.dead || eq.vars == null) continue;
                Integer off = eq.type.famVarOff.get(fam909);
                if (off == null || off + 8 >= eq.vars.length) continue;
                double hVal = Values.num(eq.vars[off + 8]);
                if (Math.abs(Values.num(pc.vars[heatVars[s]]) - hVal) > 1e-4) {
                    pc.vars[heatVars[s]] = hVal;
                }
            }
        }
    }
    /** Reaps orphaned zombie eyes/HP bars, keeps every NPC skin & HP bar strictly locked to its body, and unlocks gui_target(t500) on death. */
    private void syncNpcAndTargeter() {
        if (layout == null || !layout.name.equals("Map")) return;
        boolean reapedAny = false;
        GameData.Inst pb = firstLive(184);
        GameData.Type fam941 = data.types.get(941);
        // 1. Non-container zombie eyes -> must have a live FAM_t941 skin in v2 (or v3 for t713 shooter), strictly outdoor & out of walls/doors, locked at (0,0)
        int[] eyeTypes = {247, 714, 270, 393, 713};
        int[] skinVarIdx = {2, 2, 2, 2, 3};
        for (int ti = 0; ti < eyeTypes.length; ti++) {
            GameData.Type et = data.types.get(eyeTypes[ti]);
            int vi = skinVarIdx[ti];
            for (int k = et.live.size() - 1; k >= 0; k--) {
                GameData.Inst eye = et.live.get(k);
                if (eye.dead) continue;
                int suid = eye.vars.length > vi ? (int) Values.num(eye.vars[vi]) : 0;
                GameData.Inst skin = suid > 0 ? byUid(suid) : null;
                if (skin == null || skin.dead || !skin.type.families.contains(fam941)) {
                    destroy(eye);
                    reapedAny = true;
                } else {
                    if (eye.y > 0 && (pb == null || (Math.abs(eye.x - pb.x) < 900 && Math.abs(eye.y - pb.y) < 700))) {
                        keepZombieOutdoorAndFree(eye);
                    }
                    double[] p2 = skin.beh.get("Pin2");
                    if (p2 == null || p2.length < 5 || (int) p2[0] != eye.uid || p2[2] != 0 || p2[3] != 0) {
                        skin.beh.put("Pin2", new double[]{eye.uid, 1, 0, 0, 0});
                    }
                    skin.x = eye.x; skin.y = eye.y;
                }
            }
        }
        // 1b. Reap orphaned FAM_t941 zombie skins (e.g. policeman shooter t885 left behind when t713 is destroyed on spawn overlap)
        // so frozen, untargetable ghost zombies with full HP bars can never linger on the map
        for (int k = fam941.live.size() - 1; k >= 0; k--) {
            GameData.Inst skin = fam941.live.get(k);
            if (skin.dead || skin.y < -400) continue;
            int eyeUid = skin.vars != null && skin.vars.length > 1 ? (int) Values.num(skin.vars[1]) : 0;
            GameData.Inst eye = eyeUid > 0 ? byUid(eyeUid) : null;
            boolean validLink = false;
            if (eye != null && !eye.dead && isZombieEye(eye.type.index)) {
                int backIdx = eye.type.index == 713 ? 3 : 2;
                int backUid = eye.vars != null && eye.vars.length > backIdx ? (int) Values.num(eye.vars[backIdx]) : 0;
                validLink = (backUid == skin.uid);
            }
            boolean deadHp = skin.vars != null && skin.vars.length > 0 && Values.num(skin.vars[0]) <= 0;
            if (!validLink || deadHp) {
                destroy(skin);
                reapedAny = true;
            }
        }
        // 2. Container creatures/NPCs (wolf, deer, rabbit, dog, screamer, tank, bandit): keep partner skin strictly locked at (0,0)
        int[][] contPairs = {{468, 469}, {471, 472}, {608, 609}, {894, 892}, {709, 710}, {848, 847}, {827, 830}};
        String[] contPin = {"Pin", "Pin", "Pin", "Pin", "Pin", "Pin", "Pin2"};
        for (int ci = 0; ci < contPairs.length; ci++) {
            GameData.Type et = data.types.get(contPairs[ci][0]);
            int skinTi = contPairs[ci][1];
            String pName = contPin[ci];
            boolean isZedCont = isZombieEye(contPairs[ci][0]);
            for (int k = et.live.size() - 1; k >= 0; k--) {
                GameData.Inst eye = et.live.get(k);
                if (eye.dead || eye.y < -400) continue; // leave off-screen Map templates untouched
                GameData.Inst skin = null;
                if (eye.partners != null) for (int p = 0; p < eye.partners.size(); p++) if (eye.partners.get(p).type.index == skinTi) { skin = eye.partners.get(p); break; }
                boolean deadHp = (skinTi == 710 && skin != null && skin.vars.length > 2 && Values.num(skin.vars[2]) <= 0)
                        || (skinTi == 847 && skin != null && skin.vars.length > 0 && Values.num(skin.vars[0]) <= 0);
                if (skin == null || skin.dead || deadHp) {
                    destroy(eye);
                    reapedAny = true;
                } else {
                    if (isZedCont && eye.y > 0 && (pb == null || (Math.abs(eye.x - pb.x) < 900 && Math.abs(eye.y - pb.y) < 700))) {
                        keepZombieOutdoorAndFree(eye);
                    }
                    double[] st = skin.beh.get(pName);
                    if (st == null || st.length < 5 || (int) st[0] != eye.uid || st[2] != 0 || st[3] != 0) {
                        skin.beh.put(pName, new double[]{eye.uid, 1, 0, 0, 0});
                    }
                    skin.x = eye.x; skin.y = eye.y;
                }
            }
        }
        // 2b. Buried zombie mounds (t717): relocate clear of buildings & solids right after random SetPos so jump1/jump2 emerge animation plays at the exact spawn spot of t714
        GameData.Type t717 = data.types.get(717);
        for (int k = t717.live.size() - 1; k >= 0; k--) {
            GameData.Inst h = t717.live.get(k);
            if (h.dead || h.y <= 0) continue;
            if (overlapsOutdoorBuilding(h.x, h.y, 12.0, 14.0, 28.0) || lib.isPointInSolid(h.x, h.y, 13.0)) {
                double[] safe = findSafeNpcSpawn(h.x, h.y);
                if (safe != null) { h.x = safe[0]; h.y = safe[1]; }
                else { destroy(h); reapedAny = true; }
            }
        }
        // 3. Keep every NPC HP bar (t601 bg + t602 fill) strictly locked above its owner skin (v0), and reap orphaned bars
        GameData.Type t601 = data.types.get(601);
        for (int k = t601.live.size() - 1; k >= 0; k--) {
            GameData.Inst bg = t601.live.get(k);
            if (bg.dead || bg.y < -400) continue;
            int ownerUid = bg.vars.length > 0 ? (int) Values.num(bg.vars[0]) : 0;
            GameData.Inst owner = ownerUid > 0 ? byUid(ownerUid) : null;
            if (owner == null || owner.dead) {
                destroy(bg);
                reapedAny = true;
                continue;
            }
            int oti = owner.type.index;
            double yOff = oti == 847 ? -35.0 : (oti == 469 || oti == 710 || oti == 892 ? -30.0 : -25.0);
            bg.x = owner.x; bg.y = owner.y + yOff;
            bg.beh.put("Pin", new double[]{owner.uid, 1, 0, yOff, 0});
            if (bg.partners != null) {
                for (int p = 0; p < bg.partners.size(); p++) {
                    GameData.Inst fill = bg.partners.get(p);
                    if (fill.type.index == 602 && !fill.dead) {
                        fill.x = bg.x - 15.0; fill.y = bg.y;
                        if (fill.w < 0) fill.w = 0;
                        fill.beh.put("Pin", new double[]{bg.uid, 1, -15.0, 0, 0});
                    }
                }
            }
        }
        // 4. Keep friend bot HP bars (t524/t523) locked above their container partner t522(bot_friend)
        GameData.Type t522 = data.types.get(522);
        for (int k = 0; k < t522.live.size(); k++) {
            GameData.Inst fr = t522.live.get(k);
            if (fr.dead || fr.y < -400 || fr.partners == null) continue;
            for (int p = 0; p < fr.partners.size(); p++) {
                GameData.Inst pt = fr.partners.get(p);
                if ((pt.type.index == 524 || pt.type.index == 523) && !pt.dead) {
                    pt.x = fr.x - 15.0; pt.y = fr.y - 30.0;
                    if (pt.type.index == 523 && pt.w < 0) pt.w = 0;
                    pt.beh.put("Pin", new double[]{fr.uid, 1, -15.0, -30.0, 0});
                }
            }
        }
        if (reapedAny) clearDeathRow();
        // 5. Validate gun/melee target reticle (t500): if locked onto a dead/missing/off-screen target, immediately unlock & re-acquire!
        GameData.Inst tgt = firstLive(500);
        if (tgt != null) {
            double[] pin = tgt.beh.get("Pin");
            int pinnedUid = (pin != null && pin.length >= 5) ? (int) pin[0] : -1;
            int varUid = tgt.vars.length > 0 ? (int) Values.num(tgt.vars[0]) : 0;
            int pbUid = pb != null ? pb.uid : -1;
            boolean pinnedToEnemy = pinnedUid > 0 && pinnedUid != pbUid;
            if (tgt.visible || pinnedToEnemy) {
                int checkUid = pinnedToEnemy ? pinnedUid : varUid;
                GameData.Inst locked = checkUid > 0 ? byUid(checkUid) : null;
                boolean invalid = (locked == null || locked.dead || locked.uid == pbUid || locked.y < -400);
                if (!invalid && locked.type.index == 540 && locked.vars.length > 4 && Values.num(locked.vars[4]) <= 0) invalid = true;
                if (!invalid && (locked.type.index == 243 || locked.type.index == 827) && locked.vars.length > 3 && Values.num(locked.vars[3]) <= 0) invalid = true;
                if (!invalid && locked.type.index == 549 && locked.vars.length > 4 && Values.num(locked.vars[4]) <= 0) invalid = true;
                if (invalid) {
                    tgt.beh.put("Pin", new double[0]);
                    if (tgt.vars.length > 0) tgt.vars[0] = 0.0;
                    tgt.visible = false;
                    GameData.Inst l1 = firstLive(753), l2 = firstLive(754);
                    if (l1 != null) l1.visible = false;
                    if (l2 != null) l2.visible = false;
                    callFunction("Player_check_targets");
                }
            }
        }
    }
    private static final int[] TREE_TYPES = { 175, 198, 200, 569, 570, 574 };
    private static final double[] TREE_TRUNK_OFF = { 39.0, 40.0, 38.0, 52.0, 50.0, 47.0 };
    private static final int[] CAR_WRECK_TYPES = {
        181, 201, 203, 204, 205, 228, 229, 230, 237, 251, 263, 434, 476, 477, 478, 479, 480, 568,
        689, 690, 692, 693, 699, 702, 776, 788, 789, 805, 806, 812, 813, 821, 857, 858, 859
    };
    /** All non-building movement-blocking world obstacles that depth-sort dynamically in front of / behind the player. */
    private static final int[] NPC_EXTRA_TYPES = { 710, 847, 469, 892, 540, 243, 549, 827, 522 };
    private final double[] npcX = new double[256];
    private final double[] npcY = new double[256];
    private int npcCount = 0;
    private void collectNearbyNpcs(double px, double py) {
        npcCount = 0;
        if (data.types.size() > 941) {
            List<GameData.Inst> f941 = data.types.get(941).live;
            for (int k = 0, n = f941.size(); k < n && npcCount < npcX.length; k++) {
                GameData.Inst np = f941.get(k);
                if (np.dead || !np.visible || np.y < -400) continue;
                if (Math.abs(np.x - px) > 560 || Math.abs(np.y - py) > 400) continue;
                npcX[npcCount] = np.x;
                npcY[npcCount] = np.y + Math.max(0.0, (1.0 - np.hy) * Math.abs(np.h) * 0.5);
                npcCount++;
            }
        }
        for (int ti = 0; ti < NPC_EXTRA_TYPES.length && npcCount < npcX.length; ti++) {
            int tid = NPC_EXTRA_TYPES[ti];
            if (tid >= data.types.size()) continue;
            List<GameData.Inst> list = data.types.get(tid).live;
            for (int k = 0, n = list.size(); k < n && npcCount < npcX.length; k++) {
                GameData.Inst np = list.get(k);
                if (np.dead || !np.visible || np.y < -400) continue;
                if (Math.abs(np.x - px) > 560 || Math.abs(np.y - py) > 400) continue;
                npcX[npcCount] = np.x;
                npcY[npcCount] = np.y + Math.max(0.0, (1.0 - np.hy) * Math.abs(np.h) * 0.5);
                npcCount++;
            }
        }
    }
    private boolean hasNpcBehind(double cx, double baseY, double hw) {
        double reachX = hw + 22.0;
        for (int k = 0; k < npcCount; k++) {
            if (Math.abs(npcX[k] - cx) <= reachX && npcY[k] <= baseY) return true;
        }
        return false;
    }
    private GameData.Layer chooseDepthLayer(double pbY, double cx, double baseY, double hw,
                                          GameData.Layer fg, GameData.Layer bg, GameData.Layer bt) {
        if (pbY <= baseY) return fg;
        if (bt != null && !hasNpcBehind(cx, baseY, hw)) return bt;
        return bg;
    }
    private static final int[] DEPTH_OBSTACLE_TYPES = {
        // Street furniture, benches, dumpsters, roadblocks, sandbags, barricades, barriers, waterpumps, campfires, tents
        306, 305, 309, 860, 560, 887, 888, 435, 253, 862, 390, 691, 694, 797, 861, 863,
        // Fences (park fence, horizontal fence, vertical fence)
        310, 248, 249,
        // Static cars, wrecked vehicles, crash sites, drivable vehicle bodies
        181, 203, 204, 205, 228, 229, 230, 237, 251, 263, 434, 476, 477, 478, 479, 480,
        689, 690, 692, 693, 699, 702, 776, 788, 789, 805, 813, 857, 858, 859, 201
    };
    private static final double[] SPAWN_RADII = { 36, 68, 104, 144, 188, 236, 290, 350 };
    private static final double[] TREE_RADII = { 48, 84, 124, 168, 216, 268 };
    private final Set<Integer> seenZedEyes = new HashSet<Integer>();
    private final Set<Integer> sweptTrees = new HashSet<Integer>();
    private final Set<Integer> sweptBushes = new HashSet<Integer>();

    /** Supports directly loading/using ground ("pickpile") ammo onto equipped pistols ("load_pistol") and primary firearms ("Use"). */
    private boolean handleGroundSubMenuTap(List<GameData.Inst> subHits) {
        GameData.Inst btn = subHits.get(0);
        if (btn == null || btn.dead || btn.vars == null || btn.vars.length < 2) return false;
        String act = Values.str(btn.vars[0]);
        if (!"load_pistol".equals(act) && !"Use".equals(act)) return false;
        int slotUid = (int) Values.num(btn.vars[1]);
        GameData.Inst slot = byUid(slotUid);
        if (slot == null || slot.dead || slot.type.index != 6 || slot.vars == null || slot.vars.length <= 18) return false;
        if (!"pickpile".equals(Values.str(slot.vars[0]))) return false;
        double count = Values.num(slot.vars[18]);
        Object ret;
        if ("load_pistol".equals(act)) {
            Object targetArg = btn.vars.length > 2 ? btn.vars[2] : (Object) 0.0;
            callFunction("Charge_pistol", count, targetArg);
            ret = getLastReturnValue();
            lib.playSimpleSound("eject");
        } else {
            callFunction("item_activate", (double) slot.frame, (double) ((int) count));
            ret = getLastReturnValue();
        }
        int gid = (int) Values.num(slot.vars[17]);
        GameData.Inst gItem = byUid(gid);
        if (gItem != null && !gItem.dead) {
            GameData.Type fam912 = data.types.size() > 912 ? data.types.get(912) : null;
            Integer famOff = fam912 != null ? gItem.type.famVarOff.get(fam912) : null;
            int vIdx = (famOff != null ? famOff : 0) + 1;
            if (Values.cmp(ret, 4, 0.0)) {
                if (vIdx >= 0 && vIdx < gItem.vars.length) gItem.vars[vIdx] = Values.num(ret);
            } else if (Values.cmp(ret, 3, 0.0)) {
                destroy(gItem);
            } else if (Values.cmp(ret, 0, "zero")) {
                if (vIdx >= 0 && vIdx < gItem.vars.length) gItem.vars[vIdx] = 0.0;
            }
        }
        callFunction("Hide_sub_menu");
        clearDeathRow();
        callFunction("checkpile");
        return true;
    }
    private static boolean isSortableObstacleLayer(GameData.Layer ly, GameData.Layer fg, GameData.Layer bg, GameData.Layer bt) {
        if (ly == fg || ly == bg || ly == bt) return true;
        String n = ly.name;
        return n.equalsIgnoreCase("Trees") || n.equalsIgnoreCase("items_on_ground")
                || n.equalsIgnoreCase("Buildings_base") || n.equalsIgnoreCase("Buildings_base_top")
                || n.equalsIgnoreCase("static_cars") || n.equalsIgnoreCase("vehicles")
                || n.equalsIgnoreCase("Obstacle_enviroment");
    }

    boolean isZombieEye(int ti) {
        return ti == 247 || ti == 270 || ti == 393 || ti == 713 || ti == 714 || ti == 709 || ti == 848;
    }
    private static boolean isOutdoorNpcType(int ti) {
        return ti == 243 || ti == 540 || ti == 522 || ti == 549 || ti == 827 || ti == 717
                || ti == 247 || ti == 270 || ti == 393 || ti == 713 || ti == 714 || ti == 709 || ti == 848 || ti == 468;
    }
    private static int treeTypeIndex(int ti) {
        for (int k = 0; k < TREE_TYPES.length; k++) if (TREE_TYPES[k] == ti) return k;
        return -1;
    }
    private boolean isCarOrBuildingType(GameData.Type t) { return t.isCarOrBuilding; }
    /** True if the box [x-hw..x+hw] x [y-hh..y+hh] enters any outdoor building (all 36 FAM_t927 interiors + all 36 FAM_t928 roofs) expanded by margin. */
    boolean overlapsOutdoorBuilding(double x, double y, double hw, double hh, double margin) {
        int[] fams = { 927, 928 };
        for (int fi = 0; fi < fams.length; fi++) {
            int fid = fams[fi];
            if (fid >= data.types.size()) continue;
            List<GameData.Inst> blist = data.types.get(fid).live;
            for (int k = 0, n = blist.size(); k < n; k++) {
                GameData.Inst b = blist.get(k);
                if (b.dead || b.y < -400) continue;
                double aw = Math.abs(b.w), ah = Math.abs(b.h);
                double bl = b.x - b.hx * aw - margin, bt = b.y - b.hy * ah - margin;
                if (x + hw >= bl && x - hw <= bl + aw + 2.0 * margin && y + hh >= bt && y - hh <= bt + ah + 2.0 * margin) return true;
            }
        }
        return false;
    }
    /** Pushes a zombie eye cleanly outside the nearest exterior edge of any outdoor building (FAM_t927 / FAM_t928) it overlaps. */
    void pushOutOfOutdoorBuilding(GameData.Inst in, double margin) {
        int[] fams = { 927, 928 };
        for (int pass = 0; pass < 2; pass++) {
            boolean moved = false;
            for (int fi = 0; fi < fams.length; fi++) {
                int fid = fams[fi];
                if (fid >= data.types.size()) continue;
                List<GameData.Inst> blist = data.types.get(fid).live;
                for (int k = 0, n = blist.size(); k < n; k++) {
                    GameData.Inst b = blist.get(k);
                    if (b.dead || b.y < -400) continue;
                    double aw = Math.abs(b.w), ah = Math.abs(b.h);
                    double bl = b.x - b.hx * aw - margin, br = bl + aw + 2.0 * margin;
                    double bt = b.y - b.hy * ah - margin, bb = bt + ah + 2.0 * margin;
                    if (in.x > bl && in.x < br && in.y > bt && in.y < bb) {
                        double dl = in.x - bl, dr = br - in.x, dt2 = in.y - bt, db = bb - in.y;
                        double mn = Math.min(Math.min(dl, dr), Math.min(dt2, db));
                        if (mn == dl) in.x = bl - 2.0;
                        else if (mn == dr) in.x = br + 2.0;
                        else if (mn == dt2) in.y = bt - 2.0;
                        else in.y = bb + 2.0;
                        moved = true;
                    }
                }
            }
            if (!moved) break;
        }
    }
    /** Ensures newly spawned zombies never start inside a building or solid wall, while allowing active zombies to chase through alleys and open doorways without wedging in solids. */
    private void keepZombieOutdoorAndFree(GameData.Inst eye) {
        boolean firstSeen = seenZedEyes.add(eye.uid);
        if (firstSeen && overlapsOutdoorBuilding(eye.x, eye.y, 10.0, 10.0, 8.0)) {
            double[] safe = findSafeNpcSpawn(eye.x, eye.y);
            if (safe != null) { eye.x = safe[0]; eye.y = safe[1]; }
            else pushOutOfOutdoorBuilding(eye, 14.0);
        }
        if (lib.solidHit(eye)) {
            lib.pushOutSolidNearest(eye, 28);
            if (lib.solidHit(eye)) {
                double[] safe = findSafeNpcSpawn(eye.x, eye.y);
                if (safe != null) { eye.x = safe[0]; eye.y = safe[1]; }
            }
        }
    }
    /** True if a tree placed at (tx, ty) overlaps any car/wreck with either its trunk OR its full visual sprite canopy. */
    private boolean treeVisualOverlapsCar(GameData.Inst tr, double tx, double ty, double trunkOff) {
        return treeVisualOverlapsCar(tr, tx, ty, trunkOff, false);
    }
    private boolean treeVisualOverlapsCar(GameData.Inst tr, double tx, double ty, double trunkOff, boolean skipDrivable) {
        double aw = Math.abs(tr.w), ah = Math.abs(tr.h);
        double minx = tx - tr.hx * aw, miny = ty - tr.hy * ah;
        double maxx = minx + aw, maxy = miny + ah;
        if (overlapsCarOrWreck(minx, miny, maxx, maxy, 8.0, skipDrivable)) return true;
        double by = ty + trunkOff;
        return overlapsCarOrWreck(tx - 24.0, by - 32.0, tx + 24.0, by + 14.0, 18.0, skipDrivable);
    }
    /** True if a box overlaps any static car, wrecked vehicle, crash site, or drivable vehicle expanded by margin. */
    private boolean overlapsCarOrWreck(double minx, double miny, double maxx, double maxy, double margin) {
        return overlapsCarOrWreck(minx, miny, maxx, maxy, margin, false);
    }
    private boolean overlapsCarOrWreck(double minx, double miny, double maxx, double maxy, double margin, boolean skipDrivable) {
        for (int ti = 0; ti < CAR_WRECK_TYPES.length; ti++) {
            int tid = CAR_WRECK_TYPES[ti];
            if (skipDrivable && (tid == 805 || tid == 806 || tid == 812 || tid == 813)) continue;
            if (tid >= data.types.size()) continue;
            List<GameData.Inst> clist = data.types.get(tid).live;
            for (int k = 0, n = clist.size(); k < n; k++) {
                GameData.Inst c = clist.get(k);
                if (c.dead || c.y < -400) continue;
                double aw = Math.abs(c.w), ah = Math.abs(c.h);
                double cl = c.x - c.hx * aw - margin, ct = c.y - c.hy * ah - margin;
                if (maxx >= cl && minx <= cl + aw + 2.0 * margin && maxy >= ct && miny <= ct + ah + 2.0 * margin) return true;
            }
        }
        return false;
    }
    /** Finds a guaranteed outdoor NPC spawn point at least 28px clear of all buildings and out of solids. */
    private double[] findSafeNpcSpawn(double ox, double oy) {
        if (!overlapsOutdoorBuilding(ox, oy, 12.0, 14.0, 28.0) && !lib.isPointInSolid(ox, oy, 12.0)) return null;
        int startDir = (nextUid * 3) & 15;
        for (int ri = 0; ri < SPAWN_RADII.length; ri++) {
            double r = SPAWN_RADII[ri];
            for (int d = 0; d < 16; d++) {
                double ang = ((startDir + d) & 15) * (Math.PI * 2.0 / 16.0);
                double cx = ox + Math.cos(ang) * r, cy = oy + Math.sin(ang) * r;
                if (cx < 180 || cx > layout.w - 180 || cy < 180 || cy > layout.h - 180) continue;
                if (!overlapsOutdoorBuilding(cx, cy, 12.0, 14.0, 28.0) && !lib.isPointInSolid(cx, cy, 13.0)) {
                    return new double[]{ cx, cy };
                }
            }
        }
        return null;
    }
    private GameData.Inst getTreeCollider(GameData.Inst tr) {
        if (tr == null || tr.vars == null) return null;
        int ti = tr.type.index;
        int vi = (ti == 175 || ti == 200) ? 1 : 2;
        if (vi >= tr.vars.length) return null;
        int uid = (int) Values.num(tr.vars[vi]);
        if (uid <= 0) return null;
        GameData.Inst c = byUid(uid);
        return (c != null && !c.dead && c.type.index == 336) ? c : null;
    }
    private void destroyTreeWithCollider(GameData.Inst tr) {
        GameData.Inst col = getTreeCollider(tr);
        if (col != null) destroy(col);
        destroy(tr);
    }
    /** True if placing a tree at (tx, ty) keeps its full visual sprite (canopy + trunk) clear of buildings, cars, poles, solids, and other trees. */
    private boolean isTreeSpotClear(GameData.Inst self, GameData.Inst ownCol, double tx, double ty, double trunkOff) {
        double bx = tx, by = ty + trunkOff;
        if (layout == null || bx < 120 || bx > layout.w - 120 || by < 120 || by > layout.h - 120) return false;
        if (overlapsOutdoorBuilding(bx, by, 22.0, 18.0, 16.0)) return false;
        if (treeVisualOverlapsCar(self, tx, ty, trunkOff)) return false;
        if (data.types.size() > 432) {
            List<GameData.Inst> poles = data.types.get(432).live;
            for (int k = 0, n = poles.size(); k < n; k++) {
                GameData.Inst p = poles.get(k);
                if (p.dead || p.y < -400) continue;
                if (Math.abs(p.x - bx) < 34.0 && Math.abs(p.y - by) < 32.0) return false;
            }
        }
        if (lib.isPointInSolid(bx, by, 14.0, ownCol)) return false;
        for (int ti = 0; ti < TREE_TYPES.length; ti++) {
            List<GameData.Inst> tlist = data.types.get(TREE_TYPES[ti]).live;
            double oOff = TREE_TRUNK_OFF[ti];
            for (int k = 0, n = tlist.size(); k < n; k++) {
                GameData.Inst ot = tlist.get(k);
                if (ot == self || ot.dead || ot.y < -400) continue;
                if (Math.abs(ot.x - bx) < 34.0 && Math.abs((ot.y + oOff) - by) < 28.0) return false;
            }
        }
        return true;
    }
    /** Relocates an overlapping tree (and its paired t336 trunk collider) iteratively to the nearest guaranteed-clear spot; returns false if none exists nearby. */
    private boolean relocateTreeToFreeSpot(GameData.Inst tr, double trunkOff) {
        GameData.Inst ownCol = getTreeCollider(tr);
        if (isTreeSpotClear(tr, ownCol, tr.x, tr.y, trunkOff)) return true;
        int startDir = (tr.uid * 5) % 12;
        for (int ri = 0; ri < TREE_RADII.length; ri++) {
            double r = TREE_RADII[ri];
            for (int d = 0; d < 12; d++) {
                double ang = ((startDir + d) % 12) * (Math.PI * 2.0 / 12.0);
                double cx = tr.x + Math.cos(ang) * r, cy = tr.y + Math.sin(ang) * r;
                if (isTreeSpotClear(tr, ownCol, cx, cy, trunkOff)) {
                    double dx = cx - tr.x, dy = cy - tr.y;
                    tr.x = cx; tr.y = cy;
                    if (ownCol != null) { ownCol.x += dx; ownCol.y += dy; }
                    lib.markSolidGridDirty();
                    return true;
                }
            }
        }
        return false;
    }
    /** Sweeps trees near a newly spawned car/building and relocates (or removes if boxed in) any that now overlap. */
    private void resolveTreesNear(double cx, double cy, double maxDist) {
        for (int ti = 0; ti < TREE_TYPES.length; ti++) {
            List<GameData.Inst> tlist = data.types.get(TREE_TYPES[ti]).live;
            double off = TREE_TRUNK_OFF[ti];
            for (int k = tlist.size() - 1; k >= 0; k--) {
                GameData.Inst tr = tlist.get(k);
                if (tr.dead || tr.y < -400) continue;
                if (Math.abs(tr.x - cx) > maxDist || Math.abs((tr.y + off) - cy) > maxDist) continue;
                if (!relocateTreeToFreeSpot(tr, off)) destroyTreeWithCollider(tr);
            }
        }
    }
    /** Depth-sorts utility poles (t432), all 6 tree types, obstacles, and building roofs/doors across the visible viewport so nothing overlaps the player or NPCs incorrectly. */
    private void syncObstacleDepth() {
        if (layout == null || !layout.name.equals("Map")) return;
        GameData.Inst pb = firstLive(184);
        if (pb == null) return;
        GameData.Layer fg = lyBuildings, bg = lyBuildingsBg, bt = lyBuildingsBaseTop;
        if (fg == null || bg == null) return;
        collectNearbyNpcs(pb.x, pb.y);
        // Utility poles (t432): sort cleanly against pole base across the full visible viewport
        GameData.Type t432 = data.types.get(432);
        for (int k = 0, n = t432.live.size(); k < n; k++) {
            GameData.Inst p = t432.live.get(k);
            if (p.dead || !p.visible || p.w <= 4 || p.h <= 4 || p.layer == null || p.y < -400) continue;
            if (Math.abs(p.x - pb.x) > 520 || Math.abs(p.y - pb.y) > 360) continue;
            double baseY = p.y + (p.frame == 12 ? 2.0 : 0.0);
            GameData.Layer want = chooseDepthLayer(pb.y, p.x, baseY, Math.abs(p.w) * 0.5, fg, bg, bt);
            if (p.layer != want && (p.layer == fg || p.layer == bg || p.layer == bt || p.layer.name.equalsIgnoreCase("Trees"))) {
                p.layer.insts.remove(p); want.insts.add(p); p.layer = want;
            }
        }
        // All 6 tree types: one-shot overlap check per spawned tree + sort cleanly against trunk center across the full visible viewport
        for (int ti = 0; ti < TREE_TYPES.length; ti++) {
            GameData.Type tt = data.types.get(TREE_TYPES[ti]);
            double off = TREE_TRUNK_OFF[ti];
            for (int k = tt.live.size() - 1; k >= 0; k--) {
                GameData.Inst tr = tt.live.get(k);
                if (tr.dead || !tr.visible || tr.layer == null || tr.y < -400) continue;
                double trunkY = tr.y + off;
                if (Math.abs(tr.x - pb.x) > 520 || Math.abs(trunkY - pb.y) > 340) continue;
                if (sweptTrees.add(tr.uid) && (treeVisualOverlapsCar(tr, tr.x, tr.y, off, true)
                        || overlapsOutdoorBuilding(tr.x, trunkY, 22.0, 18.0, 14.0))) {
                    if (!relocateTreeToFreeSpot(tr, off)) { destroyTreeWithCollider(tr); continue; }
                    trunkY = tr.y + off;
                }
                GameData.Layer want = chooseDepthLayer(pb.y, tr.x, trunkY, Math.abs(tr.w) * 0.5, fg, bg, bt);
                if (tr.layer != want && (tr.layer == fg || tr.layer == bg || tr.layer == bt || tr.layer.name.equalsIgnoreCase("Trees"))) {
                    tr.layer.insts.remove(tr); want.insts.add(tr); tr.layer = want;
                }
            }
        }
        // All other non-building movement-blocking world obstacles (benches, dumpsters, blocks, sandbags, barricades, fences, cars, tents, campfires, waterpumps, etc.)
        for (int ti = 0; ti < DEPTH_OBSTACLE_TYPES.length; ti++) {
            int tid = DEPTH_OBSTACLE_TYPES[ti];
            if (tid >= data.types.size()) continue;
            List<GameData.Inst> olist = data.types.get(tid).live;
            for (int k = 0, n = olist.size(); k < n; k++) {
                GameData.Inst ob = olist.get(k);
                if (ob.dead || !ob.visible || ob.layer == null || ob.y < -400) continue;
                double ah = Math.abs(ob.h), aw = Math.abs(ob.w);
                if (ah <= 2.0) continue;
                if (Math.abs(ob.x - pb.x) > 520 || Math.abs(ob.y - pb.y) > 360) continue;
                double bot = ob.y + (1.0 - ob.hy) * ah;
                double baseY = (tid == 201) ? treeBlockBaseY(ob, pb.x)
                        : (tid == 560) ? (ob.frame == 1 ? ob.y + 22.0 : ob.y + 4.0)
                        : (bot - Math.min(18.0, ah * 0.38));
                GameData.Layer want = (wasInCar && (tid == 805 || tid == 813) && Math.hypot(ob.x - pb.x, ob.y - pb.y) < 36.0)
                        ? fg : chooseDepthLayer(pb.y, ob.x, baseY, aw * 0.5, fg, bg, bt);
                if (ob.layer != want && isSortableObstacleLayer(ob.layer, fg, bg, bt)) {
                    ob.layer.insts.remove(ob); want.insts.add(ob); ob.layer = want;
                }
            }
        }
        // Outdoor building roofs (FAM_t928) & front doors (t340): compare player FEET (pb.y, t184) instead of torso (t172.y) against front-wall IP2
        // and use 3-tier layer selection (bt/bg/fg) so pressing against south walls or NPCs walking south of buildings/porches never clip under roofs.
        if (data.types.size() > 928) {
            boolean indoors = false;
            List<GameData.Inst> zones = data.types.get(337).live;
            for (int k = 0, n = zones.size(); k < n; k++) {
                GameData.Inst z = zones.get(k);
                if (z.dead || z.y < -400) continue;
                if (Math.abs(z.x - pb.x) < Math.abs(z.w) + 20.0 && Math.abs(z.y - pb.y) < Math.abs(z.h) + 20.0 && lib.overlaps(pb, z)) {
                    indoors = true; break;
                }
            }
            if (!indoors) {
                List<GameData.Inst> roofs = data.types.get(928).live;
                List<GameData.Inst> doors = data.types.get(340).live;
                for (int k = 0, n = roofs.size(); k < n; k++) {
                    GameData.Inst r = roofs.get(k);
                    if (r.dead || !r.visible || r.layer == null || r.y < -400) continue;
                    double aw = Math.abs(r.w), ah = Math.abs(r.h);
                    if (Math.abs(r.x - pb.x) > aw * 0.65 + 48.0 || Math.abs(r.y - pb.y) > ah * 0.65 + 48.0) continue;
                    double ip2Y;
                    GameData.Frame fr = r.type.firstAnim != null && !r.type.firstAnim.isEmpty() ? r.type.firstAnim.get(0) : null;
                    if (fr != null && fr.pts.size() >= 2) {
                        ip2Y = lib.imagePoint(r, 2.0, false);
                    } else {
                        ip2Y = r.y + (1.0 - r.hy) * ah - 10.0;
                    }
                    double baseY = ip2Y - 3.5;
                    GameData.Layer want = chooseDepthLayer(pb.y, r.x, baseY, aw * 0.5, fg, bg, bt);
                    if (r.layer != want && (r.layer == fg || r.layer == bg || r.layer == bt)) {
                        r.layer.insts.remove(r); want.insts.add(r); r.layer = want;
                    }
                    if (want != fg && r.opacity < 0.99) r.opacity = 1.0;
                    // Keep doors (t340) belonging to this building matched to the same layer so a closed front door never draws over the player or southern NPCs
                    double rl = r.x - r.hx * aw - 12.0, rr = rl + aw + 24.0;
                    double rt = r.y - r.hy * ah - 12.0, rb = rt + ah + 24.0;
                    for (int di = 0, dn = doors.size(); di < dn; di++) {
                        GameData.Inst dr = doors.get(di);
                        if (dr.dead || dr.layer == null || dr.y < -400) continue;
                        if (dr.x >= rl && dr.x <= rr && dr.y >= rt && dr.y <= rb) {
                            if (dr.layer != want && (dr.layer == fg || dr.layer == bg || dr.layer == bt)) {
                                dr.layer.insts.remove(dr); want.insts.add(dr); dr.layer = want;
                            }
                        }
                    }
                }
            }
        }
        // Berry bushes (t287 — both fruiting & empty): keep on ground layer (items_on_ground) below the player so player always walks OVER them (never underneath) and harvesting works cleanly
        GameData.Layer groundLy = lyItemsOnGround;
        List<GameData.Inst> bushes = data.types.get(287).live;
        for (int k = 0, n = bushes.size(); k < n; k++) {
            GameData.Inst b = bushes.get(k);
            if (b.dead || b.y < -400) continue;
            if (Math.abs(b.x - pb.x) > 520 || Math.abs(b.y - pb.y) > 360) continue;
            if (sweptBushes.add(b.uid)) relocateBushClearOfTrees(b);
            if (groundLy != null && b.layer != null && b.layer != groundLy) {
                b.layer.insts.remove(b); groundLy.insts.add(b); b.layer = groundLy;
            }
        }
        // Maintain true 2.5D back-to-front painter's order (ascending ground-base Y) among visible trees & obstacles across all three depth tiers
        if (bt != null) sortVisibleLayerObstacles(bt, pb.x, pb.y);
        sortVisibleLayerObstacles(bg, pb.x, pb.y);
        sortVisibleLayerObstacles(fg, pb.x, pb.y);
    }
    /** True if a berry bush (t287) at (bx, by) visually overlaps any tree's tall canopy or trunk. */
    private boolean bushOverlapsAnyTree(double bx, double by) {
        for (int ti = 0; ti < TREE_TYPES.length; ti++) {
            List<GameData.Inst> tlist = data.types.get(TREE_TYPES[ti]).live;
            double off = TREE_TRUNK_OFF[ti];
            for (int k = 0, n = tlist.size(); k < n; k++) {
                GameData.Inst tr = tlist.get(k);
                if (tr.dead || tr.y < -400) continue;
                double aw = Math.abs(tr.w), ah = Math.abs(tr.h);
                double tl = tr.x - tr.hx * aw - 4.0, trR = tl + aw + 8.0;
                double tt = tr.y - tr.hy * ah - 4.0, tb = tr.y + off + 10.0;
                if (bx >= tl && bx <= trR && by >= tt && by <= tb) return true;
            }
        }
        return false;
    }
    /** Relocates a berry bush (t287) hidden inside a tall tree's canopy/trunk to the nearest clear grass spot. */
    private void relocateBushClearOfTrees(GameData.Inst bush) {
        if (!bushOverlapsAnyTree(bush.x, bush.y)) return;
        double[] radii = { 34, 56, 80, 108 };
        int startDir = (bush.uid * 7) % 12;
        for (int ri = 0; ri < radii.length; ri++) {
            double r = radii[ri];
            for (int d = 0; d < 12; d++) {
                double ang = ((startDir + d) % 12) * (Math.PI * 2.0 / 12.0);
                double cx = bush.x + Math.cos(ang) * r, cy = bush.y + Math.sin(ang) * r;
                if (layout == null || cx < 120 || cx > layout.w - 120 || cy < 120 || cy > layout.h - 120) continue;
                if (bushOverlapsAnyTree(cx, cy)) continue;
                if (overlapsOutdoorBuilding(cx, cy, 16.0, 16.0, 12.0)) continue;
                if (overlapsCarOrWreck(cx - 14.0, cy - 14.0, cx + 14.0, cy + 14.0, 8.0)) continue;
                if (lib.isPointInSolid(cx, cy, 12.0)) continue;
                bush.x = cx; bush.y = cy;
                return;
            }
        }
    }
    /** Ground-contact Y threshold for multi-tree forest clusters (t201 frames 0..3) following each cluster's front trunk line so approaching from below never draws trees over the player. */
    private static double treeBlockBaseY(GameData.Inst ob, double refX) {
        switch (ob.frame) {
            case 0: return ob.y + 66.0 - Math.min(34.0, Math.abs(refX - ob.x) * 0.65);
            case 1: return ob.y + 48.0;
            case 2: return ob.y + 60.0 - Math.min(26.0, Math.abs(refX - (ob.x + 8.0)) * 0.45);
            case 3: return ob.y + 54.0;
            default: return ob.y + 54.0;
        }
    }
    /** Returns the ground-base Y coordinate for depth-sortable world obstacles, or NaN for non-sortable types (e.g. building roofs). */
    private static double sortableObstacleBaseY(GameData.Inst in) {
        GameData.Type t = in.type;
        int ti = t.index;
        if (ti == 432) return in.y + (in.frame == 12 ? 2.0 : 0.0);
        if (t.treeIdx >= 0) return in.y + TREE_TRUNK_OFF[t.treeIdx];
        if (ti == 201) return treeBlockBaseY(in, in.x);
        if (ti == 560) return in.frame == 1 ? in.y + 22.0 : in.y + 4.0;
        if (t.isDepthObstacle) {
            double ah = Math.abs(in.h);
            double bot = in.y + (1.0 - in.hy) * ah;
            return bot - Math.min(18.0, ah * 0.38);
        }
        return Double.NaN;
    }
    private int[] sortSlots = new int[64];
    private GameData.Inst[] sortObjs = new GameData.Inst[64];
    private double[] sortYs = new double[64];
    /** Sorts visible depth-sortable obstacles in-place within ly.insts by ascending ground-base Y without disturbing non-sortable layer items. */
    private void sortVisibleLayerObstacles(GameData.Layer ly, double px, double py) {
        List<GameData.Inst> insts = ly.insts;
        int n = insts.size();
        if (n < 2) return;
        int m = 0;
        for (int k = 0; k < n; k++) {
            GameData.Inst in = insts.get(k);
            if (in.dead || !in.visible || in.y < -400) continue;
            if (Math.abs(in.x - px) > 540 || Math.abs(in.y - py) > 380) continue;
            double by = sortableObstacleBaseY(in);
            if (Double.isNaN(by)) continue;
            if (m >= sortSlots.length) {
                int cap = sortSlots.length * 2;
                sortSlots = Arrays.copyOf(sortSlots, cap);
                sortObjs = Arrays.copyOf(sortObjs, cap);
                sortYs = Arrays.copyOf(sortYs, cap);
            }
            sortSlots[m] = k; sortObjs[m] = in; sortYs[m] = by; m++;
        }
        if (m < 2) return;
        // Insertion sort (nearly already sorted every tick -> O(m))
        boolean changed = false;
        for (int i = 1; i < m; i++) {
            GameData.Inst cur = sortObjs[i];
            double cy = sortYs[i];
            int j = i - 1;
            while (j >= 0 && sortYs[j] > cy) {
                sortObjs[j + 1] = sortObjs[j];
                sortYs[j + 1] = sortYs[j];
                j--;
                changed = true;
            }
            sortObjs[j + 1] = cur;
            sortYs[j + 1] = cy;
        }
        if (changed) {
            for (int i = 0; i < m; i++) insts.set(sortSlots[i], sortObjs[i]);
        }
        for (int i = 0; i < m; i++) sortObjs[i] = null;
    }
    /** Destroys stale sub-menu overlays when dragging items, or orphan empty t642(sub_menu_title) boxes left with no buttons and blank text. */
    void hideEmptyOrStaleSubMenu(boolean force) {
        if (layout == null || !layout.name.equals("Map")) return;
        GameData.Type t283 = data.types.get(283), t642 = data.types.get(642);
        if (force) {
            for (int k = t283.live.size() - 1; k >= 0; k--) if (!t283.live.get(k).dead) destroy(t283.live.get(k));
            for (int k = t642.live.size() - 1; k >= 0; k--) if (!t642.live.get(k).dead) destroy(t642.live.get(k));
            return;
        }
        if (t642.live.isEmpty()) return;
        boolean hasButtons = false;
        for (int k = 0; k < t283.live.size(); k++) if (!t283.live.get(k).dead) { hasButtons = true; break; }
        if (hasButtons) return;
        for (int k = t642.live.size() - 1; k >= 0; k--) {
            GameData.Inst title = t642.live.get(k);
            if (title.dead) continue;
            boolean anyText = false;
            if (title.partners != null) {
                for (int p = 0; p < title.partners.size(); p++) {
                    GameData.Inst pt = title.partners.get(p);
                    if (pt != title && !pt.dead && pt.text != null && !pt.text.trim().isEmpty()) { anyText = true; break; }
                }
            }
            if (!anyText) destroy(title);
        }
    }
    /** Converts a screen point (dp) to the coordinates of a layer. */
    public double[] screenToLayer(GameData.Layer ly, double sx, double sy) {
        double ox = data.designW / 2.0, oy = data.designH / 2.0;
        double cx = (scrollX - ox) * ly.parallaxX + ox, cy = (scrollY - oy) * ly.parallaxY + oy;
        double k = ly.scale > 0 ? ly.scale : 1;
        return new double[]{cx + (sx - viewW / 2) / k, cy + (sy - viewH / 2) / k};
    }
    public boolean hit(GameData.Inst in, double sx, double sy) {
        if (in.dead || !in.visible || in.layer == null || !in.layer.visible || in.type.plugin == GameData.P_TEXT && false) return false;
        double[] p = screenToLayer(in.layer, sx, sy);
        double dx = p[0] - in.x, dy = p[1] - in.y, c = Math.cos(-in.angle), s = Math.sin(-in.angle);
        double lx = dx * c - dy * s, ly = dx * s + dy * c;
        double w = Math.abs(in.w), h = Math.abs(in.h);
        return lx >= -in.hx * w && lx <= (1 - in.hx) * w && ly >= -in.hy * h && ly <= (1 - in.hy) * h;
    }
    /** Instances of a type that the given screen point touches. */
    public List<GameData.Inst> hits(GameData.Type t, double sx, double sy) {
        List<GameData.Inst> r = new ArrayList<GameData.Inst>();
        for (GameData.Inst i : picked(t)) if (hit(i, sx, sy)) r.add(i);
        return r;
    }

    /** Camera follows objects with an enabled ScrollTo behaviour; the view stays inside the layout (as in the original). */
    void updateCamera() {
        double sx = 0, sy = 0; int n = 0;
        for (Object[] st : scrollTypes) { GameData.Type t = (GameData.Type) st[0]; String bn = (String) st[1];
            for (int k = 0; k < t.live.size(); k++) { GameData.Inst i = t.live.get(k); double[] p = i.beh.get(bn); if (!i.dead && p != null && p.length > 0 && p[0] != 0) { sx += i.x; sy += i.y; n++; } } }
        if (n == 0 || layout == null) return;
        scrollX = sx / n; scrollY = sy / n;
        if (time >= shakeStart && time < shakeEnd) {                                      // camera shake (same formula as the original behaviour)
            double mag = shakeMag * Math.min(timeScale, 1);
            if (shakeMode == 0) mag *= 1 - (time - shakeStart) / (shakeEnd - shakeStart);
            double ang = lib.rng.nextDouble() * Math.PI * 2, dist = lib.rng.nextDouble() * mag;
            scrollX += Math.cos(ang) * dist; scrollY += Math.sin(ang) * dist;
        }
        scrollX = layout.w > viewW ? Math.max(viewW / 2, Math.min(layout.w - viewW / 2, scrollX)) : layout.w / 2.0;
        scrollY = layout.h > viewH ? Math.max(viewH / 2, Math.min(layout.h - viewH / 2, scrollY)) : layout.h / 2.0;
    }

    static final class Trig { String fname; int[] types; final Event e; final int cond; final Sheet sheet; final int order; Trig(Event e, int c, Sheet s, int o) { this.e = e; cond = c; sheet = s; order = o; } }
    private int nextTrigOrder;
    static final class Wait { double until; Event e; int nextAct; Map<GameData.Type, List<GameData.Inst>> sol = new HashMap<GameData.Type, List<GameData.Inst>>(); Map<String, Object> scope; }

    /** Counts distinct non-empty tile IDs in a tilemap instance (0=empty, 1=uniform base ground/water, >1=painted map/roads). */
    private static int tilemapTileKinds(GameData.Inst in) {
        if (in == null || in.tiles == null) return 999;
        Set<Integer> seen = new HashSet<Integer>();
        for (int t : in.tiles) {
            if (t == -1) continue;
            seen.add(t & Tilemap.ID_MASK);
            if (seen.size() > 16) break;
        }
        return seen.size();
    }
    private static int behaviorKind(String k) {
        if (k.startsWith("Bullet")) return K_BULLET;
        if (k.startsWith("Fade")) return K_FADE;
        if (k.startsWith("EightDir")) return K_EIGHTDIR;
        if (k.startsWith("Pin")) return K_PIN;
        if (k.startsWith("scrollto")) return K_SCROLLTO;
        if (k.startsWith("DragnDrop")) return K_DRAG;
        if (k.startsWith("destroy")) return K_DESTROYOUT;
        if (k.startsWith("solid")) return K_SOLID;
        if (k.startsWith("bound")) return K_BOUND;
        if (k.startsWith("Car")) return K_CAR;
        if (k.startsWith("Flash")) return K_FLASH;
        if (k.startsWith("Rotate")) return K_ROTATE;
        if (k.startsWith("Sin")) return K_SIN;
        if (k.startsWith("Anchor")) return K_ANCHOR;
        if (k.startsWith("Timer")) return K_TIMER;
        if (k.startsWith("Turret")) return K_TURRET;
        return K_NONE;
    }
    private boolean[] removedF;
    public Engine(GameData data, EventModel ev) {
        this.data = data; this.ev = ev;
        fn = new String[ev.refs.size()];
        for (int i = 0; i < fn.length; i++)
            fn[i] = ev.refs.get(i).replaceFirst("^cr\\.", "").replace("plugins_.", "").replace("behaviors.", "").replace("system_object", "system").replace(".prototype", "");
        removedF = new boolean[fn.length]; for (int i = 0; i < fn.length; i++) removedF[i] = OfflinePolicy.removed(fn[i]);
        viewW = data.designW; viewH = data.designH;
        for (GameData.Type t : data.types) {
            t.bk = new int[t.behaviors.size()]; boolean tick = false, pin = false;
            if (t.isFamily) { for (int b = 0; b < t.bk.length; b++) { t.bk[b] = behaviorKind(fn[Integer.parseInt(t.behaviorKinds.get(b))]); } continue; }
            for (int b = 0; b < t.bk.length; b++) {
                int kind = behaviorKind(fn[Integer.parseInt(t.behaviorKinds.get(b))]);
                t.bk[b] = kind;
                if (kind == K_BULLET || kind == K_FADE || kind == K_EIGHTDIR || kind == K_DESTROYOUT || kind == K_BOUND || kind == K_CAR
                        || kind == K_FLASH || kind == K_ROTATE || kind == K_SIN || kind == K_ANCHOR || kind == K_TURRET) tick = true;
                if (kind == K_PIN) pin = true;
                if (kind == K_SCROLLTO) scrollTypes.add(new Object[]{t, t.behaviors.get(b)});
            }
            if (tick) tickTypes.add(t); if (pin) pinTypes.add(t);
            for (int b = 0; b < t.bk.length; b++) if (t.bk[b] == K_SOLID) { solidTypes.add(t); t.isSolid = true; break; }
            for (int b = 0; b < t.bk.length; b++) if (t.bk[b] == K_DRAG) { dragTypes.add(t); t.hasDrag = true; break; }
            t.treeIdx = treeTypeIndex(t.index);
            for (int dki = 0; dki < DEPTH_OBSTACLE_TYPES.length; dki++) if (DEPTH_OBSTACLE_TYPES[dki] == t.index) { t.isDepthObstacle = true; break; }
            for (int cki = 0; cki < CAR_WRECK_TYPES.length; cki++) if (CAR_WRECK_TYPES[cki] == t.index) { t.isCarOrBuilding = true; break; }
            if (!t.isCarOrBuilding && data.types.size() > 928 && (t.families.contains(data.types.get(927)) || t.families.contains(data.types.get(928)))) t.isCarOrBuilding = true;
            boolean multi = false; for (List<GameData.Frame> fr : t.anims.values()) if (fr.size() > 1) multi = true;
            if (t.plugin == GameData.P_SPRITE && multi) animTypes.add(t);
            if (t.plugin == GameData.P_PARTICLES) particleTypes.add(t);
        }
        for (Sheet s : ev.sheets) sheets.put(s.name, s);
        for (Sheet s : ev.sheets) {
            prepare(s.events, null, true);
            List<Event> rtop = new ArrayList<Event>(s.events.size());
            for (Event e : s.events) {
                if (e.kind == EventModel.EV_VARIABLE) declare(globals, e);
                else if (e.kind == EventModel.EV_BLOCK && !e.isTrigger) rtop.add(e);
            }
            s.runnableTop = rtop.toArray(new Event[rtop.size()]);
            indexTriggers(s.events, s);
        }
        syncGroupArrayFromMaps();
        for (GameData.Layout l : data.layouts) for (GameData.Inst i : l.nonWorld) if (!defaults.containsKey(i.type)) defaults.put(i.type, i);   // arrays / dictionaries are created from their layout instance too
        for (GameData.Layout l : data.layouts) for (GameData.Layer y : l.layers) for (GameData.Inst i : y.insts)
            if (!defaults.containsKey(i.type)) defaults.put(i.type, i);       // first placed instance = "default instance"
            else if (i.type.plugin == GameData.P_TILEMAP && i.tiles != null && defaults.get(i.type).tiles != null) {
                GameData.Inst cur = defaults.get(i.type);
                int curKind = tilemapTileKinds(cur), newKind = tilemapTileKinds(i);
                // Prefer clean uniform tilemap templates (e.g. pure grass t475 or pure water t199) over smaller maps with baked-in roads/decor
                if (newKind < curKind || (newKind == curKind && (long) i.mapW * i.mapH < (long) cur.mapW * cur.mapH)) defaults.put(i.type, i);
            }
        // Normalize Island 1 ground chunk template (t475) to exact 17x17 (1020x1020) like t681/t682/t771 so chunks never overlap neighbor roads
        GameData.Inst tpl475 = defaults.get(data.types.get(475));
        if (tpl475 != null && tpl475.tiles != null && tpl475.mapW > 17 && tpl475.mapH > 17) {
            GameData.Inst clean475 = tpl475.copy();
            int[] t17 = new int[17 * 17];
            for (int ty = 0; ty < 17; ty++) for (int tx = 0; tx < 17; tx++) t17[ty * 17 + tx] = tpl475.tiles[ty * tpl475.mapW + tx];
            clean475.mapW = 17; clean475.mapH = 17; clean475.tiles = t17;
            defaults.put(data.types.get(475), clean475);
        }
    }

    // ------------------------------------------------------------------ loading
    private void prepare(List<Event> evs, Event parent, boolean top) {
        for (int k = 0; k < evs.size(); k++) {
            Event e = evs.get(k);
            if (e.kind != EventModel.EV_BLOCK) continue;
            if (!eventToId.containsKey(e)) { eventToId.put(e, idToEvent.size()); idToEvent.add(e); }
            e.topLevel = top; e.parent = parent;
            if (e.isGroup && e.groupName != null) {
                String gl = e.groupName.toLowerCase();
                groupInitial.put(gl, e.groupActive);
                int gid = getOrCreateGroupId(gl);
                groupInitArr[gid] = e.groupActive;
                e.groupId = gid;
            }
            boolean hasLoc = false;
            for (int sk = 0, sn = e.subs.size(); sk < sn; sk++) if (e.subs.get(sk).kind == EventModel.EV_VARIABLE) { hasLoc = true; break; }
            e.hasLocalVars = hasLoc;
            for (int ck = 0, cn = e.conds.size(); ck < cn; ck++) {
                Cnd c = e.conds.get(ck);
                c.isAiVisionDayMode = Lib.isAiVisionDayModeCond(c.sid);
            }
            e.isElse = !e.conds.isEmpty() && e.conds.get(0).objType == -1 && fn[e.conds.get(0).func].equals("system.cnds.Else");
            e.isTrigger = !e.orBlock && !e.conds.isEmpty() && e.conds.get(0).trigger > 0;
            Event next = k + 1 < evs.size() ? evs.get(k + 1) : null;
            e.hasElse = next != null && next.kind == EventModel.EV_BLOCK && !next.conds.isEmpty() && next.conds.get(0).objType == -1 && fn[next.conds.get(0).func].equals("system.cnds.Else");
            Set<Integer> ts = new LinkedHashSet<Integer>();
            for (Cnd c : e.conds) { if (c.objType >= 0) ts.add(c.objType); for (Param p : c.params) paramTypes(p, ts); }
            for (Act a : e.acts) { if (a.objType >= 0) ts.add(a.objType); for (Param p : a.params) paramTypes(p, ts); }
            List<Integer> extras = new ArrayList<Integer>();
            for (Act a : e.acts) {
                String afn = fn[a.func];
                if ((afn.equals("system.acts.CreateObject") || afn.equals("Sprite.acts.Spawn"))
                        && !a.params.isEmpty() && a.params.get(0).type == EventModel.P_OBJECT && a.params.get(0).raw instanceof Double) {
                    GameData.Type ct = data.types.get(((Double) a.params.get(0).raw).intValue());
                    if (ct.isFamily) {
                        for (int mk = 0; mk < ct.members.size(); mk++) {
                            GameData.Type mt = ct.members.get(mk);
                            extras.add(mt.index);
                            for (int fk = 0; fk < mt.families.size(); fk++) extras.add(mt.families.get(fk).index);
                        }
                    } else {
                        for (int fk = 0; fk < ct.families.size(); fk++) extras.add(ct.families.get(fk).index);
                    }
                }
            }
            for (int ti : ts) { GameData.Type ty = data.types.get(ti); if (ty.container != null) for (GameData.Type ct : ty.container) extras.add(ct.index); }
            ts.addAll(extras);
            e.solTypes = new int[ts.size()]; int j = 0; for (int t : ts) e.solTypes[j++] = t;
            prepare(e.subs, e, false);
        }
    }
    private void paramTypes(Param p, Set<Integer> ts) {
        if (p.type == EventModel.P_OBJECT && p.raw instanceof Double) ts.add(((Double) p.raw).intValue());
        if (p.sub != null) for (Param q : p.sub) paramTypes(q, ts);
    }
    private void indexTriggers(List<Event> evs, Sheet s) {
        for (Event e : evs) {
            if (e.kind != EventModel.EV_BLOCK) continue;
            for (int i = 0; i < e.conds.size(); i++) {
                Cnd c = e.conds.get(i);
                if (c.trigger > 0 && (e.orBlock || i == 0)) {
                    String key = c.objType + "|" + fn[c.func];
                    List<Trig> l = triggers.get(key); if (l == null) { l = new ArrayList<Trig>(); triggers.put(key, l); }
                    Trig nt = new Trig(e, i, s, nextTrigOrder++); l.add(nt);
                    if (fn[c.func].equals("Function.cnds.OnFunction") && !c.params.isEmpty() && c.params.get(0).expr != null && c.params.get(0).expr.type == EventModel.X_STRING) {
                        nt.fname = String.valueOf(c.params.get(0).expr.value).toLowerCase();                 // function triggers are looked up by name
                        List<Trig> fl = fnIndex.get(c.objType + "|" + nt.fname); if (fl == null) { fl = new ArrayList<Trig>(); fnIndex.put(c.objType + "|" + nt.fname, fl); }
                        fl.add(nt);
                    }
                }
            }
            indexTriggers(e.subs, s);
        }
    }
    private void declare(Map<String, Object> scope, Event v) {
        List<?> r = (List<?>) v.raw;                       // [1, name, type(0 number / 1 string), initial, ...]
        scope.put((String) r.get(1), r.get(3) instanceof Double || r.get(3) instanceof String ? r.get(3) : (Values.num(r.get(2)) == 1 ? (Object) "" : (Object) 0.0));
    }

    // ------------------------------------------------------------------ layouts
    public void startLayout(String name) {
        name = OfflinePolicy.redirectLayout(name);
        trace.add("layout -> " + name);
        GameData.Layout src = data.layout(name);
        if (src == null) { note("layout:" + name); return; }
        if (layout == null)                                               // like the original runtime: global arrays / dictionaries of EVERY layout exist from the start
            for (GameData.Layout l0 : data.layouts) for (GameData.Inst ni : l0.nonWorld) if (ni.type.global) { GameData.Inst c0 = ni.copy(); c0.layer = null; addLive(c0); }
        List<GameData.Inst> keep = new ArrayList<GameData.Inst>(); Set<Integer> keepUids = new HashSet<Integer>();
        for (GameData.Type t : data.types) if (t.global) for (GameData.Inst i : t.live) if (!i.dead) { keep.add(i); keepUids.add(i.uid); }
        for (GameData.Type t : data.types) { t.live.clear(); t.sol = EMPTY_SOL; t.solAll = true; }
        waits.clear(); deathRow.clear(); deathRowSet.clear(); scopes.clear(); funcStack.clear(); topReturnValue = 0.0; touches.clear(); groupState.clear();
        tentWarnQueue.clear(); inTentNoice = false;
        syncGroupArrayFromMaps();
        menuCreditInst = null;
        invWasOpen = false; invAnim = 1.0; invSlideT = 1.0; invDimAlpha = 0.0; invDimInst = null;
        padWasOpen = false; padReady = false; padPageLoaded = false; padCloseSoundPlayed = false; padAnim = 1.0; padCloseAnim = 0.0; padCurOffY = 0.0; padDimAlpha = 0.0; padDimInst = null;
        pauseWasOpen = false; pauseAnim = 1.0; pauseCurOffY = 0.0; pauseDimAlpha = 0.0; pauseDimInst = null;
        perkWasOpen = false; perkAnim = 1.0; perkCurOffY = 0.0; perkDimAlpha = 0.0; perkDimInst = null; perkLastTab = -1; perkBaseOp.clear();
        wasInCar = false; lastDrivenCarUid = -1;
        tentTestItemSpawned = false;
        lastReloadFullTick = -10; lastReloadNoAmmoTick = -10;
        seenZedEyes.clear();
        sweptTrees.clear();
        sweptBushes.clear();
        unlocksCurrentDisabled = false;
        unlocksCharsAligned = false;
        menuOverlayClosing = false;
        menuOverlayAlpha = 0.0;
        lib.onLayoutReset();
        layout = src.copy();
        cacheLayoutLayers();
        for (GameData.Layer y : layout.layers) for (Iterator<GameData.Inst> it = y.insts.iterator(); it.hasNext();) {
            GameData.Inst i = it.next();
            if (keepUids.contains(i.uid)) { it.remove(); continue; }          // a persistent (global) object already exists
            i.layer = y; addLive(i);
        }
        for (GameData.Inst i : layout.nonWorld) if (!keepUids.contains(i.uid)) addLive(i);
        for (GameData.Inst i : keep) {
            addLive(i);
            if (i.layer != null) { GameData.Layer tgt = null; for (GameData.Layer y : layout.layers) if (y.name.equals(i.layer.name)) tgt = y; if (tgt == null) tgt = layout.layers.get(0); i.layer = tgt; tgt.insts.add(i); }
        }
        for (GameData.Type t : data.types) if (Lib.isSingleton(t.plugin)) { GameData.Inst i = new GameData.Inst(); i.type = t; i.uid = nextUid++; i.vars = new Object[t.instVarCount]; t.live.add(i); }
        uidMap.clear(); for (GameData.Type t : data.types) if (!t.isFamily) for (GameData.Inst i : t.live) uidMap.put(i.uid, i);
        linkContainers();
        scrollX = data.designW / 2.0; scrollY = data.designH / 2.0;
        active.clear(); activate(layout.sheet);
        if ("Menu".equals(layout.name)) {
            // Reset persistent Menu overlay globals on every Menu entry (prevents stuck menu_achieves_open=1 after returning from gameplay)
            globals.put("menu_achieves_open", 0.0);
            globals.put("menu_section", "main");
            globals.put("switching", 0.0);
        }
        if ("Map".equals(layout.name) || "Menu".equals(layout.name)) ensureAllUnlocksAndValidSkin();
        lib.initLayoutInstances();
        elseRan = false;
        fire(-1, "system.cnds.OnLayoutStart", null);
        fire(-1, "system.cnds.OnLoadFinished", null);
        syncMenuUi();
        lib.updatePins();
    }
    /** Initial instances of container types are paired by creation order (like the original runtime pairs them by IID). */
    private void linkContainers() {
        Set<List<GameData.Type>> done = new HashSet<List<GameData.Type>>();
        for (GameData.Type t : data.types) {
            if (t.container == null || !done.add(t.container)) continue;
            int n = Integer.MAX_VALUE; for (GameData.Type c : t.container) { int cnt = 0; for (GameData.Inst i : c.live) if (i.partners == null) cnt++; n = Math.min(n, cnt); }
            List<List<GameData.Inst>> lists = new ArrayList<List<GameData.Inst>>();
            for (GameData.Type c : t.container) { List<GameData.Inst> l = new ArrayList<GameData.Inst>(); for (GameData.Inst i : c.live) if (i.partners == null) l.add(i); lists.add(l); }
            for (int k = 0; k < n; k++) { List<GameData.Inst> group = new ArrayList<GameData.Inst>(); for (List<GameData.Inst> l : lists) group.add(l.get(k)); for (GameData.Inst i : group) i.partners = group; }
        }
    }
    /** Container types follow the selection of each other: the partners of the selected instances become selected. */
    void syncContainer(GameData.Type t) {
        if (t.container == null) return;
        for (GameData.Type o : t.container) {
            if (o == t) continue;
            if (t.solAll) { o.solAll = true; o.sol = new ArrayList<GameData.Inst>(); continue; }
            List<GameData.Inst> l = new ArrayList<GameData.Inst>();
            for (GameData.Inst i : t.sol) if (i.partners != null) for (GameData.Inst p : i.partners) if (p.type == o && !p.dead) l.add(p);
            o.solAll = false; o.sol = l;
        }
    }
    private void activate(String sheetName) {
        Sheet s = sheets.get(sheetName);
        if (s == null || active.contains(s)) return;
        active.add(s);
        for (Event e : s.events) if (e.kind == EventModel.EV_INCLUDE) activate((String) ((List<?>) e.raw).get(1));
    }

    // ------------------------------------------------------------------ main loop
    public void tick(double dtSeconds) {
        rawDt = Math.min(0.05, Math.max(0.0, dtSeconds));
        dt = dtSeconds * timeScale; time += dt; tickCount++;
        long a0 = prof == null ? 0 : System.nanoTime();
        lib.updateBehaviors(dt);
        updateCamera();
        if (prof != null) { profAdd("T behaviors+camera", a0); a0 = System.nanoTime(); }
        if (!queued.isEmpty()) { List<Object[]> q = new ArrayList<Object[]>(queued); queued.clear();
            for (Object[] f : q) fire((Integer) f[0], (String) f[1], null, (Object[]) f[2]); }
        resumeWaits();
        if (!tentWarnQueue.isEmpty()) {
            for (int qi = 0; qi < tentWarnQueue.size(); ) {
                PendingTentWarn pw = tentWarnQueue.get(qi);
                if (time >= pw.fireAt) {
                    tentWarnQueue.remove(qi);
                    callFunction("warn_zed", pw.args);
                } else {
                    qi++;
                }
            }
        }
        if (prof != null) { profAdd("T queued+waits", a0); a0 = System.nanoTime(); }
        for (int si = 0, sn = active.size(); si < sn; si++) {
            Event[] rt = active.get(si).runnableTop;
            if (rt == null) continue;
            for (int ei = 0, en = rt.length; ei < en; ei++) {
                runBlock(rt[ei], -1);
                if (!deathRow.isEmpty()) clearDeathRow();
            }
        }
        if (prof != null) { profAdd("T events (all sheets)", a0); a0 = System.nanoTime(); }
        lib.endTick();
        syncIdlePlayerAnims();
        syncPlayerRig();
        syncClothingHeat();
        syncWeaponInvariants();
        spawnTentTestItem();
        syncVehicleState();
        syncNpcAndTargeter();
        syncObstacleDepth();
        hideEmptyOrStaleSubMenu(false);
        syncMenuUi();
        syncMapPadUi();
        syncNearestInteraction();
        syncInventoryFeel();
        syncPauseMenuFeel();
        syncPerksMenuFeel();
        updateStick();
        lib.updatePins(); // snap pinned children (minimap tiles t512, Unlocks portraits, car bodies t805/t813, etc.) on the exact same frame they move
        syncVehicleVisuals();
        syncNightOverlayBounds();
        if (pendingLayout != null) { String n = pendingLayout; pendingLayout = null; startLayout(n); }
        if (pendingSave != null) {                                              // System: Save / Load state run at the end of the tick, like the original runtime
            String slot = pendingSave; pendingSave = null; trace.add("SAVE " + slot + " tick " + tickCount + " layout " + layout.name + " level_loading=" + globals.get("level_loading") + " sav_checked=" + globals.get("sav_checked") + " t85=" + data.types.get(85).live.size() + " t736=" + data.types.get(736).live.size());
            try {
                byte[] b = saveStateBytes();
                if (stateStore != null) stateStore.put(slot, b);
                fire(-1, "system.cnds.OnSaveComplete", null);
                // Immediately snap pinned loader city (t655) to sky (t659) on frame 0 of Go-to-menu so the dark city strip never flashes at the bottom before sliding down smoothly
                lib.updatePins();
            }
            catch (java.io.IOException ex) { fire(-1, "system.cnds.OnSaveFailed", null); }
        }
        if (pendingLoad != null) {
            String slot = pendingLoad; pendingLoad = null; trace.add("LOAD " + slot + " tick " + tickCount + " layout " + layout.name);
            byte[] b = stateStore == null ? null : stateStore.get(slot);
            boolean ok = false;
            if (b != null) try { loadStateBytes(b); ok = true; } catch (java.io.IOException ex) { note("loadstate:" + ex); }
            fire(-1, ok ? "system.cnds.OnLoadComplete" : "system.cnds.OnLoadFailed", null);
            if (ok && layout != null && layout.name.equals("Map")) {
                callFunction("items_update");
                callFunction("Recheck_inventory_cards");
                lib.updatePins();
            }
        }
    }
    private void runTop(Event e) {
        if (e.kind != EventModel.EV_BLOCK || e.isTrigger) return;
        runBlock(e, -1);
        clearDeathRow();
    }

    /** Fires a trigger (plugin event) across the type and its families in exact event-sheet order. */
    public void fire(int objType, String fnName, GameData.Inst inst, Object... payload) {
        List<Trig> list = null;
        if (fnName.equals("Function.cnds.OnFunction") && payload.length > 0 && payload[0] instanceof String) {
            List<Trig> all = triggers.get(objType + "|" + fnName);
            if (all != null) {
                String want = ((String) payload[0]).toLowerCase();
                list = new ArrayList<Trig>();
                List<Trig> byName = fnIndex.get(objType + "|" + want);
                if (byName != null) list.addAll(byName);
                for (Trig t0 : all) if (t0.fname == null) list.add(t0);
            }
        } else {
            List<Trig> own = triggers.get(objType + "|" + fnName);
            boolean hasFams = inst != null && objType >= 0 && objType == inst.type.index && !inst.type.families.isEmpty();
            if (!hasFams) {
                if (own != null) list = new ArrayList<Trig>(own);
            } else {
                list = new ArrayList<Trig>();
                if (own != null) list.addAll(own);
                for (int k = 0; k < inst.type.families.size(); k++) {
                    List<Trig> fl = triggers.get(inst.type.families.get(k).index + "|" + fnName);
                    if (fl != null) list.addAll(fl);
                }
                // own type triggers run before family triggers (exact c2runtime.js order)
            }
        }
        if (fnName.startsWith("Touch.") && trace.size() < 500) trace.add("fire " + fnName + " key=" + objType + " triggers=" + (list == null ? 0 : list.size()));
        if (list == null || list.isEmpty()) return;
        boolean anyTopLevel = false;
        for (int idx = 0; idx < list.size(); idx++) {
            Trig t = list.get(idx);
            if (!active.contains(t.sheet)) continue;
            if (t.e.topLevel) anyTopLevel = true;
            Object[] sp = trigPayload; GameData.Inst si = trigInst; Cnd sc = trigCnd; boolean se = elseRan;
            trigPayload = payload; trigInst = inst; trigCnd = t.e.conds.get(t.cond);
            List<Event> chain = new ArrayList<Event>(); for (Event p = t.e.parent; p != null; p = p.parent) chain.add(0, p);
            if (t.types == null) { Set<Integer> ts0 = new LinkedHashSet<Integer>(); for (Event p : chain) for (int ti : p.solTypes) ts0.add(ti); collectTypes(t.e, ts0); int[] b0 = new int[ts0.size()]; int q0 = 0; for (int ti : ts0) b0[q0++] = ti; t.types = b0; }
            int callerN = 0; for (Event p = curEvent; p != null; p = p.parent) callerN += p.solTypes.length;
            int[] tsa = t.types;
            if (callerN > 0) {
                tsa = java.util.Arrays.copyOf(t.types, t.types.length + callerN);
                int q = t.types.length;
                for (Event p = curEvent; p != null; p = p.parent) {
                    for (int ti : p.solTypes) {
                        boolean dup = false;
                        for (int k = 0; k < q; k++) if (tsa[k] == ti) { dup = true; break; }
                        if (!dup) tsa[q++] = ti;
                    }
                }
                if (q < tsa.length) tsa = java.util.Arrays.copyOf(tsa, q);
            }
            int snapMark = pushSnap(tsa);
            for (int ti : tsa) { GameData.Type ty = data.types.get(ti); ty.solAll = true; ty.sol = EMPTY_SOL; }
            int pushed = 0;
            try {
                boolean ok = true;
                for (Event p : chain) {
                    if (p.isGroup && !groupOn(p)) { ok = false; break; }
                    boolean hasVars = false; for (Event sv : p.subs) if (sv.kind == EventModel.EV_VARIABLE) hasVars = true;
                    if (hasVars) { Map<String, Object> sc2 = new HashMap<String, Object>(); for (Event sv : p.subs) if (sv.kind == EventModel.EV_VARIABLE) declare(sc2, sv); scopes.push(sc2); pushed++; }
                    boolean r = p.orBlock ? p.conds.isEmpty() : true;
                    for (int i = 0; i < p.conds.size(); i++) { boolean c = runCnd(p, p.conds.get(i), false); if (p.orBlock) { if (c) r = true; } else if (!c) { r = false; break; } }
                    if (!r) { ok = false; break; }
                }
                if (ok) runBlock(t.e, t.cond);
            } finally { popSnap(snapMark); while (pushed-- > 0) scopes.pop(); trigPayload = sp; trigInst = si; trigCnd = sc; elseRan = se; }
        }
        if (anyTopLevel && curEvent == null) clearDeathRow();
    }
    private void collectTypes(Event e, Set<Integer> out) { for (int ti : e.solTypes) out.add(ti); for (Event sub : e.subs) if (sub.kind == EventModel.EV_BLOCK) collectTypes(sub, out); }
    public int typeOfPlugin(int plugin) { for (GameData.Type t : data.types) if (t.plugin == plugin) return t.index; return -1; }

    // ------------------------------------------------------------------ events
    public boolean isGroupActive(String name) {
        String k = lower(name);
        Integer id = groupIds.get(k);
        if (id != null) return groupActive[id];
        Boolean o = groupState.get(k);
        if (o != null) return o;
        Boolean i = groupInitial.get(k); return i != null && i;
    }
    /** mode: 0 = deactivate, 1 = activate, 2 = toggle (same numbering as the original action). */
    public void setGroup(String name, int mode) {
        String k = lower(name);
        int id = getOrCreateGroupId(k);
        boolean next = mode == 2 ? !groupActive[id] : mode == 1;
        groupActive[id] = next;
        groupState.put(k, next);
    }
    private boolean groupOn(Event e) {
        int gid = e.groupId;
        return gid >= 0 ? groupActive[gid] : isGroupActive(e.groupName);
    }

    private static boolean isPureSysFastCnd(Cnd c, String[] fn) {
        if (c.objType != -1 || c.looping) return false;
        if (c.hot == 0) {
            String nm = fn[c.func];
            if (nm.equals("system.cnds.CompareVar")) c.hot = 1;
            else if (nm.equals("system.cnds.Else")) c.hot = 2;
            else if (nm.equals("system.cnds.IsGroupActive")) c.hot = 3;
            else if (nm.equals("system.cnds.Every")) c.hot = 7;
            else if (nm.equals("system.cnds.TriggerOnce")) c.hot = 8;
            else if (nm.equals("system.cnds.Compare")) c.hot = 9;
            else c.hot = -1;
        }
        return c.hot > 0;
    }

    private void runBlock(Event e, int trigIndex) {
        if (e.kind != EventModel.EV_BLOCK) return;
        if (e.isGroup && !groupOn(e)) return;
        if (e.isTrigger && trigIndex < 0) return;
        if (!e.isElse) elseRan = false;
        int startCond = 0;
        if (!e.orBlock && !e.hasLocalVars && !e.conds.isEmpty()) {
            // Fast-path: test leading pure System conditions (IsGroupActive, CompareVar, Every, TriggerOnce, Else, Compare)
            // BEFORE pushing/popping SOL snapshots so rejected blocks cost zero snapshot work!
            int cn = e.conds.size();
            while (startCond < cn) {
                Cnd c = e.conds.get(startCond);
                if (!isPureSysFastCnd(c, fn)) break;
                long pt = prof == null ? 0 : System.nanoTime();
                boolean cr = runCnd(e, c, startCond == trigIndex);
                if (prof != null) profAdd("C " + fn[c.func], pt);
                if (!cr) return;
                startCond++;
            }
        }
        boolean needSnap = e.solTypes.length > 0 && (e.orBlock || startCond < e.conds.size() || !e.acts.isEmpty() || !e.subs.isEmpty());
        int snapMark = needSnap ? pushSnap(e.solTypes) : -1;
        boolean pushed = false;
        try {
            if (e.hasLocalVars) {
                for (int k = 0, n = e.subs.size(); k < n; k++) {
                    Event s = e.subs.get(k);
                    if (s.kind == EventModel.EV_VARIABLE) { if (!pushed) { scopes.push(new HashMap<String, Object>()); pushed = true; } declare(scopes.peek(), s); }
                }
            }
            boolean ok;
            if (e.orBlock) {
                // OR block (same as the original runtime): the first condition on an object type picks from the inherited selection and keeps the rest
                // in "else instances"; every further condition on that type tests only those and adds the matches, so the result is the union.
                ok = e.conds.isEmpty();
                Map<GameData.Type, List<GameData.Inst>> union = new LinkedHashMap<GameData.Type, List<GameData.Inst>>(), rest = new LinkedHashMap<GameData.Type, List<GameData.Inst>>();
                for (int i = 0; i < e.conds.size(); i++) {
                    Cnd c = e.conds.get(i); if (c.trigger > 0 && i != trigIndex) continue;
                    if (c.objType < 0) {
                        // Exact c2runtime.js eval_object_exp parity: System conditions inside an OR-block
                        // fall back to sol.else_instances (rest) when an earlier OR branch emptied t.sol
                        // (e.g. zombie night vision: `t915 IsOverlapping t929 OR distance(zombie, t915) <= 175`).
                        List<GameData.Type> restored = null;
                        for (Map.Entry<GameData.Type, List<GameData.Inst>> re : rest.entrySet()) {
                            GameData.Type rt = re.getKey();
                            if (!rt.solAll && rt.sol.isEmpty() && !re.getValue().isEmpty()) {
                                rt.sol = new ArrayList<GameData.Inst>(re.getValue());
                                if (restored == null) restored = new ArrayList<GameData.Type>();
                                restored.add(rt);
                            }
                        }
                        if (runCnd(e, c, i == trigIndex)) ok = true;
                        if (restored != null) for (int rk = 0; rk < restored.size(); rk++) restored.get(rk).sol = EMPTY_SOL;
                        continue;
                    }
                    GameData.Type t = data.types.get(c.objType);
                    List<GameData.Inst> source;
                    if (!union.containsKey(t)) {
                        boolean keepPending = !t.solAll && !deathRowSet.isEmpty();
                        source = new ArrayList<GameData.Inst>();
                        for (GameData.Inst in : (t.solAll ? t.live : t.sol)) if (!in.dead || (keepPending && deathRowSet.contains(in))) source.add(in);
                    }
                    else { source = rest.get(t); t.solAll = false; t.sol = new ArrayList<GameData.Inst>(source); }
                    boolean r = runCnd(e, c, i == trigIndex);
                    List<GameData.Inst> kept = t.solAll ? new ArrayList<GameData.Inst>(t.live) : new ArrayList<GameData.Inst>(t.sol);
                    Set<GameData.Inst> keptSet = Collections.newSetFromMap(new IdentityHashMap<GameData.Inst, Boolean>()); keptSet.addAll(kept);
                    List<GameData.Inst> notKept = new ArrayList<GameData.Inst>(); for (GameData.Inst in : source) if (!keptSet.contains(in)) notKept.add(in);
                    List<GameData.Inst> u = union.get(t); if (u == null) { u = new ArrayList<GameData.Inst>(); union.put(t, u); }
                    if (r) { for (GameData.Inst in : kept) if (!u.contains(in)) u.add(in); ok = true; }
                    rest.put(t, notKept);
                }
                for (Map.Entry<GameData.Type, List<GameData.Inst>> en : union.entrySet()) {
                    GameData.Type t = en.getKey();
                    t.solAll = false;
                    List<GameData.Inst> uList = en.getValue();
                    if (uList.isEmpty() && ok) {
                        List<GameData.Inst> fallback = rest.get(t);
                        if (fallback != null && !fallback.isEmpty()) uList = fallback;
                    }
                    t.sol = uList;
                    if (t.container != null) syncContainer(t);
                }
            } else {
                ok = true;
                for (int i = startCond, cn = e.conds.size(); i < cn; i++) {
                    Cnd c = e.conds.get(i);
                    if (c.looping) { runLoop(e, i, trigIndex, snapMark >= 0 ? snapMark : snapTop); ok = false; break; }
                    long pt = prof == null ? 0 : System.nanoTime();
                    boolean cr = runCnd(e, c, i == trigIndex);
                    if (prof != null) profAdd("C " + fn[c.func], pt);
                    if (!cr) { ok = false; break; }
                }
            }
            if (ok) { if (e.hasElse) elseRan = true; runActions(e, 0); }
        } finally {
            if (needSnap) popSnap(snapMark);
            if (pushed) scopes.pop();
        }
    }

    private void runLoop(Event e, int L, int trigIndex, int snapMark) {
        Cnd c = e.conds.get(L);
        ownerType = c.objType;
        Loop lp = lib.loop(fn[c.func], c);
        if (lp == null) { note("loop " + fn[c.func]); return; }
        loops.push(lp);
        try {
            if (fn[c.func].equals("system.cnds.While")) {                       // While: repeats while all conditions below it hold
                for (int guard = 0; guard < 200000; guard++) {
                    lp.index = guard; boolean ok = true;
                    for (int j = L + 1; j < e.conds.size(); j++) if (!runCnd(e, e.conds.get(j), j == trigIndex)) { ok = false; break; }
                    if (!ok) { restoreSnap(snapMark); break; }
                    runActions(e, 0); restoreSnap(snapMark);
                }
                return;
            }
            while (lp.next()) {
                boolean ok = true;
                for (int j = L + 1; j < e.conds.size(); j++) if (!runCnd(e, e.conds.get(j), j == trigIndex)) { ok = false; break; }
                if (ok) runActions(e, 0);
                lp.iterEnd();
                restoreSnap(snapMark);
            }
        } finally { loops.pop(); }
    }

    public void queue(int objType, String fnName, Object... payload) { queued.add(new Object[]{objType, fnName, payload}); }

    /** Runs actions from index 'from' and then the sub-events. */
    private void runActions(Event e, int from) {
        Event savedEv = curEvent; int savedIdx = curActIndex;
        for (int i = from; i < e.acts.size(); i++) {
            curEvent = e; curActIndex = i;
            long pt = prof == null ? 0 : System.nanoTime();
            boolean susp = runAct(e, e.acts.get(i));
            if (prof != null) profAdd("A " + fn[e.acts.get(i).func], pt);
            if (susp) { curEvent = savedEv; curActIndex = savedIdx; return; }   // Wait: continue later
        }
        curEvent = savedEv; curActIndex = savedIdx;
        boolean savedElse = elseRan;
        for (Event s : e.subs) { runBlock(s, -1); }
        elseRan = savedElse;
    }

    private boolean runCnd(Event e, Cnd c, boolean asTrigger) {
        String name = fn[c.func];
        if (removedF[c.func]) return false;
        if (c.objType == -1) {                                              // system condition
            ownerType = -1;
            if (c.hot == 0) {
                if (name.equals("system.cnds.CompareVar")) c.hot = 1;
                else if (name.equals("system.cnds.Else")) c.hot = 2;
                else if (name.equals("system.cnds.IsGroupActive")) c.hot = 3;
                else if (name.equals("system.cnds.Every")) c.hot = 7;
                else if (name.equals("system.cnds.TriggerOnce")) c.hot = 8;
                else if (name.equals("system.cnds.Compare")) c.hot = 9;
                else c.hot = -1;
            }
            if (c.hot == 2) return !elseRan != c.inverted;
            if (c.hot == 8) {
                boolean first = c.lastTriggerTick < tickCount - 1;
                c.lastTriggerTick = tickCount;
                return first != c.inverted;
            }
            if (c.hot == 3) {
                if (c.groupId == -2) {
                    if (!c.params.isEmpty() && c.params.get(0).expr != null && c.params.get(0).expr.type == EventModel.X_STRING) {
                        c.groupId = getOrCreateGroupId(lower(String.valueOf(c.params.get(0).expr.value)));
                    } else {
                        c.groupId = -1;
                    }
                }
                if (c.groupId >= 0) return groupActive[c.groupId] != c.inverted;
                Object[] a = evalParams(c.params, -1);
                return isGroupActive(Values.str(a[0])) != c.inverted;
            }
            if (c.hot == 7) {
                double interval = Values.num(evalParam(c.params.get(0)));
                if (Double.isNaN(c.nextEveryTime)) c.nextEveryTime = time + interval;
                boolean fired = false;
                if (time >= c.nextEveryTime) { c.nextEveryTime = time + interval; fired = true; }
                return fired != c.inverted;
            }
            if (name.equals("system.cnds.PickRandom")) {                      // picks one random instance of the object (like the original)
                Object[] pa = evalParams(c.params, -1); GameData.Type pt = data.types.get((int) Values.num(pa[0]));
                List<GameData.Inst> cand = new ArrayList<GameData.Inst>(); for (GameData.Inst i : (pt.solAll ? pt.live : pt.sol)) if (!i.dead) cand.add(i);
                if (cand.isEmpty()) return c.inverted;
                GameData.Inst pick = cand.get(lib.rng.nextInt(cand.size()));
                pt.solAll = false; pt.sol = new ArrayList<GameData.Inst>(Collections.singletonList(pick)); syncContainer(pt);
                return !c.inverted;
            }
            Object[] a = evalParams(c.params, -1);
            boolean r;
            if (c.hot == 1) {
                String varName = Values.str(a[0]);
                Object curVal = lookupVar(varName);
                if (c.isAiVisionDayMode && Values.num(curVal) == 0.0 && !isDarkEnoughForStealth()) curVal = 1.0;
                r = Values.cmp(curVal, (int) Values.num(a[1]), a[2]);
            }
            else if (c.hot == 9) r = Values.cmp(a[0], (int) Values.num(a[1]), a[2]);
            else r = lib.cnd(name, null, a, c, asTrigger);
            return r != c.inverted;
        }
        GameData.Type t = data.types.get(c.objType);
        if (asTrigger && trigInst != null) {                                // trigger with a known instance: select it
            t.solAll = false; t.sol = new ArrayList<GameData.Inst>(Collections.singletonList(trigInst));
            if (t.container != null) syncContainer(t);
        }
        List<GameData.Inst> pool = t.solAll ? t.live : t.sol;               // read-only here (conditions replace selection lists, never edit them)
        if (name.endsWith(".cnds.PickByUID")) {                              // picks the object with the given UID itself (same as the original plugin)
            double uidv = 0; ownerType = c.objType; solIndex = 0; uidv = Values.num(evalParams(c.params, c.objType)[0]);
            int uid = (int) uidv;
            if (c.inverted) {
                List<GameData.Inst> keep = new ArrayList<GameData.Inst>();
                for (GameData.Inst i : pool) if (!i.dead && i.uid != uid) keep.add(i);
                t.solAll = false; t.sol = keep; if (t.container != null) syncContainer(t);
                return !keep.isEmpty();
            }
            GameData.Inst hit = uidMap.get(uid);
            if (hit == null || hit.dead) return false;
            if (!t.solAll && !t.sol.contains(hit)) return false;
            boolean typeOk = hit.type == t || hit.type.families.contains(t);
            if (!typeOk) return false;
            t.solAll = false; t.sol = new ArrayList<GameData.Inst>(Collections.singletonList(hit));
            if (t.container != null) syncContainer(t);
            return true;
        }
        if (lib.isPicker(name)) {                                           // collisions, distance picks, line of sight: pickCnd handles c.inverted directly
            ownerType = c.objType; solIndex = 0;
            return lib.pickCnd(name, t, pool, evalParams(c.params, c.objType), c);
        }
        if (c.isStatic || Lib.isSingleton(t.plugin) || pool.isEmpty() && asTrigger) {    // evaluated once, not per instance
            ownerType = c.objType; solIndex = 0;
            Object[] a = evalParams(c.params, c.objType);
            GameData.Inst one = pool.isEmpty() ? null : pool.get(0);
            boolean r = objCnd(name, c, one, a, asTrigger);
            return r != c.inverted;
        }
        int n = pool.size();
        if (n == 0) {
            if (lib.picksItself(name)) return false;
            t.solAll = false; t.sol = EMPTY_SOL;
            if (t.container != null) syncContainer(t);
            return false;
        }
        if (name.equals("Timer.cnds.OnTimer") && !c.inverted && !lib.hasActiveTimers()) {
            t.solAll = false; t.sol = EMPTY_SOL;
            if (t.container != null) syncContainer(t);
            return false;
        }
        List<GameData.Inst> kept = null;
        if (c.pure == 0) { boolean v = false; for (Param p : c.params) if (varies(p, c.objType) || impureParam(p)) v = true; c.pure = (byte) (v ? 2 : 1); }
        Object[] hoisted = null;
        if (c.pure == 1) { ownerType = c.objType; solIndex = 0; hoisted = evalParams(c.params, c.objType); }   // parameters are the same for every instance: evaluate once
        boolean keepPending = !t.solAll && !deathRowSet.isEmpty();
        for (int i = 0; i < n; i++) {
            GameData.Inst in = pool.get(i); if (in.dead && !(keepPending && deathRowSet.contains(in))) continue;
            ownerType = c.objType; solIndex = i;
            Object[] a = hoisted != null ? hoisted : evalParams(c.params, c.objType);
            if (objCnd(name, c, in, a, asTrigger) != c.inverted) {
                if (kept == null) kept = new ArrayList<GameData.Inst>(Math.min(n, 8));
                kept.add(in);
            }
        }
        if (lib.picksItself(name)) { return !t.sol.isEmpty() || t.solAll && !t.live.isEmpty(); }   // PickByUID & co. set the SOL themselves
        t.solAll = false; t.sol = kept != null ? kept : EMPTY_SOL;
        if (t.container != null) syncContainer(t);
        return kept != null;
    }

    /** @return true if the action asked to suspend the event (Wait). */
    /** Object condition; the most frequent ones are dispatched without the big string switch of Lib. */
    private boolean objCnd(String name, Cnd c, GameData.Inst in, Object[] a, boolean trig) {
        if (c.hot == 0) {
            if (name.equals("Arr.cnds.CompareXY")) c.hot = 4;
            else if (name.equals("Function.cnds.OnFunction")) c.hot = 5;
            else if (name.endsWith(".cnds.CompareInstanceVar")) c.hot = 6;
            else if (name.endsWith(".cnds.IsBoolInstanceVarSet")) c.hot = 7;
            else if (name.equals("Sprite.cnds.AngleWithin")) c.hot = 8;
            else if (name.equals("Timer.cnds.OnTimer")) {
                c.hot = 9;
                if (!c.params.isEmpty() && c.params.get(0).expr != null && c.params.get(0).expr.type == EventModel.X_STRING) {
                    c.timerKey = c.behavior + "|" + String.valueOf(c.params.get(0).expr.value).toLowerCase();
                }
            }
            else c.hot = -1;
        }
        if (c.hot == 9) return lib.timerFiredKey(in, c.timerKey != null ? c.timerKey : (c.behavior + "|" + Values.str(a[0]).toLowerCase()));
        if (c.hot > 0) return lib.cndHot(c.hot, in, a, trig);
        return lib.cnd(name, in, a, c, trig);
    }
    private boolean runAct(Event e, Act a) {
        String name = fn[a.func];
        if (removedF[a.func]) return false;
        if (a.objType == -1) {
            ownerType = -1;
            if (a.hot == 0) a.hot = (byte) (name.equals("system.acts.SetVar") ? 1 : -1);
            Object[] p = evalParams(a.params, -1);
            if (a.hot == 1) { String nm = Values.str(p[0]); Object cur = lookupVar(nm); setVar(nm, p[1] instanceof String || cur instanceof String ? (Object) Values.str(p[1]) : (Object) Values.num(p[1])); return false; }
            return lib.act(name, null, p, a, e);
        }
        GameData.Type t = data.types.get(a.objType);
        List<GameData.Inst> pool = t.solAll ? t.live : t.sol;
        if (a.varies == 0) { boolean v = false; for (Param p : a.params) if (varies(p, a.objType)) v = true; a.varies = (byte) (v ? 2 : 1); }
        boolean varies = a.varies == 2;
        Object[] shared = null;
        if (Lib.isSingleton(t.plugin) || pool.isEmpty() && !Lib.actsWithoutInstance(name)) {
            if (pool.isEmpty() && !Lib.isSingleton(t.plugin)) return false;                // nothing selected: nothing to do
            ownerType = a.objType; solIndex = 0;
            return lib.act(name, pool.isEmpty() ? null : pool.get(0), evalParams(a.params, a.objType), a, e);
        }
        boolean keepPending = !t.solAll && !deathRowSet.isEmpty();
        for (int i = 0, n = pool.size(); i < n; i++) {
            GameData.Inst in = pool.get(i); if (in.dead && !(keepPending && deathRowSet.contains(in))) continue;
            Object[] p;
            if (varies || shared == null) { ownerType = a.objType; solIndex = i; p = evalParams(a.params, a.objType); if (!varies) shared = p; } else p = shared;
            ownerType = a.objType;
            lib.act(name, in, p, a, e);
        }
        return false;
    }

    /** True when a parameter reads anything but literals, event variables and arithmetic (objects, system functions such as random). */
    private boolean impureParam(Param p) {
        if (p.expr != null) return impureExpr(p.expr);
        if (p.sub != null) for (Param q : p.sub) if (impureParam(q)) return true;
        return false;
    }
    private boolean impureExpr(Expr x) {
        if (x == null) return false;
        switch (x.type) {
            case EventModel.X_INT: case EventModel.X_FLOAT: case EventModel.X_STRING: case EventModel.X_EVENTVAR: return false;
            case EventModel.X_SYSTEM: case EventModel.X_OBJECT: case EventModel.X_BEHAVIOR: case EventModel.X_INSTVAR: return true;
            default: return impureExpr(x.a) || impureExpr(x.b) || impureExpr(x.c);
        }
    }
    private boolean varies(Param p, int owner) {
        if (p.expr != null) return exprVaries(p.expr, owner);
        if (p.sub != null) for (Param q : p.sub) if (varies(q, owner)) return true;
        return false;
    }
    private boolean exprVaries(Expr x, int owner) {
        if (x == null) return false;
        if ((x.type == EventModel.X_OBJECT || x.type == EventModel.X_INSTVAR || x.type == EventModel.X_BEHAVIOR) && x.objType == owner && x.instance == null) return true;
        if (x.type == EventModel.X_SYSTEM) { String n = fn[x.func]; if (n.equals("system.exps.random") || n.equals("system.exps.choose")) return true; }
        if (exprVaries(x.a, owner) || exprVaries(x.b, owner) || exprVaries(x.c, owner) || exprVaries(x.instance, owner)) return true;
        for (Expr q : x.args) if (exprVaries(q, owner)) return true;
        return false;
    }

    // ------------------------------------------------------------------ SOL helpers (flat zero-GC snapshot stack)
    private GameData.Type[] snapT = new GameData.Type[512];
    @SuppressWarnings("unchecked")
    private List<GameData.Inst>[] snapS = new List[512];
    private boolean[] snapA = new boolean[512];
    private int snapTop;
    @SuppressWarnings("unchecked")
    private int pushSnap(int[] types) {
        int mark = snapTop;
        int len = types.length;
        if (len == 0) return mark;
        if (snapTop + len > snapT.length) {
            int cap = Math.max(snapT.length * 2, snapTop + len + 64);
            snapT = Arrays.copyOf(snapT, cap);
            snapS = Arrays.copyOf(snapS, cap);
            snapA = Arrays.copyOf(snapA, cap);
        }
        for (int k = 0; k < len; k++) {
            GameData.Type ty = data.types.get(types[k]);
            int idx = snapTop++;
            snapT[idx] = ty;
            snapS[idx] = ty.sol;
            snapA[idx] = ty.solAll;
        }
        return mark;
    }
    private void restoreSnap(int mark) {
        for (int k = mark; k < snapTop; k++) {
            GameData.Type ty = snapT[k];
            ty.sol = snapS[k];
            ty.solAll = snapA[k];
            if (!ty.solAll) {
                for (int j = ty.sol.size() - 1; j >= 0; j--) {
                    GameData.Inst inst = ty.sol.get(j);
                    if (inst.dead && !deathRowSet.contains(inst)) ty.sol.remove(j);
                }
            }
        }
    }
    private void popSnap(int mark) {
        restoreSnap(mark);
        for (int k = mark; k < snapTop; k++) { snapT[k] = null; snapS[k] = null; }
        snapTop = mark;
    }
    private Map<GameData.Type, List<GameData.Inst>> snapshot(int[] types) {
        Map<GameData.Type, List<GameData.Inst>> m = new HashMap<GameData.Type, List<GameData.Inst>>();
        for (int t : types) { GameData.Type ty = data.types.get(t); m.put(ty, new ArrayList<GameData.Inst>(ty.sol)); }
        return m;
    }
    private Map<GameData.Type, Boolean> snapshotAll(int[] types) {
        Map<GameData.Type, Boolean> m = new HashMap<GameData.Type, Boolean>();
        for (int t : types) { GameData.Type ty = data.types.get(t); m.put(ty, ty.solAll); }
        return m;
    }
    private void restore(Map<GameData.Type, List<GameData.Inst>> s, Map<GameData.Type, Boolean> all) {
        for (Map.Entry<GameData.Type, List<GameData.Inst>> en : s.entrySet()) {
            GameData.Type t = en.getKey(); t.sol = en.getValue(); t.solAll = all.get(t);
            if (!t.solAll) for (Iterator<GameData.Inst> it = t.sol.iterator(); it.hasNext();) if (it.next().dead) it.remove();
        }
    }
    /** First living picked instance (no allocation); preserves narrowed SOL instances pending ClearDeathRow inside the same top-level event (exact C2 semantics). */
    public GameData.Inst pickFirst(GameData.Type t) {
        List<GameData.Inst> l = t.solAll ? t.live : t.sol;
        boolean keepPending = !t.solAll && !deathRowSet.isEmpty();
        for (int k = 0; k < l.size(); k++) { GameData.Inst i = l.get(k); if (!i.dead || (keepPending && deathRowSet.contains(i))) return i; }
        return null;
    }
    public int pickCount(GameData.Type t) {
        List<GameData.Inst> l = t.solAll ? t.live : t.sol;
        boolean keepPending = !t.solAll && !deathRowSet.isEmpty();
        int c = 0; for (int k = 0; k < l.size(); k++) { GameData.Inst i = l.get(k); if (!i.dead || (keepPending && deathRowSet.contains(i))) c++; }
        return c;
    }
    public GameData.Inst pickAt(GameData.Type t, int idx) {
        List<GameData.Inst> l = t.solAll ? t.live : t.sol;
        boolean keepPending = !t.solAll && !deathRowSet.isEmpty();
        int c = 0; for (int k = 0; k < l.size(); k++) { GameData.Inst i = l.get(k); if (i.dead && !(keepPending && deathRowSet.contains(i))) continue; if (c++ == idx) return i; }
        return null;
    }
    public List<GameData.Inst> picked(GameData.Type t) {
        List<GameData.Inst> r = new ArrayList<GameData.Inst>();
        boolean keepPending = !t.solAll && !deathRowSet.isEmpty();
        for (GameData.Inst i : t.solAll ? t.live : t.sol) if (!i.dead || (keepPending && deathRowSet.contains(i))) r.add(i);
        return r;
    }

    // ------------------------------------------------------------------ Wait
    public void addWait(double seconds, Event e, int nextAct) {
        Wait w = new Wait(); w.until = time + seconds; w.e = e; w.nextAct = nextAct;
        for (int t : e.solTypes) { GameData.Type ty = data.types.get(t); w.sol.put(ty, new ArrayList<GameData.Inst>(picked(ty))); }
        w.scope = scopes.isEmpty() ? null : new HashMap<String, Object>(scopes.peek());
        waits.add(w);
    }
    private void resumeWaits() {
        for (Wait w : new ArrayList<Wait>(waits)) {
            if (time < w.until) continue;
            waits.remove(w);
            int before = pushSnap(w.e.solTypes);                         // the resumed event must not leak its selection into other events
            for (Map.Entry<GameData.Type, List<GameData.Inst>> en : w.sol.entrySet()) {
                en.getKey().solAll = false; List<GameData.Inst> l = new ArrayList<GameData.Inst>(); for (GameData.Inst i : en.getValue()) if (!i.dead) l.add(i); en.getKey().sol = l;
            }
            boolean pushed = false; if (w.scope != null) { scopes.push(w.scope); pushed = true; }
            try { runActions(w.e, w.nextAct); } finally { if (pushed) scopes.pop(); popSnap(before); }
            clearDeathRow();
        }
    }

    // ------------------------------------------------------------------ objects
    public GameData.Inst create(GameData.Type t, String layerName, double x, double y) {
        if (t.isFamily) { if (t.members.isEmpty()) return null; t = t.members.get(lib.rng.nextInt(t.members.size())); }
        boolean onMap = layout != null && layout.name.equals("Map") && y > 0;
        if (onMap && isOutdoorNpcType(t.index)) {
            double[] safe = findSafeNpcSpawn(x, y);
            if (safe != null) { x = safe[0]; y = safe[1]; }
        }
        GameData.Inst main = allocInst(t, layerName, x, y);
        if (main == null) return null;
        main.ensureEffects();
        List<GameData.Inst> group = null;
        if (t.container != null) {
            group = new ArrayList<GameData.Inst>(t.container.size());
            group.add(main);
            for (GameData.Type o : t.container) if (o != t) {
                GameData.Inst p = allocInst(o, layerName, x, y);
                if (p != null) group.add(p);
            }
            for (int k = 0; k < group.size(); k++) group.get(k).partners = group;
        }
        // Set SOL for main, all container partners, and their families BEFORE firing OnCreated (exact c2runtime.js)
        selectCreated(main);
        if (group != null) {
            for (int k = 1; k < group.size(); k++) selectCreated(group.get(k));
            syncContainer(t);
            for (int fk = 0; fk < t.families.size(); fk++) {
                GameData.Type ft = t.families.get(fk);
                ft.solAll = false; ft.sol = new ArrayList<GameData.Inst>(Collections.singletonList(main));
            }
        }
        // Fire OnCreated only after the entire container is allocated and linked
        lib.fireCreated(main);
        if (group != null) {
            for (int k = 1; k < group.size(); k++) lib.fireCreated(group.get(k));
            selectCreated(main);
            syncContainer(t);
            for (int fk = 0; fk < t.families.size(); fk++) {
                GameData.Type ft = t.families.get(fk);
                ft.solAll = false; ft.sol = new ArrayList<GameData.Inst>(Collections.singletonList(main));
            }
        }
        // Enforce world prop separation: never allow trees to overlap cars, buildings, poles, or each other
        if (onMap && !main.dead) {
            int treeIdx = treeTypeIndex(t.index);
            if (treeIdx >= 0) {
                if (!relocateTreeToFreeSpot(main, TREE_TRUNK_OFF[treeIdx])) destroyTreeWithCollider(main);
            } else if (isCarOrBuildingType(t)) {
                resolveTreesNear(main.x, main.y, Math.max(240.0, Math.max(Math.abs(main.w), Math.abs(main.h)) + 120.0));
            }
        }
        return main;
    }
    private void selectCreated(GameData.Inst i) {
        GameData.Type t = i.type;
        t.solAll = false; t.sol = new ArrayList<GameData.Inst>(Collections.singletonList(i));
        for (int fk = 0; fk < t.families.size(); fk++) {
            GameData.Type ft = t.families.get(fk);
            ft.solAll = false; ft.sol = new ArrayList<GameData.Inst>(Collections.singletonList(i));
        }
    }
    private GameData.Inst allocInst(GameData.Type t, String layerName, double x, double y) {
        GameData.Inst tpl = defaults.get(t);
        GameData.Inst i = tpl != null ? tpl.copy() : new GameData.Inst();
        i.type = t; i.uid = nextUid++; i.x = x; i.y = y; i.dead = false; i.visible = tpl != null ? tpl.visible : true;     // created objects start with the template's "initially visible"
        if (tpl == null) { i.w = 32; i.h = 32; i.opacity = 1; i.hx = i.hy = 0.5; }
        GameData.Layer ly = null;
        for (GameData.Layer l : layout.layers) if (l.name.equalsIgnoreCase(layerName)) ly = l;
        if (ly == null) { int idx = (int) Values.num(layerName); ly = layout.layers.get(Math.max(0, Math.min(layout.layers.size() - 1, idx))); }
        i.layer = ly; ly.insts.add(i); addLive(i); if (t.isSolid) lib.markSolidGridDirty();
        uidMap.put(i.uid, i);
        lib.initCreated(i);
        return i;
    }
    private final Set<GameData.Inst> destroyingSet = Collections.newSetFromMap(new IdentityHashMap<GameData.Inst, Boolean>());
    public void destroy(GameData.Inst i) {
        if (i == null || i.dead || !destroyingSet.add(i)) return;
        try {
            if (i.type.plugin == GameData.P_SPRITE) fire(i.type.index, "Sprite.cnds.OnDestroyed", i);
        } finally {
            destroyingSet.remove(i);
        }
        i.dead = true;
        deathRow.add(i);
        deathRowSet.add(i);
        if (i.type.isSolid) lib.markSolidGridDirty();
        if (i.partners != null) {
            for (GameData.Inst p : new ArrayList<GameData.Inst>(i.partners)) {
                if (!p.dead && !destroyingSet.contains(p)) destroy(p);
            }
        }
        if (i.type.index == 391 && i.vars != null && i.vars.length > 1) {
            int warmUid = (int) Values.num(i.vars[1]);
            if (warmUid > 0) {
                GameData.Inst wz = uidMap.get(warmUid);
                if (wz != null && !wz.dead && !destroyingSet.contains(wz)) destroy(wz);
            }
        }
        if (i.type.families.contains(data.types.get(941)) && i.vars.length > 1) {
            int euid = (int) Values.num(i.vars[1]);
            if (euid > 0) {
                GameData.Inst eye = uidMap.get(euid);
                if (eye != null && !eye.dead && !destroyingSet.contains(eye)) {
                    int eti = eye.type.index;
                    if (eti == 247 || eti == 714 || eti == 270 || eti == 393 || eti == 713) destroy(eye);
                }
            }
        }
    }
    private void clearDeathRow() {
        if (deathRow.isEmpty()) return;
        for (GameData.Inst i : deathRow) { removeLive(i); uidMap.remove(i.uid); if (i.layer != null) i.layer.insts.remove(i); }
        deathRow.clear();
        deathRowSet.clear();
    }
    /** Adds an instance to its type and to every family of the type (family lists hold the instances of all members). */
    void addLive(GameData.Inst i) { i.type.live.add(i); for (int k = 0; k < i.type.families.size(); k++) i.type.families.get(k).live.add(i); }
    void removeLive(GameData.Inst i) {
        i.type.live.remove(i); if (!i.type.sol.isEmpty()) i.type.sol.remove(i);
        for (int k = 0; k < i.type.families.size(); k++) { GameData.Type f = i.type.families.get(k); f.live.remove(i); if (!f.sol.isEmpty()) f.sol.remove(i); }
        if (i.type.container != null) for (GameData.Type c : i.type.container) if (!c.sol.isEmpty()) c.sol.remove(i);
    }
    public GameData.Inst byUid(int uid) { GameData.Inst i = uidMap.get(uid); return i == null || i.dead ? null : i; }

    // ------------------------------------------------------------------ parameters + expressions
    Object[] evalParams(List<Param> ps, int owner) {
        int n = ps.size();
        if (n == 0) return EMPTY_ARGS;
        Object[] r = new Object[n];
        for (int i = 0; i < n; i++) r[i] = evalParam(ps.get(i));
        return r;
    }
    private Object evalParam(Param p) {
        switch (p.type) {
            case EventModel.P_NUMBER: case EventModel.P_STRING: case EventModel.P_ANY: case EventModel.P_LAYER: return eval(p.expr);
            case EventModel.P_VARIADIC: { Object[] r = new Object[p.sub.size()]; for (int i = 0; i < r.length; i++) r[i] = evalParam(p.sub.get(i)); return r; }
            default: return p.raw;
        }
    }
    public Object lookupVar(String name) {
        if (scopes.isEmpty()) return globals.get(name);
        for (Map<String, Object> s : scopes) if (s.containsKey(name)) return s.get(name);
        return globals.get(name);
    }
    public void setVar(String name, Object v) {
        if (scopes.isEmpty()) { globals.put(name, v); return; }
        for (Map<String, Object> s : scopes) if (s.containsKey(name)) { s.put(name, v); return; }
        globals.put(name, v);
    }

    public Object eval(Expr x) {
        switch (x.type) {
            case EventModel.X_INT: case EventModel.X_FLOAT: case EventModel.X_STRING: return x.value;
            case EventModel.X_NEG: return -Values.num(eval(x.a));
            case EventModel.X_COND: {
                Object cv = eval(x.a);
                boolean truthy = (cv instanceof String) ? !((String) cv).isEmpty() : Values.num(cv) != 0;
                return truthy ? eval(x.b) : eval(x.c);
            }
            case EventModel.X_EVENTVAR: { Object v = lookupVar(x.name); return v == null ? (Object) 0.0 : v; }
            case EventModel.X_SYSTEM: {
                int an = x.args.size();
                Object[] a = an == 0 ? EMPTY_ARGS : new Object[an];
                for (int i = 0; i < an; i++) a[i] = eval(x.args.get(i));
                return lib.sysExp(fn[x.func], a);
            }
            case EventModel.X_OBJECT: case EventModel.X_BEHAVIOR: case EventModel.X_INSTVAR: return objExp(x);
            default: {
                Object a = eval(x.a), b = eval(x.b);
                switch (x.type) {
                    case EventModel.X_ADD: return (a instanceof String || b instanceof String) ? (Object) (Values.str(a) + Values.str(b)) : (Object) (Values.num(a) + Values.num(b));
                    case EventModel.X_SUB: return Values.num(a) - Values.num(b);
                    case EventModel.X_MUL: return Values.num(a) * Values.num(b);
                    case EventModel.X_DIV: return Values.num(a) / Values.num(b);
                    case EventModel.X_MOD: return Values.num(a) % Values.num(b);
                    case EventModel.X_POW: return Math.pow(Values.num(a), Values.num(b));
                    case EventModel.X_AND: return (a instanceof String || b instanceof String) ? (Object) (Values.str(a) + Values.str(b)) : (Object) (Values.num(a) != 0 && Values.num(b) != 0 ? 1.0 : 0.0);
                    case EventModel.X_OR: return Values.num(a) != 0 || Values.num(b) != 0 ? 1.0 : 0.0;
                    case EventModel.X_EQ: return Values.cmp(a, 0, b) ? 1.0 : 0.0;
                    case EventModel.X_NE: return Values.cmp(a, 1, b) ? 1.0 : 0.0;
                    case EventModel.X_LT: return Values.cmp(a, 2, b) ? 1.0 : 0.0;
                    case EventModel.X_LE: return Values.cmp(a, 3, b) ? 1.0 : 0.0;
                    case EventModel.X_GT: return Values.cmp(a, 4, b) ? 1.0 : 0.0;
                    default: return Values.cmp(a, 5, b) ? 1.0 : 0.0;
                }
            }
        }
    }

    private Object objExp(Expr x) {
        GameData.Type t = data.types.get(x.objType);
        GameData.Inst in = null;
        if (x.instance != null) { int n = pickCount(t); if (n > 0) { int k = (int) Values.num(eval(x.instance)) % n; if (k < 0) k += n; in = pickAt(t, k); } }
        else if (x.objType == ownerType && solIndex > 0) { int n = pickCount(t); if (n > 0) in = pickAt(t, Math.min(solIndex, n - 1)); }
        else in = pickFirst(t);
        if (in == null && !deathRow.isEmpty()) {
            for (int k = 0; k < deathRow.size(); k++) {
                GameData.Inst di = deathRow.get(k);
                if (di.type == t || di.type.families.contains(t)) { in = di; break; }
            }
        }
        if (x.type == EventModel.X_INSTVAR) {
            int vi = x.varIndex; if (in != null && t.isFamily) { Integer off = in.type.famVarOff.get(t); if (off != null) vi += off; }
            if (in == null || vi >= in.vars.length) return x.returnsString ? (Object) "" : (Object) 0.0;
            return in.vars[vi];
        }
        int an = x.args.size();
        Object[] a = an == 0 ? EMPTY_ARGS : new Object[an];
        if (an > 0) {
            int so = ownerType, ss = solIndex;                  // argument expressions must not disturb the instance being read
            for (int i = 0; i < an; i++) a[i] = eval(x.args.get(i));
            ownerType = so; solIndex = ss;
        }
        Object r = lib.objExp(fn[x.func], t, in, a, x.name);
        return r == null ? (x.returnsString ? (Object) "" : (Object) 0.0) : r;
    }

    void note(String what) { Integer n = missing.get(what); missing.put(what, n == null ? 1 : n + 1); }
}
