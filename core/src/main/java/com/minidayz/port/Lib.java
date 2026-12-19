package com.minidayz.port;

import com.minidayz.port.EventModel.*;
import java.util.*;

/**
 * Implementation of Construct 2 conditions / actions / expressions, keyed by the original function names
 * ("system.acts.SetVar", "Sprite.cnds.CompareX", "Bullet.acts.SetSpeed", ...).
 * Functions not written yet are counted in Engine.missing (skipped; conditions are false).
 */
public final class Lib {
    private final Engine e;
    public Random rng = System.getProperty("minidayz.seed") != null ? new Random(Long.parseLong(System.getProperty("minidayz.seed"))) : new Random();   // the original uses Math.random(): a different world every game
    public final Map<String, String> storage = new HashMap<String, String>();     // LocalStorage (persisted by the host app)
    /** Local persistence provided by the host app (SharedPreferences on Android). Never networked. */
    public interface Persist { Map<String, String> all(); void put(String k, String v); void remove(String k); void clear(); }
    public Persist persist;
    public void usePersist(Persist p) {
        persist = p; storage.putAll(p.all());
        // defaults of this port: tutorial skipped, joystick enabled, and all characters (1..15) + weapons unlocked by default
        String[][] defs = {
            {"Tutorial_map_finished", "1"}, {"gamesav_tutorial", "1"}, {"CONTROLS", "STICK"},
            {"Characters_unlocks", "1"}, {"char_update_avalible", "0"}, {"wpn_update_avalible", "0"}
        };
        for (String[] d : defs) if (!storage.containsKey(d[0])) { storage.put(d[0], d[1]); p.put(d[0], d[1]); }
        String[] unlockKeys = {
            "char_4", "char_5", "char_6", "char_7", "char_8", "char_9", "char_10", "char_11", "char_12", "char_13", "char_14", "char_15",
            "mac10_unlock", "saiga12_unlock", "aug_unlock", "sv98_unlock", "vss_unlock"
        };
        for (String k : unlockKeys) if (!"1".equals(storage.get(k))) { storage.put(k, "1"); p.put(k, "1"); }
        e.showFps = "1".equals(storage.get("port_show_fps"));
    }
    void savePortPref(String k, String v) {
        storage.put(k, v);
        if (persist != null) persist.put(k, v);
    }
    public final Map<String, Integer> deferred = new TreeMap<String, Integer>();   // audio / cursor / etc.: accepted, no effect yet
    private final IdentityHashMap<Cnd, double[]> condState = new IdentityHashMap<Cnd, double[]>();
    static final int PL_AJAX = 1, PL_AUDIO = 3, PL_BROWSER = 4, PL_KEYBOARD = 6, PL_FUNCTION = 7, PL_LOCALSTORAGE = 9, PL_MOUSE = 10, PL_TOUCH = 11;
    private String pendingItem;
    // ---- data objects
    private static final class ArrS { int cx, cy, cz; Object[] d; int curX, curY, curZ;
        Object at(int x, int y, int z) { return x < 0 || y < 0 || z < 0 || x >= cx || y >= cy || z >= cz ? (Object) 0.0 : d[(x * cy + y) * cz + z]; }
        void set(int x, int y, int z, Object v) { if (x >= 0 && y >= 0 && z >= 0 && x < cx && y < cy && z < cz) d[(x * cy + y) * cz + z] = v; }
        void resize(int nx, int ny, int nz) { Object[] nd = new Object[Math.max(0, nx * ny * nz)]; Arrays.fill(nd, 0.0);
            for (int x = 0; x < Math.min(nx, cx); x++) for (int y = 0; y < Math.min(ny, cy); y++) for (int z = 0; z < Math.min(nz, cz); z++) nd[(x * ny + y) * nz + z] = d[(x * cy + y) * cz + z];
            cx = nx; cy = ny; cz = nz; d = nd; } }
    private final IdentityHashMap<GameData.Inst, ArrS> arrays = new IdentityHashMap<GameData.Inst, ArrS>();
    private final IdentityHashMap<GameData.Inst, Map<String, Object>> dicts = new IdentityHashMap<GameData.Inst, Map<String, Object>>();
    private final IdentityHashMap<GameData.Inst, List<String>> listItems = new IdentityHashMap<GameData.Inst, List<String>>();
    private final IdentityHashMap<GameData.Inst, Integer> listSel = new IdentityHashMap<GameData.Inst, Integer>();
    private ArrS arr(GameData.Inst in) {
        if (in == null) return null; ArrS a = arrays.get(in);
        if (a == null) { a = new ArrS(); a.cx = in.props != null && in.props.size() > 0 ? i(in.props.get(0)) : 1; a.cy = in.props != null && in.props.size() > 1 ? i(in.props.get(1)) : 1; a.cz = in.props != null && in.props.size() > 2 ? i(in.props.get(2)) : 1;
            a.d = new Object[a.cx * a.cy * a.cz]; Arrays.fill(a.d, 0.0); arrays.put(in, a); }
        return a;
    }
    private Map<String, Object> dict(GameData.Inst in) { Map<String, Object> m = dicts.get(in); if (m == null) { m = new HashMap<String, Object>(); dicts.put(in, m); } return m; }
    private Object cell(ArrS a, Object[] x, int from) { return a.at(x.length > from ? i(x[from]) : 0, x.length > from + 1 ? i(x[from + 1]) : 0, x.length > from + 2 ? i(x[from + 2]) : 0); }
    private String lastData = "";
    private final Map<String, String> ajaxData = new HashMap<String, String>();      // data of each finished local request, by tag
    private org.w3c.dom.Document xmlDoc;
    private final Deque<org.w3c.dom.Node> xmlStack = new ArrayDeque<org.w3c.dom.Node>();
    private final IdentityHashMap<GameData.Inst, Map<String, double[]>> timers = new IdentityHashMap<GameData.Inst, Map<String, double[]>>();
    /** Construct 2 per-type-behavior lists for LOS custom obstacles and Turret target types (shared across all instances of the type). */
    private final Map<String, List<GameData.Type>> losObstacles = new HashMap<String, List<GameData.Type>>();
    private final Map<String, List<GameData.Type>> turretTargets = new HashMap<String, List<GameData.Type>>();
    private final Map<Integer, double[]> zedSteer = new HashMap<Integer, double[]>();
    void onLayoutReset() { losObstacles.clear(); turretTargets.clear(); zedSteer.clear(); registeredCollisions.clear(); obstacleHitCd.clear(); markSolidGridDirty(); }
    void saveBehLists(java.io.DataOutputStream o) throws java.io.IOException {
        o.writeInt(losObstacles.size());
        for (Map.Entry<String, List<GameData.Type>> en : losObstacles.entrySet()) {
            o.writeUTF(en.getKey()); o.writeInt(en.getValue().size());
            for (GameData.Type t : en.getValue()) o.writeInt(t.index);
        }
        o.writeInt(turretTargets.size());
        for (Map.Entry<String, List<GameData.Type>> en : turretTargets.entrySet()) {
            o.writeUTF(en.getKey()); o.writeInt(en.getValue().size());
            for (GameData.Type t : en.getValue()) o.writeInt(t.index);
        }
    }
    void loadBehLists(java.io.DataInputStream in) throws java.io.IOException {
        losObstacles.clear();
        int nl = in.readInt();
        for (int k = 0; k < nl; k++) {
            String key = in.readUTF(); int sz = in.readInt();
            List<GameData.Type> l = new ArrayList<GameData.Type>(sz);
            for (int q = 0; q < sz; q++) l.add(e.data.types.get(in.readInt()));
            losObstacles.put(key, l);
        }
        turretTargets.clear();
        int nt = in.readInt();
        for (int k = 0; k < nt; k++) {
            String key = in.readUTF(); int sz = in.readInt();
            List<GameData.Type> l = new ArrayList<GameData.Type>(sz);
            for (int q = 0; q < sz; q++) l.add(e.data.types.get(in.readInt()));
            turretTargets.put(key, l);
        }
    }

    /** Port tweak: the whole GUI is drawn this much smaller than the original's own gui_scale. */
    static final double GUI_EXTRA = 0.98;
    /** Port tweak: interaction item sub-menu buttons and text are 30% larger for mobile readability. */
    static final double SUB_MENU_EXTRA = 1.30;
    private static boolean isSubMenuBox(GameData.Inst in) { return in != null && (in.type.index == 283 || in.type.index == 642); }
    private static boolean isSubMenuText(GameData.Inst in) { return in != null && (in.type.index == 284 || in.type.index == 643 || in.type.index == 783 || in.type.index == 784); }
    Lib(Engine e) { this.e = e; }
    /** Instance variable index of a condition / action; for family objects the family variables sit at an offset in the member. */
    private int vi(GameData.Inst in, Object idx) {
        int k = i(idx);
        if (in != null && e.ownerType >= 0) { GameData.Type o = e.data.types.get(e.ownerType); if (o.isFamily) { Integer off = in.type.famVarOff.get(o); if (off != null) k += off; } }
        return k;
    }

    public static boolean isSingleton(int plugin) {
        return plugin == PL_AJAX || plugin == PL_AUDIO || plugin == PL_BROWSER || plugin == PL_KEYBOARD || plugin == PL_FUNCTION
                || plugin == PL_LOCALSTORAGE || plugin == PL_MOUSE || plugin == PL_TOUCH;
    }
    public static boolean actsWithoutInstance(String fn) { return false; }
    public boolean picksItself(String fn) { return false; }

    // ---- collisions: oriented boxes (SAT); "on collision" = overlapping now (or registered during behavior movement) but not on the previous tick
    private Set<Long> prevPairs = new HashSet<Long>(), curPairs = new HashSet<Long>();
    private final Set<Long> registeredCollisions = new HashSet<Long>();
    private final Map<Long, Double> obstacleHitCd = new HashMap<Long, Double>();
    private void registerCollision(GameData.Inst a, GameData.Inst b) {
        if (a == null || b == null || a == b) return;
        registeredCollisions.add(((long) a.uid << 32) | (b.uid & 0xffffffffL));
        registeredCollisions.add(((long) b.uid << 32) | (a.uid & 0xffffffffL));
    }
    boolean arrContains(GameData.Inst in, double val) {
        ArrS ar = arr(in);
        if (ar == null) return false;
        for (Object o : ar.d) if (Values.cmp(o, 0, val)) return true;
        return false;
    }
    void endTick() { Set<Long> t = prevPairs; prevPairs = curPairs; curPairs = t; curPairs.clear(); registeredCollisions.clear(); timerTick2(); }

    public boolean isPicker(String fn) {
        return fn.equals("Sprite.cnds.OnCollision") || fn.equals("Sprite.cnds.IsOverlapping") || fn.equals("Sprite.cnds.PickDistance") || fn.equals("LOS.cnds.HasLOSToObject");
    }

    public boolean pickCnd(String fn, GameData.Type t, List<GameData.Inst> pool, Object[] a, Cnd c) {
        int pn = pool.size();
        if (pn == 0) {
            t.solAll = false; t.sol = Engine.EMPTY_SOL; if (t.container != null) e.syncContainer(t);
            return false;
        }
        List<GameData.Inst> kept = null;
        switch (fn) {
            case "Sprite.cnds.PickDistance": {
                boolean far = i(a[0]) == 1; double px = n(a[1]), py = n(a[2]); GameData.Inst best = null; double bd = far ? -1 : Double.MAX_VALUE;
                for (int k = 0; k < pn; k++) { GameData.Inst x = pool.get(k); if (x.dead) continue; double d = Math.hypot(x.x - px, x.y - py); if (far ? d > bd : d < bd) { bd = d; best = x; } }
                if (c.inverted) {
                    for (int k = 0; k < pn; k++) { GameData.Inst x = pool.get(k); if (!x.dead && x != best) { if (kept == null) kept = new ArrayList<GameData.Inst>(pn); kept.add(x); } }
                } else if (best != null) {
                    kept = new ArrayList<GameData.Inst>(1); kept.add(best);
                }
                t.solAll = false; t.sol = kept != null ? kept : Engine.EMPTY_SOL; if (t.container != null) e.syncContainer(t); return kept != null; }
            case "LOS.cnds.HasLOSToObject": {
                GameData.Type ot = e.data.types.get(i(a[0])); List<GameData.Inst> others = null;
                List<GameData.Inst> cand = ot.solAll ? ot.live : ot.sol;
                int on = cand.size();
                boolean onMap = e.layout != null && e.layout.name.equals("Map");
                for (int k = 0; k < pn; k++) {
                    GameData.Inst x = pool.get(k);
                    if (x.dead) continue;
                    double[] p = x.beh.get(c.behavior); if (p == null || p.length < 3) continue;
                    int obsMode = (int) p[0];
                    double range = p[1], rangeSq = range * range, halfCone = Math.toRadians(p[2]) * 0.5 + 1e-6;
                    List<GameData.Type> customObs = obsMode == 1 ? losObstacles.get(x.type.index + "|" + c.behavior) : null;
                    double[] fmem = e.isZombieEye(x.type.index) ? zedSteer.get(x.uid) : null;
                    boolean flanking = fmem != null && e.time < fmem[1];
                    boolean seen = false;
                    for (int oi = 0; oi < on; oi++) {
                        GameData.Inst o = cand.get(oi);
                        if (o == x || o.dead || (onMap && (o.y < -400 || x.y < -400))) continue;
                        double dx = o.x - x.x, dy = o.y - x.y;
                        if (dx * dx + dy * dy > rangeSq) continue;
                        if (p[2] < 360.0 && !flanking) {
                            double ang = Math.atan2(dy, dx);
                            double diff = Math.abs(Math.atan2(Math.sin(ang - x.angle), Math.cos(ang - x.angle)));
                            if (diff > halfCone) continue;
                        }
                        if (!hasClearRay(x.x, x.y, o.x, o.y, x, o, obsMode, customObs)) continue;
                        seen = true;
                        if (!c.inverted) { if (others == null) others = new ArrayList<GameData.Inst>(4); if (!others.contains(o)) others.add(o); }
                    }
                    if (seen != c.inverted) { if (kept == null) kept = new ArrayList<GameData.Inst>(4); kept.add(x); }
                }
                t.solAll = false; t.sol = kept != null ? kept : Engine.EMPTY_SOL; if (t.container != null) e.syncContainer(t);
                if (!c.inverted) { ot.solAll = false; ot.sol = others != null ? others : Engine.EMPTY_SOL; if (ot.container != null) e.syncContainer(ot); }
                return kept != null; }
            default: {                                                     // OnCollision / IsOverlapping
                GameData.Type ot = e.data.types.get(i(a[0])); boolean onlyNew = fn.endsWith("OnCollision"); List<GameData.Inst> others = null;
                List<GameData.Inst> cand = ot.solAll ? ot.live : ot.sol;
                int on = cand.size();
                if (on == 0 && !c.inverted) {
                    t.solAll = false; t.sol = Engine.EMPTY_SOL; if (t.container != null) e.syncContainer(t);
                    ot.solAll = false; ot.sol = Engine.EMPTY_SOL; if (ot.container != null) e.syncContainer(ot);
                    return false;
                }
                for (int k = 0; k < pn; k++) { GameData.Inst x = pool.get(k); if (x.dead) continue; boolean hit = false;
                    if (x.collisionsEnabled || onlyNew) {
                        for (int oi = 0; oi < on; oi++) { GameData.Inst o = cand.get(oi); if (o == x || o.dead) continue;
                            boolean ov = overlaps(x, o);
                            long key = ((long) x.uid << 32) | (o.uid & 0xffffffffL);
                            if (!ov && !(onlyNew && !registeredCollisions.isEmpty() && registeredCollisions.contains(key))) continue;
                            curPairs.add(key);
                            if (onlyNew && prevPairs.contains(key)) continue;
                            hit = true; if (!c.inverted) { if (others == null) others = new ArrayList<GameData.Inst>(4); if (!others.contains(o)) others.add(o); } }
                    }
                    if (hit != c.inverted) { if (kept == null) kept = new ArrayList<GameData.Inst>(4); kept.add(x); } }
                t.solAll = false; t.sol = kept != null ? kept : Engine.EMPTY_SOL; if (t.container != null) e.syncContainer(t);
                if (!c.inverted) { ot.solAll = false; ot.sol = others != null ? others : Engine.EMPTY_SOL; if (ot.container != null) e.syncContainer(ot); }
                return kept != null; }
        }
    }

    private static double n(Object o) { return Values.num(o); }
    private static String s(Object o) { return Values.str(o); }
    private static int i(Object o) { return (int) Values.num(o); }
    private void defer(String fn) { Integer c = deferred.get(fn); deferred.put(fn, c == null ? 1 : c + 1); }

    // =================================================================== save / load of plugin data kept outside the instances
    void saveExtra(java.io.DataOutputStream o, GameData.Inst i) throws java.io.IOException {
        ArrS a = arrays.get(i); o.writeBoolean(a != null);
        if (a != null) { o.writeInt(a.cx); o.writeInt(a.cy); o.writeInt(a.cz); o.writeInt(a.curX); o.writeInt(a.curY); o.writeInt(a.curZ); for (Object v : a.d) Engine.putVal(o, v); }
        Map<String, Object> d = dicts.get(i); o.writeBoolean(d != null);
        if (d != null) { o.writeInt(d.size()); for (Map.Entry<String, Object> en : d.entrySet()) { o.writeUTF(en.getKey()); Engine.putVal(o, en.getValue()); } }
        List<String> li = listItems.get(i); o.writeBoolean(li != null);
        if (li != null) { o.writeInt(li.size()); for (String s : li) o.writeUTF(s); }
        Integer sel = listSel.get(i); o.writeInt(sel == null ? Integer.MIN_VALUE : sel);
        Map<String, double[]> tm = timers.get(i); o.writeBoolean(tm != null);
        if (tm != null) { o.writeInt(tm.size()); for (Map.Entry<String, double[]> en : tm.entrySet()) { o.writeUTF(en.getKey()); o.writeInt(en.getValue().length); for (double v : en.getValue()) o.writeDouble(v); } }
    }
    void loadExtra(java.io.DataInputStream in, GameData.Inst i) throws java.io.IOException {
        if (in.readBoolean()) { ArrS a = new ArrS(); a.cx = in.readInt(); a.cy = in.readInt(); a.cz = in.readInt(); a.curX = in.readInt(); a.curY = in.readInt(); a.curZ = in.readInt();
            a.d = new Object[a.cx * a.cy * a.cz]; for (int k = 0; k < a.d.length; k++) a.d[k] = Engine.getVal(in); arrays.put(i, a); }
        if (in.readBoolean()) { Map<String, Object> d = new HashMap<String, Object>(); int n = in.readInt(); for (int k = 0; k < n; k++) { String key = in.readUTF(); d.put(key, Engine.getVal(in)); } dicts.put(i, d); }
        if (in.readBoolean()) { List<String> li = new ArrayList<String>(); int n = in.readInt(); for (int k = 0; k < n; k++) li.add(in.readUTF()); listItems.put(i, li); }
        int sel = in.readInt(); if (sel != Integer.MIN_VALUE) listSel.put(i, sel);
        if (in.readBoolean()) { Map<String, double[]> tm = new HashMap<String, double[]>(); int n = in.readInt(); for (int k = 0; k < n; k++) { String key = in.readUTF(); double[] v = new double[in.readInt()]; for (int q = 0; q < v.length; q++) v[q] = in.readDouble(); tm.put(key, v); } timers.put(i, tm); }
    }
    /** Timers store absolute due times; the saved game clock is restored with the state, so nothing has to be shifted. */
    void fixTimers(double time) { }
    public String arrDump(GameData.Inst i) { ArrS a = arrays.get(i); if (a == null) return "none"; StringBuilder sb = new StringBuilder(a.cx + "x" + a.cy + "x" + a.cz + "\n"); for (int y = 0; y < a.cy; y++) { for (int x = 0; x < a.cx; x++) sb.append(String.format("%3d", (int) Values.num(a.d[(0 * a.cy + y) * a.cx + x]))); sb.append('\n'); } return sb.toString(); }
    public void arrReset(GameData.Inst i, int x, int y, int z) { ArrS a = arr(i); a.cx = x; a.cy = y; a.cz = z; a.d = new Object[x * y * z]; Arrays.fill(a.d, 0.0); }
    void resetState() { arrays.clear(); dicts.clear(); listItems.clear(); listSel.clear(); timers.clear(); condState.clear(); obstacleHitCd.clear(); prevPairs.clear(); curPairs.clear(); registeredCollisions.clear(); zedSteer.clear(); }

    // =================================================================== conditions
    /** Fast paths of the most frequent object conditions (ids chosen by Engine.objCnd). */
    boolean cndHot(int hot, GameData.Inst in, Object[] a, boolean trig) {
        switch (hot) {
            case 4: { ArrS ar = arr(in); return ar != null && Values.cmp(ar.at(i(a[0]), i(a[1]), 0), i(a[2]), a[3]); }
            case 5: return trig && e.trigPayload != null && e.trigPayload.length > 0 && s(e.trigPayload[0]).equalsIgnoreCase(s(a[0]));
            case 7: { int k = vi(in, a[0]); return in != null && k < in.vars.length && n(in.vars[k]) != 0; }
            case 8: { if (in == null) return false; double rad = Math.toRadians(n(a[1])); double d = Math.abs(Math.atan2(Math.sin(in.angle - rad), Math.cos(in.angle - rad))); return d <= Math.toRadians(n(a[0])) + 1e-6; }
            default: { int k = vi(in, a[0]); return in != null && k < in.vars.length && Values.cmp(in.vars[k], i(a[1]), a[2]); }
        }
    }
    boolean hasActiveTimers() { return !timers.isEmpty(); }
    boolean timerFiredKey(GameData.Inst in, String key) {
        if (in == null || timers.isEmpty()) return false;
        Map<String, double[]> m = timers.get(in); if (m == null) return false;
        double[] t = m.get(key);
        return t != null && t[0] >= t[2];
    }
    public boolean cnd(String fn, GameData.Inst in, Object[] a, Cnd c, boolean trig) {
        switch (fn) {
            // ---- system
            case "system.cnds.OnLayoutStart": case "system.cnds.OnLoadFinished": case "system.cnds.EveryTick": case "system.cnds.OnSaveComplete": case "system.cnds.OnSaveFailed": case "system.cnds.OnLoadComplete": case "system.cnds.OnLoadFailed": return true;
            case "system.cnds.Else": return !e.elseRan;
            case "system.cnds.Compare": return Values.cmp(a[0], i(a[1]), a[2]);
            case "system.cnds.CompareVar": {
                String varName = s(a[0]);
                Object curVal = e.lookupVar(varName);
                // When night darkness (t231 opacity) is below 50% (early dusk / dawn), enemy AI sees with full daytime vision
                if ("Day_mode".equals(varName) && Values.num(curVal) == 0.0 && isAiVisionDayModeCond(c.sid) && !e.isDarkEnoughForStealth()) {
                    curVal = 1.0;
                }
                return Values.cmp(curVal, i(a[1]), a[2]);
            }
            case "system.cnds.CompareBetween": return n(a[0]) >= n(a[1]) && n(a[0]) <= n(a[2]);
            case "system.cnds.PickAll": {
                GameData.Type pt = e.data.types.get(i(a[0]));
                pt.solAll = true; pt.sol = Engine.EMPTY_SOL;
                if (pt.container != null) e.syncContainer(pt);
                return liveCount(pt) > 0; }
            case "system.cnds.Every": {
                double[] st = condState.get(c); if (st == null) { st = new double[]{e.time + n(a[0])}; condState.put(c, st); }
                if (e.time >= st[0]) { st[0] = e.time + n(a[0]); return true; } return false; }
            case "system.cnds.TriggerOnce": {
                double[] st = condState.get(c); if (st == null) { st = new double[]{-10}; condState.put(c, st); }
                boolean first = st[0] < e.tickCount - 1; st[0] = e.tickCount; return first; }
            case "Tilemap.cnds.CompareTileAt": { int t = Tilemap.get(in, n(a[0]), n(a[1])); if (t != -1) t &= Tilemap.ID_MASK; return Values.cmp((double) t, i(a[2]), a[3]); }
            case "Tilemap.cnds.CompareTileStateAt": { int t = Tilemap.get(in, n(a[0]), n(a[1])); return (t == -1 ? 0 : (t & Tilemap.FLAGS_MASK)) == Tilemap.flags(i(a[2])); }
            case "system.cnds.IsGroupActive": return e.isGroupActive(s(a[0]));
            // ---- function plugin
            case "Function.cnds.OnFunction": return trig && e.trigPayload != null && e.trigPayload.length > 0 && s(e.trigPayload[0]).equalsIgnoreCase(s(a[0]));
            case "Function.cnds.CompareParam": { Object[] args = e.currentCallArgs(); int k = (int) Math.floor(n(a[0])); if (args == null || k < 0 || k >= args.length) return false; return Values.cmp(args[k], i(a[1]), a[2]); }
            // ---- local storage
            case "LocalStorage.cnds.OnItemGet": return trig && e.trigPayload != null && s(e.trigPayload[0]).equals(s(a[0]));
            case "LocalStorage.cnds.OnCleared": return trig;
            case "LocalStorage.cnds.OnItemSet": case "LocalStorage.cnds.OnItemExists": case "LocalStorage.cnds.OnItemMissing":
                return trig && e.trigPayload != null && s(e.trigPayload[0]).equals(s(a[0]));
            case "LocalStorage.cnds.CompareValue": { String v = pendingItem == null ? "" : pendingItem; return Values.cmp(v, i(a[0]), a[1]); }
            case "Browser.cnds.OnPageVisible": case "Browser.cnds.OnPageHidden": case "Browser.cnds.OnBackButton": return trig;
            case "Keyboard.cnds.OnKey": return false;
            case "Touch.cnds.OnTouchObject": case "Touch.cnds.OnTapGestureObject": case "Touch.cnds.OnDoubleTapGestureObject": {
                if (!trig || e.lastTouch == null) return false;
                GameData.Type ot = e.data.types.get(i(a[0])); List<GameData.Inst> hit = e.hits(ot, e.lastTouch.x, e.lastTouch.y);
                if (hit.isEmpty()) return false;
                if (fn.endsWith("OnTapGestureObject") && e.trace.size() < 400) e.trace.add("TAP on " + ot.name + " (" + hit.size() + " hit, layer " + hit.get(0).layer.name + ")");
                ot.solAll = false; ot.sol = hit; return true; }
            case "Touch.cnds.IsTouchingObject": {
                GameData.Type ot = e.data.types.get(i(a[0])); List<GameData.Inst> hit = new ArrayList<GameData.Inst>();
                for (Engine.TouchPt tp : e.touches) for (GameData.Inst x : e.hits(ot, tp.x, tp.y)) if (!hit.contains(x)) hit.add(x);
                if (hit.isEmpty()) return false; ot.solAll = false; ot.sol = hit; return true; }
            case "Touch.cnds.OnTapGesture": case "Touch.cnds.OnNthTouchEnd": return trig && (!fn.endsWith("OnNthTouchEnd") || (e.trigPayload != null && e.trigPayload.length > 1 && n(e.trigPayload[1]) == n(a[0])));
            case "Mouse.cnds.IsOverObject": {                                           // touch screens report the finger as the pointer
                GameData.Type ot = e.data.types.get(i(a[0])); List<GameData.Inst> hit = new ArrayList<GameData.Inst>();
                for (Engine.TouchPt tp : e.touches) for (GameData.Inst x : e.hits(ot, tp.x, tp.y)) if (!hit.contains(x)) hit.add(x);
                if (hit.isEmpty()) return false; ot.solAll = false; ot.sol = hit; return true; }
            case "Mouse.cnds.OnAnyClick": return trig;
            case "Mouse.cnds.OnObjectClicked": {
                if (!trig || e.trigPayload == null || e.trigPayload.length < 2) return false;
                if (i(a[0]) != i(e.trigPayload[0]) || i(a[1]) != i(e.trigPayload[1])) return false;
                GameData.Type ot = e.data.types.get(i(a[2]));
                List<GameData.Inst> hit = e.hits(ot, e.mouseX, e.mouseY);
                if (hit.isEmpty()) return false;
                ot.solAll = false; ot.sol = hit; return true; }
            case "Touch.cnds.IsInTouch": return !e.touches.isEmpty();
            case "EightDir.cnds.IsMoving": { double[] st = eightDir(in, c.behavior); return st != null && (Math.abs(st[7]) > 1 || Math.abs(st[8]) > 1); }
            case "DragnDrop.cnds.IsDragging": { double[] st = in == null ? null : drag(in, c.behavior); return st != null && st[2] != 0; }
            case "DragnDrop.cnds.OnDragStart": case "DragnDrop.cnds.OnDrop": return trig;
            case "Arr.cnds.CompareX": { ArrS ar = arr(in); return ar != null && Values.cmp(ar.at(i(a[0]), 0, 0), i(a[1]), a[2]); }
            case "Arr.cnds.CompareXY": { ArrS ar = arr(in); return ar != null && Values.cmp(ar.at(i(a[0]), i(a[1]), 0), i(a[2]), a[3]); }
            case "Arr.cnds.CompareCurrent": { ArrS ar = arr(in); return ar != null && Values.cmp(ar.at(ar.curX, ar.curY, ar.curZ), i(a[0]), a[1]); }
            case "Arr.cnds.CompareSize": { ArrS ar = arr(in); if (ar == null) return false; int ax = i(a[0]); return Values.cmp((double) (ax == 0 ? ar.cx : ax == 1 ? ar.cy : ar.cz), i(a[1]), a[2]); }
            case "Arr.cnds.Contains": { ArrS ar = arr(in); if (ar == null) return false; for (Object o : ar.d) if (Values.cmp(o, 0, a[0])) return true; return false; }
            case "Arr.cnds.PickByUID": return in != null && in.uid == i(a[0]);
            case "Dictionary.cnds.HasKey": return in != null && dict(in).containsKey(s(a[0]));
            case "List.cnds.CompareSelection": { Integer sel = listSel.get(in); return Values.cmp((double) (sel == null ? -1 : sel), i(a[0]), a[1]); }
            case "List.cnds.OnSelectionChanged": return trig;
            case "TextBox.cnds.CompareText": { if (in == null) return false; String t = in.text == null ? "" : in.text; return i(a[1]) == 0 ? t.equalsIgnoreCase(s(a[0])) : t.equals(s(a[0])); }
            case "Sprite.cnds.AngleWithin": { if (in == null) return false; double d = Math.abs(Math.atan2(Math.sin(in.angle - Math.toRadians(n(a[1]))), Math.cos(in.angle - Math.toRadians(n(a[1]))))); return d <= Math.toRadians(n(a[0])) + 1e-6; }
            case "Sprite.cnds.IsAnimPlaying": return in != null && !in.animStopped && s(a[0]).equalsIgnoreCase(in.anim == null ? "" : in.anim);
            case "Sprite.cnds.OnAnimFinished": return trig && e.trigPayload != null && e.trigPayload.length > 0 && s(e.trigPayload[0]).equalsIgnoreCase(s(a[0]));
            case "Sprite.cnds.OnDestroyed": return trig;
            case "Sprite.cnds.CompareOpacity": return in != null && Values.cmp(in.opacity * 100, i(a[0]), a[1]);
            case "Sprite.cnds.IsOnLayer": return in != null && in.layer != null && in.layer.name.equalsIgnoreCase(s(a[0]));
            case "Sprite.cnds.IsOnScreen": case "TiledBg.cnds.IsOnScreen": case "NinePatch.cnds.IsOnScreen": {
                if (in == null || in.layer == null) return false;
                double[] tl = e.screenToLayer(in.layer, 0, 0), br = e.screenToLayer(in.layer, e.viewW, e.viewH);
                double r = Math.hypot(in.w, in.h) / 2;
                return in.x + r >= tl[0] && in.x - r <= br[0] && in.y + r >= tl[1] && in.y - r <= br[1]; }
            case "Sprite.cnds.IsOutsideLayout": return in != null && (in.x < 0 || in.y < 0 || in.x > e.layout.w || in.y > e.layout.h);
            case "Sprite.cnds.IsBetweenAngles": { if (in == null) return false; double ang = ((Math.toDegrees(in.angle) % 360) + 360) % 360, a1 = ((n(a[0]) % 360) + 360) % 360, a2 = ((n(a[1]) % 360) + 360) % 360;
                return a1 <= a2 ? ang >= a1 && ang <= a2 : ang >= a1 || ang <= a2; }
            case "Sprite.cnds.IsBoolInstanceVarSet": case "Particles.cnds.IsBoolInstanceVarSet": case "Tilemap.cnds.IsBoolInstanceVarSet": case "Arr.cnds.IsBoolInstanceVarSet": case "Dictionary.cnds.IsBoolInstanceVarSet": case "TextBox.cnds.IsBoolInstanceVarSet": case "Browser.cnds.IsBoolInstanceVarSet": case "Text.cnds.IsBoolInstanceVarSet": case "NinePatch.cnds.IsBoolInstanceVarSet": case "TiledBg.cnds.IsBoolInstanceVarSet": { int k = vi(in, a[0]); return in != null && k < in.vars.length && n(in.vars[k]) != 0; }
            case "system.cnds.PickByComparison": {
                GameData.Type t = e.data.types.get(i(a[0])); List<GameData.Inst> kept = new ArrayList<GameData.Inst>();
                for (GameData.Inst x : e.picked(t)) { t.solAll = false; t.sol = new ArrayList<GameData.Inst>(Collections.singletonList(x)); if (t.container != null) e.syncContainer(t); e.ownerType = t.index; e.solIndex = 0;
                    if (Values.cmp(e.eval(c.params.get(1).expr), i(a[2]), a[3])) kept.add(x); }
                t.solAll = false; t.sol = kept; if (t.container != null) e.syncContainer(t); return !kept.isEmpty(); }
            case "AJAX.cnds.OnComplete": case "AJAX.cnds.OnError": {
                boolean m = trig && e.trigPayload != null && s(e.trigPayload[0]).equals(s(a[0]));
                if (m && fn.endsWith("OnComplete")) { String d = ajaxData.get(s(a[0])); lastData = d == null ? "" : d; }
                return m; }
            case "Car.cnds.CompareSpeed": { double[] st = car(in, c.behavior); return st != null && Values.cmp(st[C_S], i(a[0]), a[1]); }
            case "Car.cnds.IsMoving": { double[] st = car(in, c.behavior); return st != null && st[C_S] != 0; }
            case "Audio.cnds.IsTagPlaying": return audioIsTagPlaying(s(a[0]));
            case "Audio.cnds.OnEnded": return trig && e.trigPayload != null && e.trigPayload.length > 0 && s(e.trigPayload[0]).equalsIgnoreCase(s(a[0]));
            case "Timer.cnds.OnTimer": return timerFired(in, c.behavior, s(a[0]));
            case "TextBox.cnds.IsOnScreen": return false;                       // HTML text boxes arrive with the input phase
            case "Sprite.cnds.CompareWidth": case "NinePatch.cnds.CompareWidth": return in != null && Values.cmp(in.w, i(a[0]), a[1]);
            case "Sprite.cnds.CompareHeight": case "NinePatch.cnds.CompareHeight": return in != null && Values.cmp(in.h, i(a[0]), a[1]);
            // ---- world objects (Sprite / Text / TiledBg / NinePatch / ...)
            case "Sprite.cnds.CompareInstanceVar": case "Text.cnds.CompareInstanceVar": case "NinePatch.cnds.CompareInstanceVar": case "TiledBg.cnds.CompareInstanceVar": case "Particles.cnds.CompareInstanceVar": case "Tilemap.cnds.CompareInstanceVar": case "Arr.cnds.CompareInstanceVar": case "Dictionary.cnds.CompareInstanceVar": case "TextBox.cnds.CompareInstanceVar": case "Browser.cnds.CompareInstanceVar":
                { int k = vi(in, a[0]); return in != null && k < in.vars.length && Values.cmp(in.vars[k], i(a[1]), a[2]); }
            case "Sprite.cnds.CompareX": case "NinePatch.cnds.CompareX": return in != null && Values.cmp(in.x, i(a[0]), a[1]);
            case "Sprite.cnds.CompareY": case "NinePatch.cnds.CompareY": return in != null && Values.cmp(in.y, i(a[0]), a[1]);
            case "Particles.cnds.IsSpraying": { GameData.ParticleSystem ps = particles(in); return ps != null && ps.spraying; }
            case "Sprite.cnds.IsVisible": case "Particles.cnds.IsVisible": return in != null && in.visible;
            case "Sprite.cnds.CompareFrame": return in != null && Values.cmp((double) in.frame, i(a[0]), a[1]);
            case "Sprite.cnds.PickByUID": case "Tilemap.cnds.PickByUID": return in != null && in.uid == i(a[0]);
            case "Sprite.cnds.OnCreated": return trig;
            case "Text.cnds.CompareText": { if (in == null) return false; String t = in.text == null ? "" : in.text; return i(a[1]) == 0 ? t.equalsIgnoreCase(s(a[0])) : t.equals(s(a[0])); }
            // ---- behaviours
            case "Fade.cnds.OnFadeOutEnd": case "Fade.cnds.OnFadeInEnd": case "Fade.cnds.OnWaitEnd": return trig;
            case "Pin.cnds.IsPinned": { double[] st = in == null ? null : in.beh.get(c.behavior); return st != null && st.length >= 5; }
            case "Bullet.cnds.CompareTravelled": { double[] st = bullet(in, c.behavior); return st != null && Values.cmp(st[7], i(a[0]), a[1]); }
            case "Bullet.cnds.CompareSpeed": { double[] st = bullet(in, c.behavior); return st != null && Values.cmp(st[0], i(a[0]), a[1]); }
            case "Turret.cnds.HasTarget": {
                double[] st = turretState(in, c.behavior);
                if (st == null || st[8] == 0 || st[9] < 0) return false;
                GameData.Inst tg = e.byUid((int) st[9]);
                return tg != null && !tg.dead; }
            case "Turret.cnds.OnTargetAcquired": case "Turret.cnds.OnShoot": return trig;
            case "Flash.cnds.IsFlashing": { double[] st = flashState(in, c.behavior); return st != null && st[4] > 0; }
            case "Flash.cnds.OnFlashEnded": return trig;
            case "Sin.cnds.IsActive": { double[] st = sinState(in, c.behavior); return st != null && st[0] != 0; }
            case "Sin.cnds.CompareMovement": { double[] st = sinState(in, c.behavior); return st != null && (int) st[1] == i(a[0]); }
            case "Sin.cnds.ComparePeriod": { double[] st = sinState(in, c.behavior); return st != null && Values.cmp(st[3], i(a[0]), a[1]); }
            case "Sin.cnds.CompareMagnitude": { double[] st = sinState(in, c.behavior); return st != null && Values.cmp(st[1] == 5 ? Math.toDegrees(st[4]) : st[4], i(a[0]), a[1]); }
            case "Sin.cnds.CompareWave": { double[] st = sinState(in, c.behavior); return st != null && (int) st[2] == i(a[0]); }
            default: e.note("cnd " + fn); return false;
        }
    }

    /** Condition SIDs of enemy (zombie & bandit/NPC) Day_mode detection branches in Game_events 270 (excludes muzzle flashes & flare lighting). */
    static boolean isAiVisionDayModeCond(long sid) {
        return sid == 5457952633185995L || sid == 3608828782645232L
            || sid == 9829635557654864L || sid == 8245876738616621L
            || sid == 609359769525518L  || sid == 710076542660786L
            || sid == 101951273764665L  || sid == 208454617987446L
            || sid == 723198782787352L  || sid == 456307982937882L
            || sid == 448683424215779L  || sid == 726961623272221L
            || sid == 298387525679328L  || sid == 483425769411872L
            || sid == 707422820435814L  || sid == 260321140475520L
            || sid == 401112048223504L  || sid == 640397084809576L
            || sid == 978795335275950L  || sid == 459754690521214L
            || sid == 528657599597201L  || sid == 628983688570585L
            || sid == 347015932063481L  || sid == 637624751055657L
            || sid == 283522792414484L  || sid == 565823890367407L
            || sid == 1165087749727576L || sid == 2734190606479071L;
    }

    // =================================================================== actions
    /** @return true when the event must be suspended (Wait). */
    public boolean act(String fn, GameData.Inst in, Object[] a, Act act, Event ev) {
        switch (fn) {
            // ---- system
            case "system.acts.SetVar": e.setVar(s(a[0]), a[1] instanceof String || e.lookupVar(s(a[0])) instanceof String ? (Object) s(a[1]) : (Object) n(a[1])); return false;
            case "system.acts.AddVar": { Object cur = e.lookupVar(s(a[0])); e.setVar(s(a[0]), cur instanceof String ? (Object) (s(cur) + s(a[1])) : (Object) (n(cur) + n(a[1]))); return false; }
            case "system.acts.SubVar": e.setVar(s(a[0]), n(e.lookupVar(s(a[0]))) - n(a[1])); return false;
            case "system.acts.CreateObject": e.create(e.data.types.get(i(a[0])), s(a[1]), n(a[2]), n(a[3])); return false;
            case "system.acts.SaveState": e.pendingSave = s(a[0]); return false;
            case "system.acts.LoadState": e.pendingLoad = s(a[0]); return false;
            case "system.acts.SetTimescale": e.timeScale = Math.max(0, n(a[0])); return false;
            case "system.acts.GoToLayout": e.pendingLayout = a[0] instanceof String ? (String) a[0] : e.data.layouts.get(i(a[0])).name; return false;
            case "system.acts.RestartLayout": if (e.layout != null && e.pendingLayout == null) e.pendingLayout = e.layout.name; return false;
            case "system.acts.Wait": {
                double dur = n(a[0]);
                // Eliminate the two redundant 0.1s Map/Notebook Pad open waits (keep 1-tick yield so sibling Pad_on==1 doesn't fire same tick)
                if (act.sid == 6031546515512231L || act.sid == 3591247047368055L) dur = 0.0;
                e.addWait(dur, ev, e.curActIndex + 1); return true; }
            case "system.acts.SetGroupActive": e.setGroup(s(a[0]), i(a[1])); return false;
            case "system.acts.SetLayerVisible": for (GameData.Layer l : e.layout.layers) if (l.name.equalsIgnoreCase(s(a[0]))) l.visible = i(a[1]) != 0; return false;
            case "system.acts.SetLayerScale": {
                if (e.layout != null && e.layout.name.equals("Map") && Values.num(e.globals.get("saveandexit")) == 1) return false;
                String nm = s(a[0]); double v = n(a[1]);
                for (GameData.Layer l : e.layout.layers) if (l.name.equalsIgnoreCase(nm)) l.scale = v > 0 ? v * GUI_EXTRA : 1;
                return false;
            }
            // ---- function plugin
            case "Function.acts.CallFunction": {
                if (e.fnCalls != null) { Integer fc = e.fnCalls.get(s(a[0])); e.fnCalls.put(s(a[0]), fc == null ? 1 : fc + 1); }
                Object[] args = a.length > 1 && a[1] instanceof Object[] ? (Object[]) a[1] : new Object[0];
                e.invokeFunction(e.typeOfPlugin(PL_FUNCTION), s(a[0]), args);
                return false; }
            case "Function.acts.SetReturnValue": e.setCurrentReturnValue(a[0]); return false;
            // ---- local storage (synchronous, then fires the "On item get" trigger like the original)
            case "LocalStorage.acts.SetItem": storage.put(s(a[0]), s(a[1])); if (persist != null) persist.put(s(a[0]), s(a[1])); e.fire(act.objType, "LocalStorage.cnds.OnItemSet", null, s(a[0])); return false;
            case "LocalStorage.acts.RemoveItem": storage.remove(s(a[0])); if (persist != null) persist.remove(s(a[0])); return false;
            case "LocalStorage.acts.ClearStorage": storage.clear(); if (persist != null) persist.clear(); pendingItem = ""; e.fire(act.objType, "LocalStorage.cnds.OnCleared", null); return false;
            case "LocalStorage.acts.GetItem": { String v = storage.get(s(a[0])); pendingItem = v == null ? "" : v; e.fire(act.objType, "LocalStorage.cnds.OnItemGet", null, s(a[0])); return false; }
            case "LocalStorage.acts.CheckItemExists": {
                String k = s(a[0]);
                boolean ex = storage.containsKey(k);
                String v = ex ? storage.get(k) : null;
                pendingItem = v == null ? "" : v;
                e.trace.add("CheckItemExists " + k + " -> " + ex);
                e.fire(act.objType, ex ? "LocalStorage.cnds.OnItemExists" : "LocalStorage.cnds.OnItemMissing", null, k);
                return false;
            }
            // ---- audio / cursor / browser: accepted, handled in a later phase (no effect yet)
            case "AJAX.acts.RequestFile": {                                      // bundled local file only
                String path = s(a[1]); String text = e.assets == null ? null : e.assets.readText(path);
                e.trace.add("RequestFile " + s(a[0]) + " <- " + path + (text == null ? "  (NOT FOUND)" : "  ok " + text.length() + " bytes"));
                if (text == null) { e.queue(act.objType, "AJAX.cnds.OnError", s(a[0])); return false; }
                ajaxData.put(s(a[0]), text); e.queue(act.objType, "AJAX.cnds.OnComplete", s(a[0])); return false; }
            case "XML.acts.Load": try { javax.xml.parsers.DocumentBuilderFactory f = javax.xml.parsers.DocumentBuilderFactory.newInstance();
                xmlDoc = f.newDocumentBuilder().parse(new org.xml.sax.InputSource(new java.io.StringReader(s(a[0])))); xmlStack.clear(); } catch (Exception ex) { xmlDoc = null; } return false;
            case "Car.acts.Stop": { double[] st = car(in, act.behavior); if (st != null) st[C_S] = 0; return false; }
            case "Car.acts.SetIgnoreInput": { double[] st = car(in, act.behavior); if (st != null) st[C_IGN] = i(a[0]); return false; }
            case "Car.acts.SetSpeed": { double[] st = car(in, act.behavior); if (st != null) st[C_S] = Math.max(-st[0], Math.min(st[0], n(a[0]))); return false; }
            case "Car.acts.SetMaxSpeed": { double[] st = car(in, act.behavior); if (st != null) st[0] = Math.max(0, n(a[0])); return false; }
            case "Car.acts.SetAcceleration": { double[] st = car(in, act.behavior); if (st != null) st[1] = Math.max(0, n(a[0])); return false; }
            case "Car.acts.SetDeceleration": { double[] st = car(in, act.behavior); if (st != null) st[2] = Math.max(0, n(a[0])); return false; }
            case "Car.acts.SetSteerSpeed": { double[] st = car(in, act.behavior); if (st != null) st[3] = Math.toRadians(n(a[0])); return false; }
            case "Car.acts.SetDriftRecover": { double[] st = car(in, act.behavior); if (st != null) st[4] = Math.toRadians(n(a[0])); return false; }
            case "Car.acts.SetFriction": { double[] st = car(in, act.behavior); if (st != null) st[5] = n(a[0]); return false; }
            case "Car.acts.SetEnabled": { double[] st = car(in, act.behavior); if (st != null) st[8] = i(a[0]) == 1 ? 1 : 0; return false; }
            case "Car.acts.SimulateControl": { double[] st = car(in, act.behavior); if (st != null) { int k = i(a[0]); if (k == 0) st[C_L] = 1; else if (k == 1) st[C_R] = 1; else if (k == 2) st[C_U] = 1; else if (k == 3) st[C_D] = 1; } return false; }
            case "Audio.acts.PlayByName":
                // Delayed pad_open calls inside Draw_pad / Clear_pad are played synchronously at 0ms by Engine.syncMapPadUi()
                if (act.sid == 6912978866889614L || act.sid == 499815266643810L) return false;
                audioPlay(s(a[1]), i(a[2]) != 0, n(a[3]), s(a[4]), null, 0, 0, false, 0); return false;
            case "Audio.acts.Play": audioPlay(audioFileName(a[0]), i(a[1]) != 0, n(a[2]), s(a[3]), null, 0, 0, false, 0); return false;
            case "Audio.acts.PlayAtObjectByName": audioPlay(s(a[1]), i(a[2]) != 0, n(a[3]), s(a[8]), e.data.types.get(i(a[4])), 0, 0, true, n(a[7])); return false;
            case "Audio.acts.PlayAtPositionByName": audioPlay(s(a[1]), i(a[2]) != 0, n(a[3]), s(a[10]), null, n(a[4]), n(a[5]), true, n(a[9])); return false;
            case "Audio.acts.PlayAtObject": audioPlay(audioFileName(a[0]), i(a[1]) != 0, n(a[2]), s(a[7]), e.data.types.get(i(a[3])), 0, 0, true, n(a[6])); return false;
            case "Audio.acts.Stop": audioForTag(s(a[0]), 0, 0); return false;
            case "Audio.acts.StopAll": if (e.audio != null) e.audio.stopAll(); sounds.clear(); lastSound = null; return false;
            case "Audio.acts.SetPlaybackRate": audioForTag(s(a[0]), 1, n(a[1])); return false;
            case "Audio.acts.SetPaused": audioForTag(s(a[0]), 2, i(a[1]) == 0 ? 1 : 0); return false;
            case "Audio.acts.SetMuted": {
                String tg = s(a[0]).toLowerCase();
                boolean mute = (i(a[1]) == 0);
                if (!tg.isEmpty()) { if (mute) mutedTags.add(tg); else mutedTags.remove(tg); }
                audioForTag(tg, 3, mute ? 1 : 0);
                return false;
            }
            case "Audio.acts.SetSilent": {
                int mode = i(a[0]);
                if (mode == 2) audioSilent = !audioSilent;
                else audioSilent = (mode == 0);
                if (e.audio != null) e.audio.setSilent(audioSilent);
                return false;
            }
            case "Audio.acts.SetMasterVolume": masterDb = n(a[0]); if (e.audio != null) e.audio.setMaster(dbToGain(masterDb)); return false;
            case "Audio.acts.SetListenerObject": listenerType = i(a[0]); return false;
            case "Timer.acts.StopTimer": { if (in == null) return false; Map<String, double[]> m = timers.get(in); if (m != null) m.remove(act.behavior + "|" + s(a[0]).toLowerCase()); return false; }
            case "scrollto.acts.Shake": e.shakeMag = n(a[0]); e.shakeStart = e.time; e.shakeEnd = e.time + n(a[1]); e.shakeMode = i(a[2]); return false;
            case "system.acts.SetLayerOpacity": { String nm = s(a[0]); for (GameData.Layer l : e.layout.layers) if (l.name.equalsIgnoreCase(nm)) l.opacity = Math.max(0, Math.min(1, n(a[1]) / 100)); return false; }
            case "Timer.acts.StartTimer": {
                if (in == null) return false; Map<String, double[]> m = timers.get(in); if (m == null) { m = new HashMap<String, double[]>(); timers.put(in, m); }
                m.put(act.behavior + "|" + s(a[2]).toLowerCase(), new double[]{0.0, 0.0, Math.max(0.0, n(a[0])), i(a[1]) == 1 ? 1.0 : 0.0}); return false; }
            // Bullet.acts.Bounce handled in worldAct()
            case "Arr.acts.SetX": { ArrS ar = arr(in); if (ar != null) ar.set(i(a[0]), 0, 0, a[1]); return false; }
            case "Arr.acts.SetXY": { ArrS ar = arr(in); if (ar != null) ar.set(i(a[0]), i(a[1]), 0, a[2]); return false; }
            case "Arr.acts.SetSize": { ArrS ar = arr(in); if (ar != null) ar.resize(Math.max(0, i(a[0])), Math.max(1, i(a[1])), Math.max(1, i(a[2]))); return false; }
            case "Arr.acts.Clear": { ArrS ar = arr(in); if (ar != null) Arrays.fill(ar.d, 0.0); return false; }
            case "Arr.acts.Push": { ArrS ar = arr(in); if (ar == null) return false; int where = i(a[0]), axis = i(a[2]); if (axis != 0) { e.note("act Arr.Push axis " + axis); return false; }
                ar.resize(ar.cx + 1, ar.cy, ar.cz); if (where == 0) { for (int x = ar.cx - 1; x > 0; x--) for (int y = 0; y < ar.cy; y++) for (int z = 0; z < ar.cz; z++) ar.set(x, y, z, ar.at(x - 1, y, z)); ar.set(0, 0, 0, a[1]); } else ar.set(ar.cx - 1, 0, 0, a[1]); return false; }
            case "Arr.acts.Pop": { ArrS ar = arr(in); if (ar == null || ar.cx == 0) return false; int where = i(a[0]); if (i(a[1]) != 0) { e.note("act Arr.Pop axis"); return false; }
                if (where == 0) for (int x = 0; x < ar.cx - 1; x++) for (int y = 0; y < ar.cy; y++) for (int z = 0; z < ar.cz; z++) ar.set(x, y, z, ar.at(x + 1, y, z)); ar.resize(ar.cx - 1, ar.cy, ar.cz); return false; }
            case "Dictionary.acts.AddKey": case "Dictionary.acts.SetKey": if (in != null) dict(in).put(s(a[0]), a[1]); return false;
            case "List.acts.AddItem": { List<String> l = listItems.get(in); if (l == null) { l = new ArrayList<String>(); listItems.put(in, l); } l.add(s(a[0])); return false; }
            case "List.acts.Select": listSel.put(in, i(a[0])); e.fire(in.type.index, "List.cnds.OnSelectionChanged", in); return false;
            case "TextBox.acts.SetText": in.text = s(a[0]); return false;
            case "TextBox.acts.SetFocus": case "TextBox.acts.Destroy": if (fn.endsWith("Destroy")) e.destroy(in); return false;
            case "Sprite.acts.StopAnim": if (in != null) in.animStopped = true; return false;
            case "Sprite.acts.SetAnimSpeed": if (in != null) in.animSpeed = n(a[0]); return false;
            case "Sprite.acts.SetCollisions": if (in != null) { boolean nv = i(a[0]) != 0; if (in.collisionsEnabled != nv) { in.collisionsEnabled = nv; if (in.type.isSolid) markSolidGridDirty(); } } return false;
            case "system.acts.SetLayerParallax": for (GameData.Layer l : e.layout.layers) if (l.name.equalsIgnoreCase(s(a[0]))) { l.parallaxX = n(a[1]) / 100.0; l.parallaxY = n(a[2]) / 100.0; } return false;
            case "system.acts.SetLayerForceOwnTexture": for (GameData.Layer l : e.layout.layers) if (l.name.equalsIgnoreCase(s(a[0]))) l.forceOwnTexture = i(a[1]) != 0; return false;
            case "system.acts.SetLayoutEffectParam": {
                if (e.layout != null && a.length >= 3) {
                    int idx = e.layout.effectIndex(s(a[0]));
                    int pIdx = i(a[1]);
                    if (idx >= 0 && e.layout.effectParams != null && idx < e.layout.effectParams.length
                            && e.layout.effectParams[idx] != null && pIdx >= 0 && pIdx < e.layout.effectParams[idx].length) {
                        double val = n(a[2]);
                        if (GameData.effectParamIsPercent(e.layout.effectKinds[idx], pIdx)) val /= 100.0;
                        e.layout.effectParams[idx][pIdx] = val;
                    }
                }
                return false;
            }
            case "system.acts.SetLayoutEffectEnabled": {
                if (e.layout != null && a.length >= 2) {
                    int idx = e.layout.effectIndex(s(a[1]));
                    if (idx >= 0 && e.layout.effectEnabled != null && idx < e.layout.effectEnabled.length) {
                        e.layout.effectEnabled[idx] = (i(a[0]) != 0);
                    }
                }
                return false;
            }
            case "system.acts.SetMinimumFramerate": defer(fn); return false;
            case "Flash.acts.Flash": { double[] st = flashState(in, act.behavior); if (st != null) { st[0] = n(a[0]); st[1] = n(a[1]); st[2] = 1; st[3] = st[1]; st[4] = n(a[2]); in.visible = false; } return false; }
            case "Flash.acts.StopFlashing": { double[] st = flashState(in, act.behavior); if (st != null) { st[4] = 0; in.visible = true; } return false; }
            case "Browser.acts.Close": e.requestExit(); return false;
            case "Mouse.acts.SetCursor": defer(fn); return false;
            default: break;
        }
        if (in == null) { e.note("act(no instance) " + fn); return false; }
        return worldAct(fn, in, a, act);
    }

    private boolean worldAct(String fn, GameData.Inst in, Object[] a, Act act) {
        int dot = fn.indexOf('.'); String plugin = fn.substring(0, dot), name = fn.substring(fn.indexOf("acts.") + 5);
        if (!fn.contains(".acts.")) { e.note("act " + fn); return false; }
        if (plugin.equals("Bullet")) { double[] st = bullet(in, act.behavior); if (st == null) return false;
            switch (name) {
                case "SetSpeed": st[0] = n(a[0]); return false;
                case "SetAcceleration": st[8] = n(a[0]); return false;
                case "SetEnabled": st[5] = i(a[0]) == 0 ? 0 : 1; return false;
                case "SetAngleOfMotion": st[6] = Math.toRadians(n(a[0])); if (st[4] != 0) { in.angle = st[6]; st[9] = in.angle; } return false;
                case "SetDistanceTravelled": st[7] = n(a[0]); return false;
                case "Bounce": bounceBulletOffType(in, st, e.data.types.get(i(a[0]))); return false;
                default: e.note("act " + fn); return false; } }
        if (plugin.equals("Fade")) { double[] f = fadeState(in, act.behavior); if (f == null) return false;
            switch (name) {
                case "StartFade": if (f[0] != 1 && f[8] == 0) { f[7] = in.opacity != 0 ? in.opacity : 1; f[8] = 1; } if (f[5] == 3) fadeStart(in, f); return false;
                case "RestartFade": fadeStart(in, f); return false;
                case "SetFadeInTime": f[1] = Math.max(0, n(a[0])); return false;
                case "SetWaitTime": f[2] = Math.max(0, n(a[0])); return false;
                case "SetFadeOutTime": f[3] = Math.max(0, n(a[0])); return false;
                default: e.note("act " + fn); return false; } }
        if (plugin.equals("EightDir")) { double[] st = eightDir(in, act.behavior); if (st == null) return false;
            switch (name) {
                case "SetEnabled": st[6] = i(a[0]) == 0 ? 0 : 1; return false;
                case "SetMaxSpeed": st[0] = n(a[0]); return false;
                case "SetSpeed": { double sp = Math.hypot(st[7], st[8]); if (sp > 0) { st[7] *= n(a[0]) / sp; st[8] *= n(a[0]) / sp; } return false; }
                case "SetVectorX": st[7] = n(a[0]); st[9] = 1; return false;
                case "SetVectorY": st[8] = n(a[0]); st[9] = 1; return false;
                case "Stop": st[7] = st[8] = 0; return false;
                case "SimulateControl": { int ctl = i(a[0]); st[11 + Math.max(0, Math.min(3, ctl))] = 1; return false; }
                default: e.note("act " + fn); return false; } }
        if (plugin.equals("Pin")) {
            switch (name) {
                case "Pin": { GameData.Inst o = first(e.data.types.get(i(a[0]))); if (o == null) return false;
                    double dx = in.x - o.x, dy = in.y - o.y, mode = n(a[1]);
                    double lx = dx, ly = dy;
                    if (mode == 0 || mode == 3) { double c = Math.cos(-o.angle), sn = Math.sin(-o.angle); lx = dx * c - dy * sn; ly = dx * sn + dy * c; }
                    in.beh.put(act.behavior, new double[]{o.uid, mode, lx, ly, in.angle - o.angle}); return false; }
                case "Unpin": in.beh.put(act.behavior, new double[0]); return false;
                default: e.note("act " + fn); return false; } }
        if (plugin.equals("solid")) {
            if (name.equals("SetEnabled")) {
                double[] st = in.beh.get(act.behavior);
                if (st == null || st.length == 0) { st = new double[1]; in.beh.put(act.behavior, st); }
                double nv = i(a[0]) != 0 ? 1 : 0;
                if (st[0] != nv) { st[0] = nv; if (in.type.isSolid) markSolidGridDirty(); }
                return false;
            }
            e.note("act " + fn); return false; }
        if (plugin.equals("DragnDrop")) { double[] st = drag(in, act.behavior); if (st == null) return false;
            switch (name) {
                case "SetEnabled": {
                    boolean en = i(a[0]) != 0;
                    st[1] = en ? 1 : 0;
                    if (!en && st[2] == 1) { st[2] = 0; st[5] = -1; }
                    return false; }
                case "Drop": if (st[2] == 1) {
                    updatePins();
                    st[2] = 2;
                    try { e.fire(in.type.index, "DragnDrop.cnds.OnDrop", in); }
                    finally { st[2] = 0; st[5] = -1; }
                } return false;
                case "SetAxes": st[0] = i(a[0]); return false;
                default: e.note("act " + fn); return false; } }
        if (plugin.equals("Rotate")) { double[] st = rotateState(in, act.behavior); if (st == null) return false;
            switch (name) {
                case "SetSpeed": st[0] = Math.toRadians(n(a[0])); return false;
                case "SetAcceleration": st[1] = Math.toRadians(n(a[0])); return false;
                default: e.note("act " + fn); return false; } }
        if (plugin.equals("Sin")) { double[] st = sinState(in, act.behavior); if (st == null) return false;
            switch (name) {
                case "SetActive": st[0] = i(a[0]) == 1 ? 1 : 0; return false;
                case "SetPeriod": st[3] = n(a[0]); return false;
                case "SetMagnitude": st[4] = ((int) st[1] == 5) ? Math.toRadians(n(a[0])) : n(a[0]); return false;
                case "SetMovement": { int nm = i(a[0]); if ((int) st[1] == 5 && nm != 5) st[4] = Math.toDegrees(st[4]); else if ((int) st[1] != 5 && nm == 5) st[4] = Math.toRadians(st[4]); st[1] = nm; sinInit(in, st); return false; }
                case "SetWave": st[2] = i(a[0]); return false;
                case "SetPhase": st[5] = (n(a[0]) * Math.PI * 2.0) % (Math.PI * 2.0); sinApply(in, st); return false;
                case "UpdateInitialState": sinInit(in, st); return false;
                default: e.note("act " + fn); return false; } }
        if (plugin.equals("Anchor")) { double[] st = anchorState(in, act.behavior); if (st == null) return false;
            switch (name) {
                case "SetEnabled": { boolean en = i(a[0]) != 0; if (st[4] == 0 && en) anchorCapture(in, st); st[4] = en ? 1 : 0; return false; }
                default: e.note("act " + fn); return false; } }
        if (plugin.equals("LOS")) {
            double[] st = in == null ? null : in.beh.get(act.behavior);
            switch (name) {
                case "AddObstacle": {
                    if (in == null) return false;
                    GameData.Type ot = e.data.types.get(i(a[0]));
                    String key = in.type.index + "|" + act.behavior;
                    List<GameData.Type> list = losObstacles.get(key);
                    if (list == null) { list = new ArrayList<GameData.Type>(); losObstacles.put(key, list); }
                    if (!list.contains(ot)) list.add(ot);
                    return false; }
                case "ClearObstacles": {
                    if (in != null) losObstacles.remove(in.type.index + "|" + act.behavior);
                    return false; }
                case "SetRange": if (st != null && st.length > 1) st[1] = n(a[0]); return false;
                case "SetCone": if (st != null && st.length > 2) st[2] = n(a[0]); return false;
                case "SetObstacles": if (st != null && st.length > 0) st[0] = i(a[0]); return false;
                default: e.note("act " + fn); return false;
            }
        }
        if (plugin.equals("Turret")) {
            double[] st = turretState(in, act.behavior);
            switch (name) {
                case "AddTarget": {
                    if (in == null) return false;
                    GameData.Type ot = e.data.types.get(i(a[0]));
                    String key = in.type.index + "|" + act.behavior;
                    List<GameData.Type> list = turretTargets.get(key);
                    if (list == null) { list = new ArrayList<GameData.Type>(); turretTargets.put(key, list); }
                    if (!list.contains(ot)) list.add(ot);
                    return false; }
                case "ClearTargets": {
                    if (in == null) return false;
                    turretTargets.remove(in.type.index + "|" + act.behavior);
                    for (int k = 0; k < in.type.live.size(); k++) {
                        double[] ts = turretState(in.type.live.get(k), act.behavior);
                        if (ts != null) { ts[9] = -1; ts[13] = 0; }
                    }
                    return false; }
                case "SetEnabled": if (st != null) { st[8] = i(a[0]) != 0 ? 1 : 0; if (st[8] == 0) { st[9] = -1; st[13] = 0; } } return false;
                case "SetRange": if (st != null) st[0] = n(a[0]); return false;
                case "SetRateOfFire": if (st != null) st[1] = n(a[0]); return false;
                case "SetRotate": if (st != null) st[2] = i(a[0]) != 0 ? 1 : 0; return false;
                case "SetRotateSpeed": if (st != null) st[3] = n(a[0]); return false;
                case "SetTargetMode": if (st != null) st[4] = i(a[0]); return false;
                case "SetPredictiveAim": if (st != null) st[5] = i(a[0]) != 0 ? 1 : 0; return false;
                case "SetProjectileSpeed": if (st != null) st[6] = n(a[0]); return false;
                case "UnacquireTarget": if (st != null) { st[9] = -1; st[13] = 0; } return false;
                default: e.note("act " + fn); return false;
            }
        }
        if (plugin.equals("Particles")) {
            GameData.ParticleSystem ps = particles(in);
            if (ps != null) {
                switch (name) {
                    case "SetSpraying": ps.spraying = i(a[0]) != 0; return false;
                    case "SetRate": ps.setRate(n(a[0]), in.x, in.y); return false;
                    case "SetSprayCone": ps.sprayCone = Math.toRadians(n(a[0])); return false;
                    case "SetInitSpeed": ps.initSpeed = n(a[0]); return false;
                    case "SetInitSize": ps.initSize = n(a[0]); return false;
                    case "SetInitOpacity": ps.initOpacity = Math.max(0.0, Math.min(1.0, n(a[0]) / 100.0)); return false;
                    case "SetGrowRate": ps.growRate = n(a[0]); return false;
                    case "SetXRandomiser": ps.xRandom = n(a[0]); return false;
                    case "SetYRandomiser": ps.yRandom = n(a[0]); return false;
                    case "SetSpeedRandomiser": ps.speedRandom = n(a[0]); return false;
                    case "SetSizeRandomiser": ps.sizeRandom = n(a[0]); return false;
                    case "SetGrowRateRandomiser": ps.growRandom = n(a[0]); return false;
                    case "SetParticleAcc": ps.acc = n(a[0]); return false;
                    case "SetGravity": ps.g = n(a[0]); return false;
                    case "SetAngleRandomiser": ps.lifeAngleRandom = n(a[0]); return false;
                    case "SetLifeSpeedRandomiser": ps.lifeSpeedRandom = n(a[0]); return false;
                    case "SetOpacityRandomiser": ps.lifeOpacityRandom = n(a[0]); return false;
                    case "SetTimeout": ps.timeout = Math.max(0.001, n(a[0])); return false;
                    case "SetEffect": in.blendMode = i(a[0]); return false;
                    default: break; // fall through for SetAngle, SetPos, Destroy, SetInstanceVar, etc.
                }
            }
        }
        switch (name) {
            case "SetX": in.x = n(a[0]); if (in.type.isSolid) markSolidGridDirty(); return false;
            case "SetY": in.y = n(a[0]); if (in.type.isSolid) markSolidGridDirty(); return false;
            case "SetPos": in.x = n(a[0]); in.y = n(a[1]); if (in.type.isSolid) markSolidGridDirty(); return false;
            case "SetPosToObject": { GameData.Inst o = first(e.data.types.get(i(a[0]))); if (o != null) { Object pt = a.length > 1 ? a[1] : (Object) 0.0; double nx = imagePoint(o, pt, true), ny = imagePoint(o, pt, false); in.x = nx; in.y = ny; if (in.type.isSolid) markSolidGridDirty(); } return false; }
            case "SetWidth": in.w = n(a[0]); Tilemap.grow(in); if (in.type.isSolid) markSolidGridDirty(); return false;
            case "SetHeight": in.h = n(a[0]); Tilemap.grow(in); if (in.type.isSolid) markSolidGridDirty(); return false;
            case "SetSize": {
                double m = isSubMenuText(in) ? SUB_MENU_EXTRA : 1.0;
                in.w = n(a[0]) * m; in.h = n(a[1]) * m; Tilemap.grow(in); if (in.type.isSolid) markSolidGridDirty(); return false; }
            case "SetScale": {
                double k = n(a[0]) * (isSubMenuBox(in) ? SUB_MENU_EXTRA : (in.type.index == 266 ? 0.55 : 1.0));
                GameData.Frame f = frame(in);
                if (f != null) { in.w = (f.w > 0 ? f.w : in.w) * k; in.h = (f.h > 0 ? f.h : in.h) * k; if (in.type.isSolid) markSolidGridDirty(); }
                return false; }
            case "SetAngle": {
                in.angle = Math.toRadians(n(a[0]));
                syncBulletAngles(in);
                if (in.type.isSolid) markSolidGridDirty();
                return false; }
            case "SetOpacity": in.opacity = n(a[0]) / 100.0; return false;
            case "SetVisible": in.visible = i(a[0]) != 0; return false;
            case "Destroy": e.destroy(in); return false;
            case "MoveToTop": in.layer.insts.remove(in); in.layer.insts.add(in); return false;
            case "MoveToBottom": in.layer.insts.remove(in); in.layer.insts.add(0, in); return false;
            case "MoveToLayer": { for (GameData.Layer l : e.layout.layers) if (l.name.equalsIgnoreCase(s(a[0]))) { in.layer.insts.remove(in); l.insts.add(in); in.layer = l; } return false; }
            case "ZMoveToObject": {
                int where = i(a[0]); // 0 = in front of object, 1 = behind object
                GameData.Inst other = first(e.data.types.get(i(a[1])));
                if (other == null || other == in || other.dead || other.layer == null || in.layer == null) return false;
                in.layer.insts.remove(in);
                in.layer = other.layer;
                int oi = other.layer.insts.indexOf(other);
                if (oi < 0) other.layer.insts.add(in);
                else other.layer.insts.add(where == 0 ? oi + 1 : oi, in);
                return false;
            }
            case "SetInstanceVar": { int k = vi(in, a[0]); if (k < in.vars.length) in.vars[k] = in.vars[k] instanceof String ? (Object) s(a[1]) : (a[1] instanceof String ? (Object) s(a[1]) : (Object) n(a[1])); return false; }
            case "SetBoolInstanceVar": { int k = vi(in, a[0]); if (k < in.vars.length) in.vars[k] = n(a[1]) != 0 ? 1.0 : 0.0; return false; }
            case "SetAnim": {
                String nm = s(a[0]); String key = null; for (String k : in.type.anims.keySet()) if (k.equalsIgnoreCase(nm)) key = k;
                boolean fromBegin = a.length < 2 || i(a[1]) != 0;   // Construct 2 combo: 0 = current frame, 1 = beginning
                if (key != null) {
                    if (!key.equals(in.anim)) {
                        GameData.Frame oldF = frame(in);
                        in.anim = key;
                        List<GameData.Frame> nfr = in.type.anims.get(key);
                        if (fromBegin) in.frame = 0;
                        else if (nfr != null && !nfr.isEmpty()) in.frame = Math.max(0, Math.min(in.frame, nfr.size() - 1));
                        in.animAcc = 0; in.animSpeed = -1; in.acache = null; in.animStopped = false;
                        applyFrameChange(in, oldF, frame(in));
                    } else if (in.animStopped) {
                        GameData.Frame oldF = frame(in);
                        if (fromBegin) in.frame = 0;
                        in.animAcc = 0; in.animStopped = false;
                        applyFrameChange(in, oldF, frame(in));
                    }
                }
                return false; }
            case "StartAnim": {
                in.animStopped = false;
                if (a.length > 0 && i(a[0]) != 0 && in.frame != 0) {
                    GameData.Frame oldF = frame(in);
                    in.frame = 0; in.animAcc = 0;
                    applyFrameChange(in, oldF, frame(in));
                }
                return false; }
            case "AddInstanceVar": { int k = vi(in, a[0]); if (k < in.vars.length) in.vars[k] = n(in.vars[k]) + n(a[1]); return false; }
            case "SubInstanceVar": { int k = vi(in, a[0]); if (k < in.vars.length) in.vars[k] = n(in.vars[k]) - n(a[1]); return false; }
            case "SetAnimFrame": {
                GameData.Frame oldF = frame(in);
                List<GameData.Frame> frs = in.anim != null && in.type.anims.containsKey(in.anim) ? in.type.anims.get(in.anim) : in.type.firstAnim;
                int nf = i(a[0]);
                if (frs != null && !frs.isEmpty()) nf = Math.max(0, Math.min(nf, frs.size() - 1));
                in.frame = nf;
                applyFrameChange(in, oldF, frame(in));
                if (in.type.isSolid) markSolidGridDirty();
                return false; }
            case "Spawn": { Object pt = a.length > 2 ? a[2] : (Object) 0.0; GameData.Inst o = e.create(e.data.types.get(i(a[0])), s(a[1]), imagePoint(in, pt, true), imagePoint(in, pt, false)); o.angle = in.angle; return false; }
            case "SetText": in.text = s(a[0]); return false;
            case "AppendText": in.text = (in.text == null ? "" : in.text) + s(a[0]); return false;
            case "SetFontColor": {
                int rgb = i(a[0]);
                int r = rgb & 0xFF, g = (rgb >> 8) & 0xFF, b = (rgb >> 16) & 0xFF;
                in.color = "rgb(" + r + "," + g + "," + b + ")";
                in.textCache = null;
                return false; }
            case "SetFontSize": {
                double pt = Math.max(1.0, n(a[0]) * (isSubMenuText(in) ? SUB_MENU_EXTRA : 1.0));
                String cur = in.font == null ? "12pt Arial" : in.font;
                String ptStr = Values.numToStr(Math.round(pt * 10.0) / 10.0) + "pt";
                if (cur.matches(".*\\b[0-9]+(\\.[0-9]+)?pt\\b.*")) in.font = cur.replaceFirst("\\b[0-9]+(\\.[0-9]+)?pt\\b", ptStr);
                else in.font = ptStr + " " + cur;
                in.textCache = null;
                return false; }
            case "SetFontFace": {
                String face = s(a[0]);
                int style = a.length > 1 ? i(a[1]) : 0;
                double pt = 12.0;
                if (in.font != null) for (String ft : in.font.split(" ")) if (ft.endsWith("pt")) { try { pt = Double.parseDouble(ft.substring(0, ft.length() - 2)); } catch (RuntimeException ex) { } break; }
                String prefix = style == 1 ? "bold " : style == 2 ? "italic " : style == 3 ? "bold italic " : "";
                in.font = prefix + Values.numToStr(pt) + "pt " + face;
                in.textCache = null;
                return false; }
            case "SetEffectParam": {
                if (in.type.plugin == GameData.P_SPRITEFONT && a.length >= 3 && "AdjustHSL".equalsIgnoreCase(s(a[0])) && i(a[1]) == 0) {
                    in.sfHueShift = n(a[2]);
                }
                in.ensureEffects();
                if (a.length >= 3 && in.effParams != null) {
                    int ei = in.type.effectIndex(s(a[0]));
                    int pi = i(a[1]);
                    if (ei >= 0 && ei < in.effParams.length && in.effParams[ei] != null && pi >= 0 && pi < in.effParams[ei].length) {
                        double val = n(a[2]);
                        if (GameData.effectParamIsPercent(in.type.effectKinds[ei], pi)) val /= 100.0;
                        in.effParams[ei][pi] = val;
                    }
                }
                return false;
            }
            case "SetEffect": in.blendMode = i(a[0]); return false;
            case "SetEffectEnabled": {
                in.ensureEffects();
                if (a.length >= 2 && in.effEnabled != null) {
                    int ei = in.type.effectIndex(s(a[1]));
                    if (ei >= 0 && ei < in.effEnabled.length) {
                        in.effEnabled[ei] = (i(a[0]) != 0);
                    }
                }
                return false;
            }
            case "SetTile": { Tilemap.grow(in); Tilemap.set(in, n(a[0]), n(a[1]), (i(a[2]) & Tilemap.ID_MASK) | Tilemap.flags(i(a[3]))); return false; }
            case "EraseTile": { Tilemap.grow(in); Tilemap.set(in, n(a[0]), n(a[1]), -1); return false; }
            case "SetTileRange": { Tilemap.grow(in); if (in.tiles != null) Tilemap.range(in, n(a[0]), n(a[1]), n(a[2]), n(a[3]), (i(a[4]) & Tilemap.ID_MASK) | Tilemap.flags(i(a[5])), false); return false; }
            case "EraseTileRange": { if (in.tiles != null) Tilemap.range(in, n(a[0]), n(a[1]), n(a[2]), n(a[3]), -1, true); return false; }
            case "SetTileState": { int t = Tilemap.get(in, n(a[0]), n(a[1])); if (t != -1) { Tilemap.grow(in); Tilemap.set(in, n(a[0]), n(a[1]), (t & Tilemap.ID_MASK) | Tilemap.flags(i(a[2]))); } return false; }
            case "SetTileStateRange": { Tilemap.grow(in); if (in.tiles != null) { int st = Tilemap.flags(i(a[4])); int fx = (int) Math.max(n(a[0]), 0), fy = (int) Math.max(n(a[1]), 0), ex = (int) Math.min(n(a[0]) + n(a[2]), in.mapW), ey = (int) Math.min(n(a[1]) + n(a[3]), in.mapH);
                for (int y = fy; y < ey; y++) for (int x = fx; x < ex; x++) { int t = in.tiles[y * in.mapW + x]; if (t != -1) in.tiles[y * in.mapW + x] = (t & Tilemap.ID_MASK) | st; } } return false; }
            case "MoveAtAngle": { double r = Math.toRadians(n(a[0])); in.x += Math.cos(r) * n(a[1]); in.y += Math.sin(r) * n(a[1]); return false; }
            case "SetTowardPosition": in.angle = Math.atan2(n(a[1]) - in.y, n(a[0]) - in.x); syncBulletAngles(in); return false;
            case "SetMirrored": in.w = (i(a[0]) == 0 ? -1 : 1) * Math.abs(in.w); return false;
            case "SetFocus": default: e.note("act " + fn); return false;
        }
    }

    // =================================================================== expressions
    public Object sysExp(String fn, Object[] a) {
        switch (fn) {
            case "system.exps.dt": return e.dt;
            case "system.exps.time": return e.time;
            case "system.exps.wallclocktime": return System.currentTimeMillis() / 1000.0;
            case "system.exps.tickcount": return (double) e.tickCount;
            case "system.exps.loadingprogress": return 1.0;                       // all assets are local
            case "system.exps.layoutname": return e.layout == null ? "" : e.layout.name;
            case "system.exps.layoutwidth": return (double) e.layout.w;
            case "system.exps.layoutheight": return (double) e.layout.h;
            case "system.exps.viewportleft": return viewport(a, 0);
            case "system.exps.viewporttop": return viewport(a, 1);
            case "system.exps.viewportright": return viewport(a, 2);
            case "system.exps.viewportbottom": return viewport(a, 3);
            case "system.exps.loopindex": { if (a.length > 0) { for (Engine.Loop l : e.loops) if (s(a[0]).equals(l.name)) return (double) l.index; return 0.0; } Engine.Loop l = e.loops.peek(); return l == null ? 0.0 : (double) l.index; }
            case "system.exps.newline": return "\n";
            case "system.exps.str": return s(a[0]);
            case "system.exps.len": return (double) s(a[0]).length();
            case "system.exps.left": return s(a[0]).substring(0, Math.max(0, Math.min(s(a[0]).length(), i(a[1]))));
            case "system.exps.right": { String t = s(a[0]); int k = Math.max(0, Math.min(t.length(), i(a[1]))); return t.substring(t.length() - k); }
            case "system.exps.mid": { String t = s(a[0]); int st = Math.max(0, Math.min(t.length(), i(a[1]))); int len = a.length > 2 ? Math.max(0, i(a[2])) : t.length(); return t.substring(st, Math.min(t.length(), st + len)); }
            case "system.exps.find": return (double) s(a[0]).toLowerCase().indexOf(s(a[1]).toLowerCase());
            case "system.exps.findcase": return (double) s(a[0]).indexOf(s(a[1]));
            case "system.exps.tokenat": { String[] p = s(a[0]).split(java.util.regex.Pattern.quote(s(a[2])), -1); int k = i(a[1]); return k >= 0 && k < p.length ? p[k] : ""; }
            case "system.exps.tokencount": return (double) s(a[0]).split(java.util.regex.Pattern.quote(s(a[1])), -1).length;
            case "system.exps.replace": return s(a[0]).replace(s(a[1]), s(a[2]));
            case "system.exps.lowercase": return s(a[0]).toLowerCase();
            case "system.exps.uppercase": return s(a[0]).toUpperCase();
            case "system.exps.trim": return s(a[0]).trim();
            case "system.exps.zeropad": { String t = Values.numToStr(Math.abs(n(a[0]))); StringBuilder b = new StringBuilder(); for (int k = t.length(); k < i(a[1]); k++) b.append('0'); return (n(a[0]) < 0 ? "-" : "") + b + t; }
            case "system.exps.round": return (double) Math.round(n(a[0]));
            case "system.exps.floor": return Math.floor(n(a[0]));
            case "system.exps.ceil": return Math.ceil(n(a[0]));
            case "system.exps[\"int\"]": return (double) (long) n(a[0]);
            case "system.exps.abs": return Math.abs(n(a[0]));
            case "system.exps.sqrt": return Math.sqrt(n(a[0]));
            case "system.exps.min": { double m = n(a[0]); for (Object o : a) m = Math.min(m, n(o)); return m; }
            case "system.exps.max": { double m = n(a[0]); for (Object o : a) m = Math.max(m, n(o)); return m; }
            case "system.exps.clamp": return Math.max(n(a[1]), Math.min(n(a[2]), n(a[0])));
            case "system.exps.lerp": return n(a[0]) + (n(a[1]) - n(a[0])) * n(a[2]);
            case "system.exps.random": return a.length > 1 ? n(a[0]) + rng.nextDouble() * (n(a[1]) - n(a[0])) : rng.nextDouble() * n(a[0]);
            case "system.exps.choose": return a.length == 0 ? (Object) 0.0 : a[rng.nextInt(a.length)];
            case "system.exps.angle": return Math.toDegrees(Math.atan2(n(a[3]) - n(a[1]), n(a[2]) - n(a[0])));
            case "system.exps.distance": return Math.hypot(n(a[2]) - n(a[0]), n(a[3]) - n(a[1]));
            case "system.exps.rgb": return n(a[0]) + n(a[1]) * 256 + n(a[2]) * 65536;
            case "system.exps.layerscale": {
                if (e.layout == null || a.length == 0) return 1.0;
                GameData.Layer ly = findLayer(a[0]);
                return ly != null && ly.scale > 0 ? ly.scale : 1.0; }
            case "system.exps.scrollx": return e.scrollX;
            case "system.exps.scrolly": return e.scrollY;
            case "system.exps.windowwidth": return e.viewW;
            case "system.exps.windowheight": return e.viewH;
            default: e.note("sysexp " + fn); return 0.0;
        }
    }

    private double viewport(Object[] a, int side) {
        double par = 1, parY = 1, k = 1;
        for (GameData.Layer l : e.layout.layers) if (l.name.equalsIgnoreCase(s(a[0]))) { par = l.parallaxX; parY = l.parallaxY; k = l.scale > 0 ? l.scale : 1; }
        double ox = e.data.designW / 2.0, oy = e.data.designH / 2.0;
        double cx = (e.scrollX - ox) * par + ox, cy = (e.scrollY - oy) * parY + oy;
        double m = (s(a[0]).equalsIgnoreCase("GUI_controls") || s(a[0]).equalsIgnoreCase("GUI")) ? 14 / k : 0;     // port: keep HUD buttons off the screen edges
        switch (side) { case 0: return cx - e.viewW / 2 / k + m; case 1: return cy - e.viewH / 2 / k + m; case 2: return cx + e.viewW / 2 / k - m; default: return cy + e.viewH / 2 / k - m; }
    }

    public Object objExp(String fn, GameData.Type t, GameData.Inst in, Object[] a, String beh) {
        switch (fn) {
            case "Tilemap.exps.TileAt": { if (in == null) return -1.0; int tv = Tilemap.get(in, n(a[0]), n(a[1])); return (double) (tv == -1 ? -1 : (tv & Tilemap.ID_MASK)); }
            case "Tilemap.exps.PositionToTileX": return in == null ? 0.0 : Math.floor((n(a[0]) - in.x) / in.tileW);
            case "Tilemap.exps.PositionToTileY": return in == null ? 0.0 : Math.floor((n(a[0]) - in.y) / in.tileH);
            case "Tilemap.exps.TileToPositionX": return in == null ? 0.0 : n(a[0]) * in.tileW + in.x + in.tileW / 2.0;
            case "Tilemap.exps.TileToPositionY": return in == null ? 0.0 : n(a[0]) * in.tileH + in.y + in.tileH / 2.0;
            case "Tilemap.exps.SnapX": return in == null ? 0.0 : Math.floor((n(a[0]) - in.x) / in.tileW) * in.tileW + in.x + in.tileW / 2.0;
            case "Tilemap.exps.SnapY": return in == null ? 0.0 : Math.floor((n(a[0]) - in.y) / in.tileH) * in.tileH + in.y + in.tileH / 2.0;
            case "Text.exps.FaceSize": { if (in == null || in.font == null) return 0.0; for (String ft : in.font.split(" ")) if (ft.endsWith("pt")) { try { return Math.floor(Double.parseDouble(ft.substring(0, ft.length() - 2))); } catch (RuntimeException ex) { } } return 12.0; }
            case "Function.exps.Param": { Object[] args = e.currentCallArgs(); int k = i(a[0]); return args != null && k >= 0 && k < args.length ? args[k] : 0.0; }
            case "Function.exps.ReturnValue": { Object rv = e.getLastReturnValue(); return rv == null ? (Object) 0.0 : rv; }
            case "LocalStorage.exps.ItemValue": return pendingItem == null ? "" : pendingItem;
            case "Browser.exps.Language": return "en";
            case "AJAX.exps.LastData": return lastData;
            case "Touch.exps.X": case "Touch.exps.Y": case "Touch.exps.XForID": case "Touch.exps.YForID": {
                Engine.TouchPt tp = e.lastTouch; int off = 0;
                if (fn.endsWith("ForID")) { tp = null; for (Engine.TouchPt q : e.touches) if (q.id == i(a[0])) tp = q; off = 1; }
                else if (tp == null && !e.touches.isEmpty()) tp = e.touches.get(e.touches.size() - 1);
                if (tp == null) return 0.0;
                GameData.Layer ly = null; if (a.length > off) ly = findLayer(a[off]);
                // Construct 2: Touch.X / Touch.Y without layer argument returns layout (world) coordinates (parallax 1, scale 1)
                double[] p = ly == null
                        ? new double[]{e.scrollX + (tp.x - e.viewW / 2.0), e.scrollY + (tp.y - e.viewH / 2.0)}
                        : e.screenToLayer(ly, tp.x, tp.y);
                return fn.contains("X") ? p[0] : p[1]; }
            case "Touch.exps.TouchID": return e.lastTouch == null ? 0.0 : (double) e.lastTouch.id;
            case "Touch.exps.TouchIndex": return e.lastTouch == null ? 0.0 : (double) e.lastTouch.index;
            case "Fade.exps.FadeInTime": { double[] f = fadeState(in, beh); return f == null ? 0.0 : f[1]; }
            case "Fade.exps.WaitTime": { double[] f = fadeState(in, beh); return f == null ? 0.0 : f[2]; }
            case "Fade.exps.FadeOutTime": { double[] f = fadeState(in, beh); return f == null ? 0.0 : f[3]; }
            case "EightDir.exps.MaxSpeed": { double[] st = eightDir(in, beh); return st == null ? 0.0 : st[0]; }
            case "EightDir.exps.MovingAngle": { double[] st = eightDir(in, beh); return st == null ? 0.0 : Math.toDegrees(Math.atan2(st[8], st[7])); }
            case "XML.exps.StringValue": return xmlString(s(a[0]));
            case "Car.exps.Speed": { double[] st = car(in, beh); return st == null ? 0.0 : st[C_S]; }
            case "Car.exps.MaxSpeed": { double[] st = car(in, beh); return st == null ? 0.0 : st[0]; }
            case "Car.exps.Acceleration": { double[] st = car(in, beh); return st == null ? 0.0 : st[1]; }
            case "Car.exps.Deceleration": { double[] st = car(in, beh); return st == null ? 0.0 : st[2]; }
            case "Car.exps.SteerSpeed": { double[] st = car(in, beh); return st == null ? 0.0 : Math.toDegrees(st[3]); }
            case "Car.exps.DriftRecover": { double[] st = car(in, beh); return st == null ? 0.0 : Math.toDegrees(st[4]); }
            case "Car.exps.Friction": { double[] st = car(in, beh); return st == null ? 0.0 : st[5]; }
            case "Car.exps.MovingAngle": { double[] st = car(in, beh); return st == null ? 0.0 : Math.toDegrees(st[C_M]); }
            case "Car.exps.VectorX": { double[] st = car(in, beh); return st == null ? 0.0 : Math.cos(st[C_M]) * st[C_S]; }
            case "Car.exps.VectorY": { double[] st = car(in, beh); return st == null ? 0.0 : Math.sin(st[C_M]) * st[C_S]; }
            case "Timer.exps.CurrentTime": { Map<String, double[]> m = timers.get(in); double[] tm = m == null ? null : m.get(beh + "|" + s(a[0]).toLowerCase()); return tm == null ? 0.0 : tm[0]; }
            case "Timer.exps.TotalTime": { Map<String, double[]> m = timers.get(in); double[] tm = m == null ? null : m.get(beh + "|" + s(a[0]).toLowerCase()); return tm == null ? 0.0 : tm[1]; }
            case "Timer.exps.Duration": { Map<String, double[]> m = timers.get(in); double[] tm = m == null ? null : m.get(beh + "|" + s(a[0]).toLowerCase()); return tm == null ? 0.0 : tm[2]; }
            case "Bullet.exps.Speed": { double[] st = bullet(in, beh); return st == null ? 0.0 : st[0]; }
            case "Bullet.exps.Acceleration": { double[] st = bullet(in, beh); return st == null ? 0.0 : st[8]; }
            case "Bullet.exps.AngleOfMotion": { double[] st = bullet(in, beh); return st == null ? 0.0 : Math.toDegrees(st[6]); }
            case "Bullet.exps.DistanceTravelled": { double[] st = bullet(in, beh); return st == null ? 0.0 : st[7]; }
            case "Turret.exps.TargetUID": { double[] st = turretState(in, beh); return st == null || st[9] < 0 ? -1.0 : st[9]; }
            case "Turret.exps.Range": { double[] st = turretState(in, beh); return st == null ? 0.0 : st[0]; }
            case "Turret.exps.RateOfFire": { double[] st = turretState(in, beh); return st == null ? 0.0 : st[1]; }
            case "Turret.exps.RotateSpeed": { double[] st = turretState(in, beh); return st == null ? 0.0 : st[3]; }
            case "Rotate.exps.Speed": { double[] st = rotateState(in, beh); return st == null ? 0.0 : Math.toDegrees(st[0]); }
            case "Rotate.exps.Acceleration": { double[] st = rotateState(in, beh); return st == null ? 0.0 : Math.toDegrees(st[1]); }
            case "Sin.exps.CyclePosition": { double[] st = sinState(in, beh); return st == null ? 0.0 : st[5] / (Math.PI * 2.0); }
            case "Sin.exps.Period": { double[] st = sinState(in, beh); return st == null ? 0.0 : st[3]; }
            case "Sin.exps.Magnitude": { double[] st = sinState(in, beh); return st == null ? 0.0 : ((int) st[1] == 5 ? Math.toDegrees(st[4]) : st[4]); }
            case "Sin.exps.Value": { double[] st = sinState(in, beh); return st == null ? 0.0 : sinWave((int) st[2], st[5]) * ((int) st[1] == 5 ? Math.toDegrees(st[4]) : st[4]); }
            default: break;
        }
        if (fn.endsWith(".exps.Count")) return (double) liveCount(t);
        if (fn.endsWith(".exps.PickedCount")) return (double) e.picked(t).size();
        if (in == null) { if (!fn.startsWith("Particles.") && !fn.endsWith("exps.X") && !fn.endsWith("exps.Y") && !fn.endsWith("exps.ImagePointX") && !fn.endsWith("exps.ImagePointY") && !fn.endsWith("exps.UID")) e.note("objexp(no instance) " + fn); return null; }
        if (fn.startsWith("Arr.")) { ArrS ar = arr(in); if (ar == null) return null;
            switch (fn) {
                case "Arr.exps.At": return ar.at(a.length > 0 ? i(a[0]) : 0, a.length > 1 ? i(a[1]) : 0, a.length > 2 ? i(a[2]) : 0);
                case "Arr.exps.Width": return (double) ar.cx; case "Arr.exps.Height": return (double) ar.cy; case "Arr.exps.Depth": return (double) ar.cz;
                case "Arr.exps.CurX": return (double) ar.curX; case "Arr.exps.CurY": return (double) ar.curY; case "Arr.exps.CurZ": return (double) ar.curZ;
                case "Arr.exps.CurValue": return ar.at(ar.curX, ar.curY, ar.curZ);
                case "Arr.exps.IndexOf": { for (int x = 0; x < ar.cx; x++) if (Values.cmp(ar.at(x, 0, 0), 0, a[0])) return (double) x; return -1.0; }
                default: break; } }
        if (fn.equals("Dictionary.exps.Get")) { Object v = dict(in).get(s(a[0])); return v == null ? (Object) 0.0 : v; }
        String name = fn.substring(fn.indexOf("exps.") + 5);
        switch (name) {
            case "X": return in.x; case "Y": return in.y; case "Width": return in.w; case "Height": return in.h;
            case "Angle": return Math.toDegrees(in.angle); case "UID": return (double) in.uid; case "Opacity": return in.opacity * 100;
            case "LayerName": return in.layer == null ? "" : in.layer.name; case "LayerIndex": return (double) e.layout.layers.indexOf(in.layer);
            case "AnimationFrame": return (double) in.frame; case "AnimationName": return in.anim == null ? "" : in.anim;
            case "ImagePointX": return imagePoint(in, a.length > 0 ? a[0] : (Object) 0.0, true); case "ImagePointY": return imagePoint(in, a.length > 0 ? a[0] : (Object) 0.0, false);
            case "Text": return in.text == null ? "" : in.text;
            case "TextWidth": return TextLayout.estimate(in)[0];
            case "TextHeight": return TextLayout.estimate(in)[1];
            case "ParticleCount": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : (double) ps.count; }
            case "Rate": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.rate; }
            case "SprayCone": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : Math.toDegrees(ps.sprayCone); }
            case "InitSpeed": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.initSpeed; }
            case "InitSize": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.initSize; }
            case "InitOpacity": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.initOpacity * 100.0; }
            case "InitGrowRate": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.growRate; }
            case "XRandom": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.xRandom; }
            case "YRandom": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.yRandom; }
            case "InitSpeedRandom": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.speedRandom; }
            case "InitSizeRandom": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.sizeRandom; }
            case "InitGrowRandom": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.growRandom; }
            case "ParticleAcceleration": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.acc; }
            case "Gravity": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.g; }
            case "ParticleAngleRandom": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.lifeAngleRandom; }
            case "ParticleSpeedRandom": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.lifeSpeedRandom; }
            case "ParticleOpacityRandom": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.lifeOpacityRandom; }
            case "Timeout": { GameData.ParticleSystem ps = particles(in); return ps == null ? 0.0 : ps.timeout; }
            default: e.note("objexp " + fn); return null;
        }
    }

    // =================================================================== loops, timers, xml
    private GameData.Layer findLayer(Object ref) {
        if (e.layout == null) return null;
        if (ref instanceof String) {
            String nm = (String) ref;
            for (GameData.Layer l : e.layout.layers) if (l.name.equalsIgnoreCase(nm)) return l;
        }
        int idx = i(ref);
        return idx >= 0 && idx < e.layout.layers.size() ? e.layout.layers.get(idx) : null;
    }
    /** Timer entry: [current, total, duration, regular(0/1)], exact match to c2runtime.js tick/tick2. */
    private void timerTick(double dt) {
        if (timers.isEmpty() || dt == 0) return;
        for (Map.Entry<GameData.Inst, Map<String, double[]>> en : timers.entrySet()) {
            if (en.getKey().dead) continue;
            for (double[] t : en.getValue().values()) { t[0] += dt; t[1] += dt; }
        }
    }
    private void timerTick2() {
        if (timers.isEmpty()) return;
        for (Iterator<Map.Entry<GameData.Inst, Map<String, double[]>>> oit = timers.entrySet().iterator(); oit.hasNext();) {
            Map.Entry<GameData.Inst, Map<String, double[]>> en = oit.next();
            if (en.getKey().dead) { oit.remove(); continue; }
            for (Iterator<Map.Entry<String, double[]>> it = en.getValue().entrySet().iterator(); it.hasNext();) {
                double[] t = it.next().getValue();
                if (t[0] >= t[2]) {
                    if (t[3] != 0) t[0] -= Math.max(t[2], 0.001);
                    else it.remove();
                }
            }
        }
    }
    private boolean timerFired(GameData.Inst in, String beh, String tag) {
        if (in == null) return false;
        Map<String, double[]> m = timers.get(in); if (m == null) return false;
        double[] t = m.get(beh + "|" + tag.toLowerCase());
        return t != null && t[0] >= t[2];
    }

    /** Creates the iterator for a looping condition (the engine drives it). */
    public Engine.Loop loop(final String fn, final Cnd c) {
        final Object[] a = e.evalParams(c.params, c.objType);
        switch (fn) {
            case "system.cnds.Repeat": { final int count = i(a[0]); return new Engine.Loop() { public boolean next() { return ++index < count; } }; }
            case "system.cnds.For": { final int from = i(a[1]), to = i(a[2]); final String nm = s(a[0]);
                return new Engine.Loop() { { name = nm; index = from - 1; } public boolean next() { return ++index <= to; } }; }
            case "system.cnds.While": return new Engine.Loop() { public boolean next() { index++; return true; } };
            case "system.cnds.ForEach": case "system.cnds.ForEachOrdered": {
                final GameData.Type t = e.data.types.get(i(a[0]));
                final List<GameData.Inst> items = e.picked(t);
                if (fn.endsWith("Ordered")) {
                    final Map<GameData.Inst, Double> key = new IdentityHashMap<GameData.Inst, Double>();
                    for (GameData.Inst x : items) { t.solAll = false; t.sol = new ArrayList<GameData.Inst>(Collections.singletonList(x)); e.ownerType = t.index; e.solIndex = 0; key.put(x, n(e.eval(c.params.get(1).expr))); }
                    final boolean desc = i(a[2]) == 1;
                    Collections.sort(items, new Comparator<GameData.Inst>() { public int compare(GameData.Inst p, GameData.Inst q) { int r = Double.compare(key.get(p), key.get(q)); return desc ? -r : r; } });
                }
                return new Engine.Loop() { public boolean next() { if (++index >= items.size()) return false; t.solAll = false; t.sol = new ArrayList<GameData.Inst>(Collections.singletonList(items.get(index))); if (t.container != null) e.syncContainer(t); return true; } };
            }
            case "Arr.cnds.ArrForEach": {
                final GameData.Inst ai = first(e.data.types.get(c.objType)); final ArrS ar = arr(ai); final int dims = i(a[0]);
                if (ar == null) return new Engine.Loop() { public boolean next() { return false; } };
                final int ny = dims >= 1 ? ar.cy : 1, nz = dims >= 2 ? ar.cz : 1, total = ar.cx * ny * nz;
                return new Engine.Loop() { public boolean next() { if (++index >= total) return false; ar.curX = index / (ny * nz); ar.curY = (index / nz) % ny; ar.curZ = index % nz; return true; } };
            }
            case "XML.cnds.ForEach": {
                final List<org.w3c.dom.Node> nodes = xmlNodes(s(a[0]));
                return new Engine.Loop() {
                    public boolean next() { if (++index >= nodes.size()) return false; xmlStack.push(nodes.get(index)); return true; }
                    public void iterEnd() { if (!xmlStack.isEmpty()) xmlStack.pop(); } };
            }
            default: return null;
        }
    }
    private javax.xml.xpath.XPath xp;
    private final Map<String, javax.xml.xpath.XPathExpression> xpCache = new HashMap<String, javax.xml.xpath.XPathExpression>();
    private javax.xml.xpath.XPathExpression xpath(String expr) throws Exception {
        javax.xml.xpath.XPathExpression x = xpCache.get(expr);
        if (x == null) { if (xp == null) xp = javax.xml.xpath.XPathFactory.newInstance().newXPath(); x = xp.compile(expr); xpCache.put(expr, x); }
        return x;
    }
    /** Very small XPath subset (a/b, /a/b, @attr, text(), .) evaluated directly on the DOM: the JDK XPath engine is ~100x slower. Returns null if unsupported. */
    private List<org.w3c.dom.Node> fastPath(String expr, org.w3c.dom.Node ctx) {
        if (expr.indexOf('[') >= 0 || expr.indexOf('*') >= 0 || expr.indexOf("//") >= 0 || expr.indexOf('(') != expr.lastIndexOf('(') || expr.indexOf('|') >= 0 || expr.indexOf("..") >= 0) return null;
        List<org.w3c.dom.Node> cur = new ArrayList<org.w3c.dom.Node>();
        String[] steps = expr.split("/");
        int from = 0;
        if (expr.startsWith("/")) { cur.add(xmlDoc); from = 1; } else cur.add(ctx);
        for (int k = from; k < steps.length; k++) {
            String st = steps[k]; if (st.length() == 0 || st.equals(".")) continue;
            List<org.w3c.dom.Node> nx = new ArrayList<org.w3c.dom.Node>();
            for (org.w3c.dom.Node n : cur) {
                if (st.equals("text()")) { for (org.w3c.dom.Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) if (c.getNodeType() == org.w3c.dom.Node.TEXT_NODE || c.getNodeType() == org.w3c.dom.Node.CDATA_SECTION_NODE) nx.add(c); }
                else if (st.charAt(0) == '@') { org.w3c.dom.NamedNodeMap m = n.getAttributes(); org.w3c.dom.Node at = m == null ? null : m.getNamedItem(st.substring(1)); if (at != null) nx.add(at); }
                else if (st.indexOf('(') >= 0 || st.indexOf('=') >= 0 || st.indexOf(':') >= 0) return null;
                else for (org.w3c.dom.Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) if (c.getNodeType() == org.w3c.dom.Node.ELEMENT_NODE && c.getNodeName().equals(st)) nx.add(c);
            }
            cur = nx;
        }
        return cur;
    }
    private org.w3c.dom.Node xmlContext() { return xmlStack.isEmpty() ? (xmlDoc == null ? null : xmlDoc.getDocumentElement()) : xmlStack.peek(); }
    private List<org.w3c.dom.Node> xmlNodes(String xpath) {
        List<org.w3c.dom.Node> r = new ArrayList<org.w3c.dom.Node>(); org.w3c.dom.Node ctx = xmlContext(); if (ctx == null) return r;
        List<org.w3c.dom.Node> fast = fastPath(xpath, ctx); if (fast != null) return fast;
        try { org.w3c.dom.NodeList l = (org.w3c.dom.NodeList) xpath(xpath).evaluate(ctx, javax.xml.xpath.XPathConstants.NODESET);
              for (int k = 0; k < l.getLength(); k++) r.add(l.item(k)); } catch (Exception ex) { /* bad xpath -> no nodes */ }
        return r;
    }
    private String xmlString(String xpath) {
        org.w3c.dom.Node ctx = xmlContext(); if (ctx == null) return "";
        List<org.w3c.dom.Node> fast = fastPath(xpath, ctx); if (fast != null) { if (fast.isEmpty()) return ""; String v = fast.get(0).getNodeValue(); return v == null ? "" : v; }
        try { org.w3c.dom.Node r = (org.w3c.dom.Node) xpath(xpath).evaluate(ctx, javax.xml.xpath.XPathConstants.NODE);
              return r == null || r.getNodeValue() == null ? "" : r.getNodeValue(); } catch (Exception ex) { return ""; }
    }

    /** World position of an image point (index 1.., or name; 0 = origin), exactly like the original runtime. */
    double imagePoint(GameData.Inst in, Object imgpt, boolean getX) {
        GameData.Frame f = frame(in);
        if (f == null) return getX ? in.x : in.y;
        int idx = -1;
        if (imgpt instanceof String) { for (int k = 0; k < f.pts.size(); k++) if (((String) f.pts.get(k)[0]).equalsIgnoreCase((String) imgpt)) idx = k; }
        else idx = (int) Math.floor(n(imgpt) - 1);
        if (idx < 0 || idx >= f.pts.size()) return getX ? in.x : in.y;
        double x = ((Double) f.pts.get(idx)[1] - f.hx) * in.w, y = ((Double) f.pts.get(idx)[2] - f.hy) * in.h;
        double ca = Math.cos(in.angle), sa = Math.sin(in.angle);
        double xt = x * ca - y * sa; y = y * ca + x * sa; x = xt;
        return getX ? in.x + x : in.y + y;
    }

    // =================================================================== behaviours
    private int liveCount(GameData.Type t) { int c = 0; for (GameData.Inst x : t.live) if (!x.dead) c++; return c; }
    private GameData.Inst first(GameData.Type t) { return e.pickFirst(t); }
    private GameData.Frame frame(GameData.Inst in) {
        List<GameData.Frame> fr = in.anim != null && in.type.anims.containsKey(in.anim) ? in.type.anims.get(in.anim) : in.type.firstAnim;
        return fr == null || fr.isEmpty() ? null : fr.get(Math.max(0, Math.min(in.frame, fr.size() - 1)));
    }
    /** Updates sprite size (preserving scale & mirror sign) and hotspot when its animation frame changes, matching Construct 2. */
    private static void applyFrameChange(GameData.Inst in, GameData.Frame oldF, GameData.Frame newF) {
        if (newF == null) return;
        if (oldF != null && oldF != newF) {
            if (oldF.w > 0 && newF.w > 0 && oldF.w != newF.w && in.w != 0) in.w = (in.w / oldF.w) * newF.w;
            if (oldF.h > 0 && newF.h > 0 && oldF.h != newF.h && in.h != 0) in.h = (in.h / oldF.h) * newF.h;
        }
        in.hx = newF.hx;
        in.hy = newF.hy;
    }
    /** Bullet state: [0=speed, 1=initAccel, 2=gravity, 3=bounceOffSolids, 4=setAngle, 5=enabled, 6=angleOfMotion, 7=travelled, 8=accel, 9=lastKnownAngle]. */
    private double[] bullet(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 10) {
            int origLen = p.length;
            double[] q = Arrays.copyOf(p, 10);
            if (origLen < 7) q[6] = in.angle;
            if (origLen < 9) q[8] = origLen > 1 ? p[1] : 0;
            q[9] = in.angle;
            in.beh.put(name, q); p = q;
        }
        return p;
    }
    private void syncBulletAngles(GameData.Inst in) {
        for (int b = 0; b < in.type.bk.length; b++) {
            if (in.type.bk[b] == Engine.K_BULLET) {
                double[] bst = bullet(in, in.type.behaviors.get(b));
                if (bst != null && bst[4] != 0) { bst[6] = in.angle; bst[9] = in.angle; }
            }
        }
    }
    /** Turret state: [0=range, 1=rof, 2=rotate, 3=rotSpeed(deg/s), 4=targetMode(0=first,1=nearest), 5=predictive, 6=projSpeed, 7=cells, 8=enabled, 9=targetUid, 10=lastTX, 11=lastTY, 12=shootTimer, 13=hasPrevT]. */
    private double[] turretState(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 14) {
            int origLen = p.length;
            double[] q = Arrays.copyOf(p, 14);
            if (origLen < 9) q[8] = 1;
            q[9] = -1;
            in.beh.put(name, q); p = q;
        }
        return p;
    }
    private List<GameData.Type> defaultAnimalLosObs;
    /** Wolves (t468) and dogs (t894) must have unobstructed LineOfSight to acquire or track a Turret target through walls. */
    private boolean turretHasLOS(GameData.Inst in, GameData.Inst target) {
        int ti = in.type.index;
        if (ti != 468 && ti != 894) return true;
        List<GameData.Type> obs = losObstacles.get(ti + "|LineOfSight");
        if (obs == null || obs.isEmpty()) {
            if (defaultAnimalLosObs == null) {
                defaultAnimalLosObs = new ArrayList<GameData.Type>(2);
                if (e.data.types.size() > 927) defaultAnimalLosObs.add(e.data.types.get(927));
                if (e.data.types.size() > 339) defaultAnimalLosObs.add(e.data.types.get(339));
            }
            obs = defaultAnimalLosObs;
        }
        return hasClearRay(in.x, in.y, target.x, target.y, in, target, 1, obs);
    }
    private void turretTick(GameData.Inst in, String name, double dt) {
        if (e.layout != null && e.layout.name.equals("Map") && in.y < -400) return;
        double[] st = turretState(in, name);
        if (st == null) return;
        if (st[8] == 0) {
            if (st[9] >= 0) { st[9] = -1; st[13] = 0; }
            return;
        }
        double range = st[0], r2 = range * range;
        GameData.Inst cur = st[9] >= 0 ? e.byUid((int) st[9]) : null;
        if (cur != null && (cur.dead || (cur.x - in.x) * (cur.x - in.x) + (cur.y - in.y) * (cur.y - in.y) > r2 || !turretHasLOS(in, cur))) {
            cur = null; st[9] = -1; st[13] = 0;
        }
        List<GameData.Type> tlist = turretTargets.get(in.type.index + "|" + name);
        boolean nearestMode = (int) st[4] == 1;
        if (tlist != null && !tlist.isEmpty() && (cur == null || nearestMode)) {
            GameData.Inst best = cur;
            double bestD2 = cur != null ? (cur.x - in.x) * (cur.x - in.x) + (cur.y - in.y) * (cur.y - in.y) : r2 + 1.0;
            outer:
            for (int ti = 0; ti < tlist.size(); ti++) {
                GameData.Type tt = tlist.get(ti);
                for (int k = 0, n = tt.live.size(); k < n; k++) {
                    GameData.Inst cand = tt.live.get(k);
                    if (cand.dead || cand == in) continue;
                    double dx = cand.x - in.x, dy = cand.y - in.y, d2 = dx * dx + dy * dy;
                    if (d2 > r2) continue;
                    if (!turretHasLOS(in, cand)) continue;
                    if (!nearestMode) { best = cand; break outer; }
                    if (d2 < bestD2) { bestD2 = d2; best = cand; }
                }
            }
            if (best != cur) {
                cur = best;
                if (cur != null) {
                    st[9] = cur.uid; st[10] = cur.x; st[11] = cur.y; st[13] = 1;
                    e.fire(in.type.index, "Turret.cnds.OnTargetAcquired", in);
                } else {
                    st[9] = -1; st[13] = 0;
                }
            }
        }
        if (cur != null && !cur.dead) {
            double tx = cur.x, ty = cur.y;
            if (st[5] != 0 && st[6] > 1.0 && st[13] != 0 && dt > 1e-4) {
                double dx = cur.x - in.x, dy = cur.y - in.y;
                double dist = Math.hypot(dx, dy);
                if (dist > 45.0) {
                    double vx = (cur.x - st[10]) / dt, vy = (cur.y - st[11]) / dt;
                    double s = st[6];
                    double v2 = vx * vx + vy * vy;
                    // Exact Construct 2 quadratic intercept: only lead when projectile/chaser speed exceeds target speed
                    if (v2 > 1.0 && v2 < 640000.0 && s * s > v2) {
                        double a = v2 - s * s;
                        double b = 2.0 * (dx * vx + dy * vy);
                        double c = dx * dx + dy * dy;
                        double disc = b * b - 4.0 * a * c;
                        if (disc >= 0) {
                            double sq = Math.sqrt(disc);
                            double t1 = (-b - sq) / (2.0 * a), t2 = (-b + sq) / (2.0 * a);
                            double tLead = (t1 > 0 && t2 > 0) ? Math.min(t1, t2) : (t1 > 0 ? t1 : t2);
                            if (tLead > 0) {
                                double blend = Math.min(1.0, (dist - 45.0) / 60.0);
                                double lead = Math.min(0.45, tLead) * blend;
                                tx = cur.x + vx * lead; ty = cur.y + vy * lead;
                            }
                        }
                    }
                }
            }
            st[10] = cur.x; st[11] = cur.y; st[13] = 1;
            if (st[2] != 0) {
                double[] fmem = e.isZombieEye(in.type.index) ? zedSteer.get(in.uid) : null;
                double want = (fmem != null && e.time < fmem[1]) ? fmem[0] : Math.atan2(ty - in.y, tx - in.x);
                double diff = Math.atan2(Math.sin(want - in.angle), Math.cos(want - in.angle));
                double maxStep = Math.toRadians(st[3]) * dt;
                if (Math.abs(diff) <= maxStep) in.angle = want;
                else in.angle += (diff > 0 ? maxStep : -maxStep);
                syncBulletAngles(in);
            }
        }
    }
    /** Returns the live chase target of an actively pursuing zombie (from its Turret target, or player for screamer t709), or null when wandering/idle. */
    private GameData.Inst zombieChaseTarget(GameData.Inst in, String bulletName) {
        if (!"attack".equals(bulletName)) return null;
        double[] ts = in.beh.get("Turret");
        if (ts != null && ts.length > 9 && ts[8] != 0 && ts[9] >= 0) {
            GameData.Inst tgt = e.byUid((int) ts[9]);
            if (tgt != null && !tgt.dead) return tgt;
        }
        if (in.type.index == 709 && in.vars != null && in.vars.length > 0 && Values.num(in.vars[0]) != 0) {
            List<GameData.Inst> pbs = e.data.types.get(184).live;
            for (int k = 0; k < pbs.size(); k++) if (!pbs.get(k).dead) return pbs.get(k);
        }
        return null;
    }
    private boolean probeFree(GameData.Inst in, double x, double y) {
        double sx = in.x, sy = in.y;
        in.x = x; in.y = y;
        boolean ok = !solidHit(in);
        in.x = sx; in.y = sy;
        return ok;
    }
    /** Probes both tangent directions along an obstacle (up to 160px) to find the shortest open route around a fence, car, or building corner toward (tx, ty). */
    private double pickFlankAngle(GameData.Inst in, double ox, double oy, double tx, double ty, double want, boolean hitX, boolean hitY) {
        double a1, a2;
        if (hitX && !hitY) { a1 = Math.PI * 0.5; a2 = -Math.PI * 0.5; }
        else if (hitY && !hitX) { a1 = 0.0; a2 = Math.PI; }
        else { a1 = want + Math.PI * 0.5; a2 = want - Math.PI * 0.5; }
        double[] cand = { a1, a2 };
        double bestAng = a1;
        double bestScore = Double.MAX_VALUE;
        double wx = Math.cos(want), wy = Math.sin(want);
        for (int ci = 0; ci < 2; ci++) {
            double ang = cand[ci];
            double cx = Math.cos(ang), cy = Math.sin(ang);
            double score = 1e6;
            boolean blocked = false;
            int reached = 0;
            for (int step = 1; step <= 10; step++) {
                double px = ox + cx * (step * 16.0), py = oy + cy * (step * 16.0);
                if (!probeFree(in, px, py)) { blocked = true; break; }
                reached = step;
                // Check if turning back toward target from this probe point is clear (found open end of fence/wall!)
                if (probeFree(in, px + wx * 18.0, py + wy * 18.0) && probeFree(in, px + wx * 30.0, py + wy * 30.0)) {
                    score = step * 16.0 + Math.hypot(tx - px, ty - py);
                    break;
                }
            }
            if (score >= 1e6) {
                if (reached == 0) {
                    score = 1e9;
                } else {
                    double ex = ox + cx * (reached * 16.0), ey = oy + cy * (reached * 16.0);
                    score = (blocked ? 2000.0 : 500.0) + Math.hypot(tx - ex, ty - ey) - reached * 10.0;
                }
            }
            if (score < bestScore) { bestScore = score; bestAng = ang; }
        }
        return bestAng;
    }
    private static final double[] ZED_STEER_OFFS = {
        Math.PI * 0.25, -Math.PI * 0.25,
        Math.PI * 0.45, -Math.PI * 0.45,
        Math.PI * 0.65, -Math.PI * 0.65
    };
    private static boolean isObstacleAttacker(int ti) {
        return ti == 247 || ti == 270 || ti == 393 || ti == 848 || ti == 468;
    }
    private GameData.Inst findOverlappingDestructible(GameData.Inst in) {
        if (in == null || in.dead) return null;
        if (e.data.types.size() > 391) {
            List<GameData.Inst> tents = e.data.types.get(391).live;
            for (int k = 0, n = tents.size(); k < n; k++) {
                GameData.Inst t = tents.get(k);
                if (!t.dead && t.y > -400 && t.collisionsEnabled && overlaps(in, t)) return t;
            }
        }
        if (e.data.types.size() > 336) {
            List<GameData.Inst> cols = e.data.types.get(336).live;
            for (int k = 0, n = cols.size(); k < n; k++) {
                GameData.Inst col = cols.get(k);
                if (col.dead || col.frame != 25 || col.y < -400 || !col.collisionsEnabled) continue;
                if (col.vars != null && col.vars.length > 0 && overlaps(in, col)) {
                    GameData.Inst bar = e.byUid((int) Values.num(col.vars[0]));
                    if (bar != null && !bar.dead && bar.type.index == 560 && !"broken".equals(bar.anim)) return bar;
                }
            }
        }
        return null;
    }
    private void tryRegisterObstacleHit(GameData.Inst attacker, GameData.Inst target) {
        if (attacker == null || target == null || attacker.dead || target.dead) return;
        long key = ((long) attacker.uid << 32) | (target.uid & 0xffffffffL);
        Double nextT = obstacleHitCd.get(key);
        if (nextT != null && e.time < nextT) return;
        obstacleHitCd.put(key, e.time + 0.70);
        prevPairs.remove(key);
        prevPairs.remove(((long) target.uid << 32) | (attacker.uid & 0xffffffffL));
        registerCollision(attacker, target);
    }
    private void bulletTick(GameData.Inst in, String name, double dt) {
        if (e.layout != null && e.layout.name.equals("Map") && in.y < -400) return;
        double[] st = bullet(in, name);
        if (st == null) return;
        if (st[4] != 0 && in.angle != st[9]) { st[6] = in.angle; st[9] = in.angle; }
        if (st[5] == 0) return;
        // Enemy melee swings (t195 where owner v1 != player t172) stay strictly close-range instead of lunging 30+ px forward
        if (in.type.index == 195 && in.vars.length > 1) {
            int ownerUid = (int) Values.num(in.vars[1]);
            GameData.Inst pcb = e.data.types.get(172).live.isEmpty() ? null : e.data.types.get(172).live.get(0);
            if (pcb != null && ownerUid > 0 && ownerUid != pcb.uid) {
                if (st[0] > 45.0) st[0] = 45.0;
                if (st[7] >= 10.0) { e.destroy(in); return; }
            }
        }
        if (st[8] != 0) st[0] += st[8] * dt;
        if (st[2] != 0) {
            double vx = Math.cos(st[6]) * st[0], vy = Math.sin(st[6]) * st[0] + st[2] * dt;
            st[0] = Math.hypot(vx, vy);
            st[6] = Math.atan2(vy, vx);
            if (st[4] != 0) { in.angle = st[6]; st[9] = in.angle; }
        }
        double d = st[0] * dt;
        if (d == 0) return;
        boolean zedOutdoor = e.isZombieEye(in.type.index) && e.layout != null && e.layout.name.equals("Map");
        boolean canDamageObs = isObstacleAttacker(in.type.index) && e.layout != null && e.layout.name.equals("Map");
        boolean bounceSolids = (st[3] != 0 || zedOutdoor) && !e.solidTypes.isEmpty();
        if (!bounceSolids) {
            in.x += Math.cos(st[6]) * d;
            in.y += Math.sin(st[6]) * d;
            st[7] += Math.abs(d);
            if (in.type.isSolid) markSolidGridDirty();
            return;
        }
        GameData.Inst chaseTarget = zedOutdoor ? zombieChaseTarget(in, name) : null;
        if (solidHit(in)) {
            if (canDamageObs) {
                GameData.Inst obs = findOverlappingDestructible(in);
                if (obs != null) tryRegisterObstacleHit(in, obs);
            }
            pushOutSolidNearest(in, 24);
        }
        int steps = Math.max(1, Math.min(6, (int) Math.ceil(Math.abs(d) / 8.0)));
        double sd = d / steps;
        if (chaseTarget != null) {
            double want = Math.atan2(chaseTarget.y - in.y, chaseTarget.x - in.x);
            double[] mem = zedSteer.get(in.uid);
            // If currently flanking around a fence/wall/building, check if direct route toward target is now completely clear
            if (mem != null && e.time < mem[1]) {
                double distT = Math.hypot(chaseTarget.x - in.x, chaseTarget.y - in.y);
                double p1 = Math.min(7.0, distT), p2 = Math.min(15.0, distT), p3 = Math.min(24.0, distT);
                if (probeFree(in, in.x + Math.cos(want) * p1, in.y + Math.sin(want) * p1)
                        && probeFree(in, in.x + Math.cos(want) * p2, in.y + Math.sin(want) * p2)
                        && probeFree(in, in.x + Math.cos(want) * p3, in.y + Math.sin(want) * p3)) {
                    zedSteer.remove(in.uid);
                    mem = null;
                    in.angle = want; st[6] = want; st[9] = want;
                }
            } else if (mem != null) {
                zedSteer.remove(in.uid);
                mem = null;
                in.angle = want; st[6] = want; st[9] = want;
            }
            for (int s = 0; s < steps; s++) {
                double ox = in.x, oy = in.y;
                double moveAng = (mem != null) ? mem[0] : st[6];
                double dx = Math.cos(moveAng) * sd, dy = Math.sin(moveAng) * sd;
                in.x = ox + dx; in.y = oy + dy;
                if (!solidHit(in)) {
                    st[7] += Math.abs(sd);
                    if (mem != null) { in.angle = moveAng; st[6] = moveAng; st[9] = moveAng; }
                    continue;
                }
                if (canDamageObs) {
                    GameData.Inst obs = findOverlappingDestructible(in);
                    if (obs != null) {
                        tryRegisterObstacleHit(in, obs);
                        if (obs == chaseTarget) {
                            in.x = ox; in.y = oy;
                            zedSteer.remove(in.uid);
                            double face = Math.atan2(obs.y - oy, obs.x - ox);
                            in.angle = face; st[6] = face; st[9] = face;
                            break;
                        }
                    }
                }
                // Blocked! Probe both tangent sides around the fence/wall/building to decisively flank the nearest open end
                in.x = ox + dx; in.y = oy; boolean hitX = solidHit(in);
                in.x = ox; in.y = oy + dy; boolean hitY = solidHit(in);
                in.x = ox; in.y = oy;
                want = Math.atan2(chaseTarget.y - oy, chaseTarget.x - ox);
                double flank = pickFlankAngle(in, ox, oy, chaseTarget.x, chaseTarget.y, want, hitX, hitY);
                in.x = ox + Math.cos(flank) * sd; in.y = oy + Math.sin(flank) * sd;
                boolean moved = !solidHit(in);
                if (!moved) {
                    for (int oi = 0; oi < ZED_STEER_OFFS.length; oi++) {
                        double a = want + ZED_STEER_OFFS[oi];
                        in.x = ox + Math.cos(a) * sd; in.y = oy + Math.sin(a) * sd;
                        if (!solidHit(in)) { flank = a; moved = true; break; }
                    }
                    if (!moved) { in.x = ox; in.y = oy; }
                }
                if (moved) {
                    st[7] += Math.abs(sd);
                    mem = new double[]{ flank, e.time + 1.25 };
                    zedSteer.put(in.uid, mem);
                    in.angle = flank; st[6] = flank; st[9] = flank;
                } else {
                    zedSteer.remove(in.uid);
                    mem = null;
                    break;
                }
            }
            return;
        }
        for (int s = 0; s < steps; s++) {
            double ox = in.x, oy = in.y;
            double dx = Math.cos(st[6]) * sd, dy = Math.sin(st[6]) * sd;
            in.x = ox + dx; in.y = oy + dy;
            if (!solidHit(in)) {
                st[7] += Math.abs(sd);
                continue;
            }
            if (canDamageObs) {
                GameData.Inst obs = findOverlappingDestructible(in);
                if (obs != null) {
                    tryRegisterObstacleHit(in, obs);
                    in.x = ox; in.y = oy;
                    double face = Math.atan2(obs.y - oy, obs.x - ox);
                    in.angle = face; st[6] = face; st[9] = face;
                    break;
                }
            }
            in.x = ox + dx; in.y = oy; boolean hitX = solidHit(in);
            in.x = ox; in.y = oy + dy; boolean hitY = solidHit(in);
            if (hitX && !hitY) {
                in.x = ox; in.y = oy + dy;
                st[6] = Math.atan2(Math.sin(st[6]), -Math.cos(st[6]));
            } else if (hitY && !hitX) {
                in.x = ox + dx; in.y = oy;
                st[6] = Math.atan2(-Math.sin(st[6]), Math.cos(st[6]));
            } else {
                in.x = ox; in.y = oy;
                double nx = 0, ny = 0;
                for (int dir = 0; dir < 8; dir++) {
                    in.x = ox + PUSH_DX[dir] * 5.0; in.y = oy + PUSH_DY[dir] * 5.0;
                    if (!solidHit(in)) { nx += PUSH_DX[dir]; ny += PUSH_DY[dir]; }
                }
                in.x = ox; in.y = oy;
                if (nx != 0 || ny != 0) {
                    double nLen = Math.hypot(nx, ny);
                    if (zedOutdoor && nLen > 1e-6) {
                        double tx = ox + (nx / nLen) * 3.0, ty = oy + (ny / nLen) * 3.0;
                        in.x = tx; in.y = ty;
                        if (solidHit(in)) { in.x = ox; in.y = oy; }
                    }
                    double nAng = Math.atan2(ny, nx);
                    st[6] = nAng * 2.0 - Math.PI - st[6];
                } else {
                    st[6] += Math.PI;
                }
            }
            if (st[4] != 0) { in.angle = st[6]; st[9] = in.angle; }
            break;
        }
    }
    private void bounceBulletOffType(GameData.Inst in, double[] st, GameData.Type ot) {
        if (in == null || st == null || ot == null || !in.collisionsEnabled) return;
        double[] mine = worldPoly(in);
        GameData.Inst hitObj = null;
        List<GameData.Inst> cand = ot.live;
        for (int k = 0, n = cand.size(); k < n; k++) {
            GameData.Inst o = cand.get(k);
            if (o.dead || o == in || !o.collisionsEnabled) continue;
            if (o.type.plugin == GameData.P_TILEMAP) {
                if (tilemapHit(in, o, mine)) { hitObj = o; break; }
            } else if (overlaps(in, o)) {
                hitObj = o; break;
            }
        }
        if (hitObj == null) return;
        double vx = Math.cos(st[6]), vy = Math.sin(st[6]);
        double ox = in.x, oy = in.y;
        for (int step = 1; step <= 16; step++) {
            in.x = ox - vx * step; in.y = oy - vy * step;
            boolean still = hitObj.type.plugin == GameData.P_TILEMAP ? tilemapHit(in, hitObj, worldPoly(in)) : overlaps(in, hitObj);
            if (!still) break;
        }
        double fx = in.x, fy = in.y;
        // For actively chasing zombies, push clear of the obstacle without flipping facing angle away from the 180-deg MainLook cone
        if (e.isZombieEye(in.type.index) && zombieChaseTarget(in, "attack") != null) {
            in.x = fx; in.y = fy;
            return;
        }
        in.x = fx + vx * 4.0; in.y = fy;
        boolean hitX = hitObj.type.plugin == GameData.P_TILEMAP ? tilemapHit(in, hitObj, worldPoly(in)) : overlaps(in, hitObj);
        in.x = fx; in.y = fy + vy * 4.0;
        boolean hitY = hitObj.type.plugin == GameData.P_TILEMAP ? tilemapHit(in, hitObj, worldPoly(in)) : overlaps(in, hitObj);
        in.x = fx; in.y = fy;
        if (hitX && !hitY) st[6] = Math.atan2(vy, -vx);
        else if (hitY && !hitX) st[6] = Math.atan2(-vy, vx);
        else st[6] += Math.PI;
        if (st[4] != 0) { in.angle = st[6]; st[9] = in.angle; }
    }
    /** EightDir state: [maxSpeed, accel, decel, dirs, setAngle, defaultControls, enabled, vx, vy, vectorSetThisTick, -, left, right, up, down]. */
    // =================================================================== Audio plugin
    private static final class Snd { long h; String tag; double base, px, py; GameData.Type objType; GameData.Inst obj; boolean positional, loop, muted; }
    private final List<Snd> sounds = new ArrayList<Snd>();
    private Snd lastSound;
    private int listenerType = -1; private double masterDb = 0; private boolean audioSilent;
    private final Set<String> mutedTags = new HashSet<String>();
    private static double dbToGain(double db) { return Math.pow(10, db / 20.0); }
    private static String audioFileName(Object raw) {
        if (raw instanceof List) { List<?> l = (List<?>) raw; if (!l.isEmpty()) return s(l.get(0)); }
        return s(raw);
    }
    /** Computes Construct 2 / Web Audio 3D distance attenuation and stereo pan [-1..+1] using data.js audio properties. */
    private void positionalGainPan(Snd s, double[] outGainPan) {
        GameData.Inst l = listenerType >= 0 ? first(e.data.types.get(listenerType)) : null;
        if (l == null) { outGainPan[0] = 1.0; outGainPan[1] = 0.0; return; }
        double px = s.obj != null && !s.obj.dead ? s.obj.x : s.px;
        double py = s.obj != null && !s.obj.dead ? s.obj.y : s.py;
        double[] ap = e.data.audioProps;
        int distModel = (ap != null && ap.length > 4) ? (int) ap[4] : 1;
        double lz = (ap != null && ap.length > 5 && ap[5] > 0) ? ap[5] : 600.0;
        double ref = (ap != null && ap.length > 6 && ap[6] > 0) ? ap[6] : 600.0;
        double max = (ap != null && ap.length > 7 && ap[7] > ref) ? ap[7] : 10000.0;
        double rolloff = (ap != null && ap.length > 8 && ap[8] >= 0) ? ap[8] : 10.0;
        double dx = px - l.x, dy = py - l.y;
        double d = Math.sqrt(dx * dx + dy * dy + lz * lz);
        double dc = Math.max(ref, Math.min(max, d));
        double atten;
        if (distModel == 0) { // Linear
            atten = Math.max(0.0, 1.0 - rolloff * (dc - ref) / Math.max(1.0, max - ref));
        } else if (distModel == 2) { // Exponential
            atten = Math.pow(dc / ref, -rolloff);
        } else { // Inverse (default in Mini DAYZ)
            atten = ref / (ref + rolloff * (dc - ref));
        }
        double pan = dx / Math.sqrt(dx * dx + lz * lz);
        outGainPan[0] = Math.max(0.0, Math.min(1.0, atten));
        outGainPan[1] = Math.max(-1.0, Math.min(1.0, pan));
    }
    void playSimpleSound(String name) { audioPlay(name, false, 0.0, "", null, 0, 0, false, 0); }
    void playSimpleSound(String name, double db) { audioPlay(name, false, db, "", null, 0, 0, false, 0); }
    private boolean isSoundMuted(Snd s) { return s.muted || (!s.tag.isEmpty() && mutedTags.contains(s.tag)); }
    private final double[] tmpAudioGP = new double[2];
    private void audioPlay(String name, boolean loop, double db, String tag, GameData.Type ot, double x, double y, boolean positional, double outerGainDb) {
        if (e.audio == null || name == null || name.isEmpty()) return;
        name = name.toLowerCase();
        if (name.equals("pad_open")) db -= 3.1; // 30% softer notebook/map open & close sound (10^(-3.1/20) ~= 0.70)
        Snd s = new Snd(); s.tag = tag == null ? "" : tag.toLowerCase(); s.base = dbToGain(db); s.loop = loop; s.positional = positional;
        if (positional) { s.objType = ot; s.obj = ot == null ? null : first(ot); s.px = x; s.py = y; if (ot != null && s.obj == null) return; }
        double g = s.base, pan = 0.0;
        if (positional) { positionalGainPan(s, tmpAudioGP); g = s.base * tmpAudioGP[0]; pan = tmpAudioGP[1]; }
        if (isSoundMuted(s)) g = 0.0;
        s.h = e.audio.play(name, loop, g, pan); if (s.h == 0) return;
        sounds.add(s);
        lastSound = s;
    }
    /** Called every tick: keeps positional sounds following their object with 3D attenuation + stereo panning and fires Audio: On ended. */
    void audioTick() {
        if (e.audio == null || sounds.isEmpty()) return;
        for (int k = sounds.size() - 1; k >= 0; k--) {
            Snd s = sounds.get(k);
            if (!e.audio.isPlaying(s.h)) {
                sounds.remove(k);
                if (lastSound == s) lastSound = null;
                if (!s.tag.isEmpty()) e.fire(typeOfAudio(), "Audio.cnds.OnEnded", null, s.tag);
                continue;
            }
            if (s.positional && !isSoundMuted(s)) {
                positionalGainPan(s, tmpAudioGP);
                e.audio.setGainPan(s.h, s.base * tmpAudioGP[0], tmpAudioGP[1]);
            }
        }
    }
    private int typeOfAudio() { return e.typeOfPlugin(PL_AUDIO); }
    private boolean audioIsTagPlaying(String tag) { tag = tag.toLowerCase(); for (Snd s : sounds) if (s.tag.equals(tag) && e.audio != null && e.audio.isPlaying(s.h)) return true; return false; }
    private void audioApplyOp(Snd s, int op, double v) {
        switch (op) {
            case 0: e.audio.stop(s.h); sounds.remove(s); if (lastSound == s) lastSound = null; break;
            case 1: e.audio.setRate(s.h, v); break;
            case 2: e.audio.pause(s.h, v != 0); break;
            case 3:
                s.muted = (v != 0);
                if (isSoundMuted(s)) e.audio.setGain(s.h, 0);
                else if (s.positional) { positionalGainPan(s, tmpAudioGP); e.audio.setGainPan(s.h, s.base * tmpAudioGP[0], tmpAudioGP[1]); }
                else e.audio.setGainPan(s.h, s.base, 0.0);
                break;
            default: break;
        }
    }
    private void audioForTag(String tag, int op, double v) {
        if (e.audio == null) return;
        tag = tag == null ? "" : tag.toLowerCase();
        if (tag.isEmpty()) {
            if (lastSound != null && sounds.contains(lastSound)) audioApplyOp(lastSound, op, v);
            return;
        }
        for (int k = sounds.size() - 1; k >= 0; k--) {
            Snd s = sounds.get(k);
            if (!s.tag.equals(tag)) continue;
            audioApplyOp(s, op, v);
        }
    }

    // ---- Car behaviour (properties: max speed, acceleration, deceleration, steer speed, drift recover, friction, set angle, default controls, enabled)
    static final int C_S = 9, C_A = 10, C_M = 11, C_L = 12, C_R = 13, C_U = 14, C_D = 15, C_IGN = 16, C_LASTA = 17, C_LEN = 18;
    private double[] car(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < C_LEN) { double[] q = new double[C_LEN]; System.arraycopy(p, 0, q, 0, Math.min(p.length, 9)); q[3] = Math.toRadians(q[3]); q[4] = Math.toRadians(q[4]); q[C_A] = in.angle; q[C_M] = in.angle; q[C_LASTA] = in.angle; in.beh.put(name, q); p = q; }
        return p;
    }
    private static double clampAngle(double a) { a = a % (Math.PI * 2); return a < 0 ? a + Math.PI * 2 : a; }
    private static double angleDiff(double a, double b) { double d = Math.abs(clampAngle(a) - clampAngle(b)); return d > Math.PI ? Math.PI * 2 - d : d; }
    /** Exact Construct 2 cr.angleClockwise(a1, a2): true when rotating from a2 toward a1 is clockwise (increasing angle). */
    private static boolean angleClockwise(double a1, double a2) { return Math.cos(a1) * Math.sin(a2) - Math.sin(a1) * Math.cos(a2) <= 0.0; }
    /** Returns the smashable fence/dumpster/bench/barricade owner sprite if solid s is its t336 collider; otherwise null. */
    private GameData.Inst smashableOwner(GameData.Inst s) {
        if (s == null || s.type.index != 336 || s.vars == null || s.vars.length == 0) return null;
        int ouid = (int) Values.num(s.vars[0]);
        if (ouid <= 0) return null;
        GameData.Inst owner = e.byUid(ouid);
        if (owner == null || owner.dead) return null;
        int oti = owner.type.index;
        return (oti == 310 || oti == 305 || oti == 306 || oti == 560) ? owner : null;
    }
    /** Probes 16 directions around (in.x, in.y) to estimate the outward solid surface normal for smooth wall deflection. */
    private double[] estimateSolidNormal(GameData.Inst in, double fallbackNx, double fallbackNy) {
        double ox = in.x, oy = in.y, nx = 0.0, ny = 0.0;
        for (int k = 0; k < 16; k++) {
            double ang = k * (Math.PI * 2.0 / 16.0);
            double cx = Math.cos(ang), cy = Math.sin(ang);
            in.x = ox + cx * 6.0; in.y = oy + cy * 6.0;
            if (!solidHit(in)) { nx += cx; ny += cy; }
            in.x = ox + cx * 14.0; in.y = oy + cy * 14.0;
            if (!solidHit(in)) { nx += cx * 0.6; ny += cy * 0.6; }
        }
        in.x = ox; in.y = oy;
        double len = Math.hypot(nx, ny);
        if (len > 1e-4) return new double[]{ nx / len, ny / len };
        double fl = Math.hypot(fallbackNx, fallbackNy);
        return fl > 1e-4 ? new double[]{ fallbackNx / fl, fallbackNy / fl } : new double[]{ 0.0, -1.0 };
    }
    /** Pushes an overlapping instance out of solids along unit direction (dx, dy) up to maxDist pixels. */
    private boolean pushOutSolidDir(GameData.Inst in, double dx, double dy, int maxDist) {
        if (e.solidTypes.isEmpty() || !solidHit(in)) return true;
        double ox = in.x, oy = in.y;
        for (int dist = 1; dist <= maxDist; dist++) {
            in.x = ox + dx * dist; in.y = oy + dy * dist;
            if (!solidHit(in)) return true;
        }
        in.x = ox; in.y = oy;
        return false;
    }
    private void carTick(GameData.Inst in, String name, double dt) {
        double[] c = car(in, name); if (c == null) return;
        boolean left = c[C_L] != 0, right = c[C_R] != 0, up = c[C_U] != 0, down = c[C_D] != 0;
        c[C_L] = c[C_R] = c[C_U] = c[C_D] = 0;
        if (c[8] == 0) return;                                                                 // disabled
        boolean setAngle = c[6] == 1;
        if (setAngle && in.angle != c[C_LASTA]) { c[C_A] = in.angle; c[C_M] = in.angle; c[C_LASTA] = in.angle; }
        boolean hasSolids = !e.solidTypes.isEmpty();
        if (hasSolids) {
            GameData.Inst initHit = solidHitInst(in);
            if (initHit != null) {
                registerCollision(in, initHit);
                GameData.Inst sm = smashableOwner(initHit);
                if (sm != null) registerCollision(in, sm);
                if (!pushOutSolidNearest(in, 48)) return;
            }
        }
        if (c[C_IGN] != 0) left = right = up = down = false;
        double maxs = c[0], acc = c[1], dec = c[2], steer = c[3], drift = c[4], fric = c[5];
        if (up && !down) { c[C_S] += acc * dt; if (c[C_S] > maxs) c[C_S] = maxs; }
        if (down && !up) { c[C_S] -= dec * dt; if (c[C_S] < -maxs) c[C_S] = -maxs; }
        if (down == up) {
            if (c[C_S] > 0) { c[C_S] -= dec * dt * 0.1; if (c[C_S] < 0) c[C_S] = 0; }
            else if (c[C_S] < 0) { c[C_S] += dec * dt * 0.1; if (c[C_S] > 0) c[C_S] = 0; }
        }
        if (c[C_S] < 0) { boolean t = left; left = right; right = t; }
        double steerScale = maxs > 1e-4 ? Math.min(1.0, Math.abs(c[C_S]) / maxs) : 0.0;
        if (left && !right) c[C_A] = clampAngle(c[C_A] - steer * dt * steerScale);
        if (right && !left) c[C_A] = clampAngle(c[C_A] + steer * dt * steerScale);
        double recover = drift * dt, diff = angleDiff(c[C_A], c[C_M]);
        if (diff > Math.toRadians(90)) recover += diff - Math.toRadians(90);
        if (diff <= recover) c[C_M] = clampAngle(c[C_A]);
        else if (angleClockwise(c[C_A], c[C_M])) c[C_M] = clampAngle(c[C_M] + recover);
        else c[C_M] = clampAngle(c[C_M] - recover);

        // Apply rotation safely first: if rotating clips a nearby wall, nudge gently or hold previous angle so car never wedges
        double oldAngle = in.angle;
        if (setAngle && in.angle != c[C_A]) {
            double rx = in.x, ry = in.y;
            in.angle = c[C_A];
            if (hasSolids && solidHit(in)) {
                if (!pushOutSolidNearest(in, 10)) {
                    in.x = rx; in.y = ry; in.angle = oldAngle; c[C_A] = oldAngle;
                }
            }
            c[C_LASTA] = in.angle;
        }
        if (c[C_S] != 0 && dt != 0) {
            double mvx = Math.cos(c[C_M]) * c[C_S], mvy = Math.sin(c[C_M]) * c[C_S];
            double totalDx = mvx * dt, totalDy = mvy * dt;
            int steps = Math.max(1, Math.min(12, (int) Math.ceil(Math.hypot(totalDx, totalDy) / 4.0)));
            double sdx = totalDx / steps, sdy = totalDy / steps;
            for (int stp = 0; stp < steps; stp++) {
                double px = in.x, py = in.y;
                in.x += sdx; in.y += sdy;
                if (!hasSolids) continue;
                GameData.Inst hit = solidHitInst(in);
                if (hit == null) continue;
                registerCollision(in, hit);
                GameData.Inst sm = smashableOwner(hit);
                if (sm != null) {
                    registerCollision(in, sm);
                    if (Math.abs(c[C_S]) > 50.0) {
                        // Smash cleanly through park fences / benches / dumpsters / barricades with mild slowdown
                        c[C_S] *= 0.78;
                        break;
                    }
                }
                // True wall-normal bounce (works identically for forward AND reverse impacts without trapping)
                double[] nrm = estimateSolidNormal(in, -sdx, -sdy);
                double nx = nrm[0], ny = nrm[1];
                in.x = px; in.y = py;
                double dot = mvx * nx + mvy * ny;
                double rvx = dot < 0.0 ? (mvx - 2.0 * dot * nx) : nx;
                double rvy = dot < 0.0 ? (mvy - 2.0 * dot * ny) : ny;
                if (rvx * nx + rvy * ny <= 0.0) { rvx = nx; rvy = ny; }
                double bounceAng = clampAngle(Math.atan2(rvy, rvx));
                double nextSpd = Math.abs(c[C_S]) * (1.0 - fric);
                c[C_M] = bounceAng;
                c[C_S] = nextSpd < 4.0 ? 0.0 : nextSpd;
                if (c[C_S] > 0.0) {
                    in.x += Math.cos(bounceAng) * Math.min(c[C_S] * dt, 6.0);
                    in.y += Math.sin(bounceAng) * Math.min(c[C_S] * dt, 6.0);
                }
                if (solidHit(in)) {
                    if (!pushOutSolidDir(in, nx, ny, 24)) pushOutSolidNearest(in, 48);
                }
                break;
            }
        }
    }
    private double[] eightDir(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 15) { p = Arrays.copyOf(p, 15); in.beh.put(name, p); }
        return p;
    }
    /** Collision polygon of an instance in world coordinates (x,y pairs): the frame's polygon scaled to the object size, rotated and moved to the origin; a box when the frame has none. */
    private double[] worldPoly(GameData.Inst i) {
        // Align narrow pole/tree solid bases (t336 f10/f23/f27) with visual trunk/pole bottoms so player's 30x30 feet do not poke below them from above
        if (i.type.index == 336 && i.angle == 0) {
            if (i.frame == 25 && i.vars != null && i.vars.length > 0) {
                GameData.Inst owner = e.byUid((int) Values.num(i.vars[0]));
                if (owner != null && !owner.dead && owner.type.index == 560) {
                    if (owner.frame == 1) {
                        return new double[]{owner.x - 10, owner.y - 28, owner.x + 3, owner.y - 28, owner.x + 3, owner.y + 30, owner.x - 10, owner.y + 30};
                    }
                    return new double[]{owner.x - 25, owner.y - 8, owner.x + 26, owner.y - 8, owner.x + 26, owner.y + 11, owner.x - 25, owner.y + 11};
                }
            }
            if (i.frame == 23) return new double[]{i.x - 7, i.y - 11, i.x + 7, i.y - 11, i.x + 7, i.y + 2, i.x - 7, i.y + 2};
            if (i.frame == 27) return new double[]{i.x - 7, i.y - 10.5, i.x + 21, i.y - 10.5, i.x + 21, i.y + 4, i.x - 7, i.y + 4};
            if (i.frame == 10) return new double[]{i.x - 8, i.y - 10, i.x + 8, i.y - 10, i.x + 8, i.y + 2, i.x - 8, i.y + 2};
            // t310 vertical park/basketball-court fence: topmost segment starts at ground base (y-4) flush with horizontal fence top (zero invisible corner snag);
            // stacked segments below extend upward to y-24 to seal up to 49px interior spacing, and end at y+31 flush with bottom horizontal fences
            if (i.frame == 13) {
                boolean hasAbove = false;
                List<GameData.Inst> same = i.type.live;
                for (int k = 0, n = same.size(); k < n; k++) {
                    GameData.Inst o = same.get(k);
                    if (o == i || o.dead || o.frame != 13) continue;
                    double dy = i.y - o.y;
                    if (dy > 0 && dy <= 56.0 && Math.abs(o.x - i.x) <= 8.0) { hasAbove = true; break; }
                }
                double top = hasAbove ? i.y - 24.0 : i.y - 4.0;
                double bot = i.y + 31.0;
                return new double[]{i.x - 3, top, i.x + 2, top, i.x + 2, bot, i.x - 3, bot};
            }
        }
        // t249 vertical chainlink fence: topmost segment uses exact vanilla top (y-17) so top corners never protrude above horizontal t248;
        // stacked segments below extend up to y-24 to seal 66-68px interior seams, with vanilla bottom (y+48)
        if (i.type.index == 339 && i.angle == 0) {
            if (i.frame == 7) {
                boolean hasAbove = false;
                List<GameData.Inst> same = i.type.live;
                for (int k = 0, n = same.size(); k < n; k++) {
                    GameData.Inst o = same.get(k);
                    if (o == i || o.dead || o.frame != 7) continue;
                    double dy = i.y - o.y;
                    if (dy > 0 && dy <= 76.0 && Math.abs(o.x - i.x) <= 8.0) { hasAbove = true; break; }
                }
                double top = hasAbove ? i.y - 24.0 : i.y - 17.0;
                double bot = i.y + 48.0;
                return new double[]{i.x - 12, top, i.x - 3, top, i.x - 3, bot, i.x - 12, bot};
            }
            // t201 multi-tree forest cluster colliders (frames 17/21/22/23): cover every trunk base tightly so player & zombies cannot walk between or through the lower trunks
            if (i.frame == 17) {
                return new double[]{i.x - 52, i.y + 8, i.x - 16, i.y - 10, i.x + 58, i.y + 2, i.x + 48, i.y + 48, i.x + 10, i.y + 74, i.x - 12, i.y + 74, i.x - 42, i.y + 44};
            }
            if (i.frame == 21) {
                return new double[]{i.x - 62, i.y + 14, i.x + 58, i.y + 14, i.x + 58, i.y + 58, i.x - 62, i.y + 58};
            }
            if (i.frame == 22) {
                return new double[]{i.x - 52, i.y + 18, i.x - 10, i.y - 4, i.x + 54, i.y + 20, i.x + 54, i.y + 54, i.x + 18, i.y + 70, i.x - 26, i.y + 58, i.x - 52, i.y + 40};
            }
            if (i.frame == 23) {
                return new double[]{i.x - 50, i.y + 10, i.x - 24, i.y - 6, i.x + 32, i.y - 6, i.x + 48, i.y + 14, i.x + 48, i.y + 64, i.x - 50, i.y + 64};
            }
        }
        // Tighter real-body hitboxes for enemies (strips 30x30 transparent padding so bullets & melee contact match visible silhouettes)
        int ti = i.type.index;
        if (isHumanoidEnemyHitbox(ti)) {
            return new double[]{i.x - 8, i.y - 11, i.x + 8, i.y - 11, i.x + 8, i.y + 11, i.x - 8, i.y + 11};
        }
        if (ti == 710) { // zed_screamer_skin
            return new double[]{i.x - 9, i.y - 11, i.x + 9, i.y - 11, i.x + 9, i.y + 11, i.x - 9, i.y + 11};
        }
        if (ti == 847) { // zed_tank_skin (40x40)
            return new double[]{i.x - 12, i.y - 14, i.x + 12, i.y - 14, i.x + 12, i.y + 14, i.x - 12, i.y + 14};
        }
        GameData.Frame fr = null;
        List<GameData.Frame> fl = i.type.anims.get(i.anim); if (fl == null) fl = i.type.firstAnim;
        if (fl != null && !fl.isEmpty()) fr = fl.get(Math.max(0, Math.min(fl.size() - 1, i.frame)));
        double w = i.w, h = i.h, c = Math.cos(i.angle), s = Math.sin(i.angle);
        double[] p;
        if (fr != null && fr.poly != null) {
            p = new double[fr.poly.length];
            for (int q = 0; q < p.length; q += 2) { double x = fr.poly[q] * w, y = fr.poly[q + 1] * h; p[q] = i.x + x * c - y * s; p[q + 1] = i.y + y * c + x * s; }
        } else {
            double[] xs = {-i.hx * w, (1 - i.hx) * w, (1 - i.hx) * w, -i.hx * w}, ys = {-i.hy * h, -i.hy * h, (1 - i.hy) * h, (1 - i.hy) * h};
            p = new double[8];
            for (int q = 0; q < 4; q++) { p[q * 2] = i.x + xs[q] * c - ys[q] * s; p[q * 2 + 1] = i.y + ys[q] * c + xs[q] * s; }
        }
        return p;
    }
    private static boolean segHit(double ax, double ay, double bx, double by, double cx, double cy, double dx, double dy) {
        double d1 = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax), d2 = (bx - ax) * (dy - ay) - (by - ay) * (dx - ax);
        double d3 = (dx - cx) * (ay - cy) - (dy - cy) * (ax - cx), d4 = (dx - cx) * (by - cy) - (dy - cy) * (bx - cx);
        return ((d1 > 0) != (d2 > 0)) && ((d3 > 0) != (d4 > 0));
    }
    private static boolean inside(double[] p, double x, double y) {
        boolean in = false;
        for (int a = 0, n = p.length / 2, b = n - 1; a < n; b = a++) {
            double ax = p[a * 2], ay = p[a * 2 + 1], bx = p[b * 2], by = p[b * 2 + 1];
            if (((ay > y) != (by > y)) && (x < (bx - ax) * (y - ay) / (by - ay) + ax)) in = !in;
        }
        return in;
    }
    /** Polygon overlap like the original runtime: the outlines cross, or one polygon lies inside the other. */
    private static boolean polyOverlap(double[] a, double[] b) {
        double aminx = 1e18, amaxx = -1e18, aminy = 1e18, amaxy = -1e18, bminx = 1e18, bmaxx = -1e18, bminy = 1e18, bmaxy = -1e18;
        for (int q = 0; q < a.length; q += 2) { aminx = Math.min(aminx, a[q]); amaxx = Math.max(amaxx, a[q]); aminy = Math.min(aminy, a[q + 1]); amaxy = Math.max(amaxy, a[q + 1]); }
        for (int q = 0; q < b.length; q += 2) { bminx = Math.min(bminx, b[q]); bmaxx = Math.max(bmaxx, b[q]); bminy = Math.min(bminy, b[q + 1]); bmaxy = Math.max(bmaxy, b[q + 1]); }
        if (amaxx <= bminx || bmaxx <= aminx || amaxy <= bminy || bmaxy <= aminy) return false;
        int na = a.length / 2, nb = b.length / 2;
        for (int i = 0; i < na; i++) { int i2 = (i + 1) % na;
            for (int j = 0; j < nb; j++) { int j2 = (j + 1) % nb;
                if (segHit(a[i * 2], a[i * 2 + 1], a[i2 * 2], a[i2 * 2 + 1], b[j * 2], b[j * 2 + 1], b[j2 * 2], b[j2 * 2 + 1])) return true; } }
        return inside(a, b[0], b[1]) || inside(b, a[0], a[1]);
    }
    private static boolean isHumanoidEnemyHitbox(int ti) {
        switch (ti) {
            case 212: case 577: case 578: case 716: case 394: case 581: case 582:
            case 197: case 575: case 576: case 579: case 580: case 593: case 712: case 778:
            case 723: case 726: case 885:
            case 540: case 243: case 549: case 827: case 522:
                return true;
            default: return false;
        }
    }
    private static boolean isCombatAttacker(int ti) {
        return isHumanoidEnemyHitbox(ti) || ti == 847 || ti == 710 || ti == 469 || ti == 195;
    }
    private static double[] playerCombatPoly(GameData.Inst p) {
        return new double[]{p.x - 8, p.y - 11, p.x + 8, p.y - 11, p.x + 8, p.y + 11, p.x - 8, p.y + 11};
    }
    boolean overlaps(GameData.Inst a, GameData.Inst b) {
        if (!a.collisionsEnabled || !b.collisionsEnabled) return false;
        double dx = b.x - a.x, dy = b.y - a.y;
        double rr = Math.abs(a.w) + Math.abs(a.h) + Math.abs(b.w) + Math.abs(b.h);
        if (Math.abs(dx) > rr || Math.abs(dy) > rr || dx * dx + dy * dy > rr * rr) return false; // fast sqrt-free broadphase reject
        double[] pa = (a.type.index == 172 && isCombatAttacker(b.type.index)) ? playerCombatPoly(a) : worldPoly(a);
        double[] pb = (b.type.index == 172 && isCombatAttacker(a.type.index)) ? playerCombatPoly(b) : worldPoly(b);
        return polyOverlap(pa, pb);
    }
    /** Tile polygon in world coordinates for the tile at (tx,ty) of a tilemap, with the flip flags applied; null when the tile has no polygon. */
    private static final double[] FULL_TILE = {0, 0, 1, 0, 1, 1, 0, 1};
    private static double[] tilePoly(GameData.Inst tm, int tx, int ty) {
        int id = tm.tiles[ty * tm.mapW + tx]; if (id == -1) return null;
        int tid = id & Tilemap.ID_MASK; double[][] polys = tm.type.tilePolys;
        double[] src = (polys == null || tid < 0 || tid >= polys.length) ? null : polys[tid];
        if (src == null) src = FULL_TILE;                                                          // a tile without polygon collides as a whole tile (original runtime)
        boolean fh = (id & Tilemap.FLIP_H) != 0, fv = (id & Tilemap.FLIP_V) != 0, fd = (id & Tilemap.FLIP_D) != 0;
        double[] o = new double[src.length]; double ox = tm.x + tx * tm.tileW, oy = tm.y + ty * tm.tileH;
        for (int q = 0; q < src.length; q += 2) {
            double px = src[q], py = src[q + 1];
            if (fd) { double t = px; px = py; py = t; }
            if (fh) px = 1 - px; if (fv) py = 1 - py;
            o[q] = ox + px * tm.tileW; o[q + 1] = oy + py * tm.tileH;
        }
        return o;
    }
    private boolean tilemapHit(GameData.Inst in, GameData.Inst tm, double[] mine) {
        if (tm.tiles == null || tm.tileW <= 0 || tm.tileH <= 0) return false;
        double minx = 1e18, maxx = -1e18, miny = 1e18, maxy = -1e18;
        for (int q = 0; q < mine.length; q += 2) { minx = Math.min(minx, mine[q]); maxx = Math.max(maxx, mine[q]); miny = Math.min(miny, mine[q + 1]); maxy = Math.max(maxy, mine[q + 1]); }
        if (maxx < tm.x || minx > tm.x + tm.w || maxy < tm.y || miny > tm.y + tm.h) return false;     // only inside the object's box (the game shrinks it to 1x1 to switch the collision off)
        int x0 = (int) Math.floor((minx - tm.x) / tm.tileW), x1 = (int) Math.floor((maxx - tm.x) / tm.tileW), y0 = (int) Math.floor((miny - tm.y) / tm.tileH), y1 = (int) Math.floor((maxy - tm.y) / tm.tileH);
        for (int ty = Math.max(0, y0); ty <= Math.min(tm.mapH - 1, y1); ty++) for (int tx = Math.max(0, x0); tx <= Math.min(tm.mapW - 1, x1); tx++) {
            double[] p = tilePoly(tm, tx, ty);
            if (p != null && polyOverlap(mine, p)) return true;
        }
        return false;
    }
    // =================================================================== spatial broadphase grid for Solids + LOS raycasting
    private static final double SOLID_CELL = 160.0;
    private static final class SolidEntry {
        final GameData.Inst in; final double[] poly; final double minX, minY, maxX, maxY;
        SolidEntry(GameData.Inst in, double[] poly, double minX, double minY, double maxX, double maxY) {
            this.in = in; this.poly = poly; this.minX = minX; this.minY = minY; this.maxX = maxX; this.maxY = maxY;
        }
    }
    private boolean solidGridDirty = true;
    private final Map<Long, List<SolidEntry>> solidCells = new HashMap<Long, List<SolidEntry>>();
    private final List<GameData.Inst> solidTilemaps = new ArrayList<GameData.Inst>();
    private final IdentityHashMap<GameData.Inst, Integer> solidSeen = new IdentityHashMap<GameData.Inst, Integer>();
    private int solidStamp = 1;
    void markSolidGridDirty() { solidGridDirty = true; }
    private static long cellKey(int cx, int cy) { return (((long) cx) << 32) | (cy & 0xffffffffL); }
    private static boolean isSolidEnabled(GameData.Inst s) {
        GameData.Type t = s.type;
        for (int b = 0; b < t.bk.length; b++) {
            if (t.bk[b] == Engine.K_SOLID) {
                double[] st = s.beh.get(t.behaviors.get(b));
                if (st != null && st.length > 0 && st[0] == 0) return false;
            }
        }
        return true;
    }
    private static boolean isDynamicSolidType(GameData.Type t) { return t != null && (t.index == 806 || t.index == 812); }
    private void ensureSolidGrid() {
        if (!solidGridDirty) return;
        solidGridDirty = false;
        solidCells.clear();
        solidTilemaps.clear();
        for (int ti = 0, tn = e.solidTypes.size(); ti < tn; ti++) {
            GameData.Type t = e.solidTypes.get(ti);
            if (isDynamicSolidType(t)) continue; // drivable vehicles (UAZ t806, Volga t812) are checked live at their real-time rotated position
            for (int k = 0, n = t.live.size(); k < n; k++) {
                GameData.Inst s = t.live.get(k);
                if (s.dead || !s.collisionsEnabled) continue;
                if (t.plugin == GameData.P_TILEMAP) {
                    if (s.tiles != null) solidTilemaps.add(s);
                    continue;
                }
                double[] p = worldPoly(s);
                double minx = 1e18, maxx = -1e18, miny = 1e18, maxy = -1e18;
                for (int q = 0; q < p.length; q += 2) {
                    double px = p[q], py = p[q + 1];
                    if (px < minx) minx = px; if (px > maxx) maxx = px;
                    if (py < miny) miny = py; if (py > maxy) maxy = py;
                }
                SolidEntry ent = new SolidEntry(s, p, minx, miny, maxx, maxy);
                int c0x = (int) Math.floor(minx / SOLID_CELL), c1x = (int) Math.floor(maxx / SOLID_CELL);
                int c0y = (int) Math.floor(miny / SOLID_CELL), c1y = (int) Math.floor(maxy / SOLID_CELL);
                for (int cy = c0y; cy <= c1y; cy++) {
                    for (int cx = c0x; cx <= c1x; cx++) {
                        long key = cellKey(cx, cy);
                        List<SolidEntry> bucket = solidCells.get(key);
                        if (bucket == null) { bucket = new ArrayList<SolidEntry>(4); solidCells.put(key, bucket); }
                        bucket.add(ent);
                    }
                }
            }
        }
    }
    /** True when the instance overlaps an enabled Solid object (other than itself), accelerated by spatial hash grid. */
    boolean solidHit(GameData.Inst in) { return solidHitInst(in) != null; }
    /** Returns the first enabled Solid instance overlapping {@code in} (or null when clear), including live dynamic vehicles. */
    GameData.Inst solidHitInst(GameData.Inst in) {
        if (!in.collisionsEnabled) return null;
        ensureSolidGrid();
        double[] mine = worldPoly(in);
        double minx = 1e18, maxx = -1e18, miny = 1e18, maxy = -1e18;
        for (int q = 0; q < mine.length; q += 2) {
            double px = mine[q], py = mine[q + 1];
            if (px < minx) minx = px; if (px > maxx) maxx = px;
            if (py < miny) miny = py; if (py > maxy) maxy = py;
        }
        int stamp = ++solidStamp;
        int c0x = (int) Math.floor(minx / SOLID_CELL), c1x = (int) Math.floor(maxx / SOLID_CELL);
        int c0y = (int) Math.floor(miny / SOLID_CELL), c1y = (int) Math.floor(maxy / SOLID_CELL);
        for (int cy = c0y; cy <= c1y; cy++) {
            for (int cx = c0x; cx <= c1x; cx++) {
                List<SolidEntry> bucket = solidCells.get(cellKey(cx, cy));
                if (bucket == null) continue;
                for (int k = 0, n = bucket.size(); k < n; k++) {
                    SolidEntry ent = bucket.get(k);
                    GameData.Inst s = ent.in;
                    if (s == in || s.dead || !s.collisionsEnabled) continue;
                    if (maxx <= ent.minX || ent.maxX <= minx || maxy <= ent.minY || ent.maxY <= miny) continue;
                    Integer prev = solidSeen.put(s, stamp);
                    if (prev != null && prev == stamp) continue;
                    if (!isSolidEnabled(s)) continue;
                    if (polyOverlap(mine, ent.poly)) return s;
                }
            }
        }
        // Check live drivable vehicles (t806 UAZ, t812 Volga) directly at their current rotated transform (zero ghost solids, zero grid rebuilds)
        for (int vi = 0; vi < 2; vi++) {
            int vid = vi == 0 ? 806 : 812;
            if (e.data.types.size() <= vid) continue;
            List<GameData.Inst> vlist = e.data.types.get(vid).live;
            for (int k = 0, n = vlist.size(); k < n; k++) {
                GameData.Inst s = vlist.get(k);
                if (s == in || s.dead || !s.collisionsEnabled || s.y < -400) continue;
                double r = Math.hypot(s.w, s.h) * 0.75;
                if (maxx <= s.x - r || s.x + r <= minx || maxy <= s.y - r || s.y + r <= miny) continue;
                if (!isSolidEnabled(s)) continue;
                if (polyOverlap(mine, worldPoly(s))) return s;
            }
        }
        for (int k = 0, n = solidTilemaps.size(); k < n; k++) {
            GameData.Inst tm = solidTilemaps.get(k);
            if (tm.dead || tm == in || !tm.collisionsEnabled) continue;
            if (tilemapHit(in, tm, mine)) return tm;
        }
        return null;
    }
    /** Fast spatial-grid check: true if the square [x-r..x+r] x [y-r..y+r] overlaps any enabled solid sprite or solid tile (excluding ignore). */
    boolean isPointInSolid(double x, double y, double r) { return isPointInSolid(x, y, r, null); }
    boolean isPointInSolid(double x, double y, double r, GameData.Inst ignore) {
        ensureSolidGrid();
        double minx = x - r, maxx = x + r, miny = y - r, maxy = y + r;
        double[] box = { minx, miny, maxx, miny, maxx, maxy, minx, maxy };
        int stamp = ++solidStamp;
        int c0x = (int) Math.floor(minx / SOLID_CELL), c1x = (int) Math.floor(maxx / SOLID_CELL);
        int c0y = (int) Math.floor(miny / SOLID_CELL), c1y = (int) Math.floor(maxy / SOLID_CELL);
        for (int cy = c0y; cy <= c1y; cy++) {
            for (int cx = c0x; cx <= c1x; cx++) {
                List<SolidEntry> bucket = solidCells.get(cellKey(cx, cy));
                if (bucket == null) continue;
                for (int k = 0, n = bucket.size(); k < n; k++) {
                    SolidEntry ent = bucket.get(k);
                    GameData.Inst s = ent.in;
                    if (s == ignore || s.dead || !s.collisionsEnabled || s.y < -400) continue;
                    if (maxx <= ent.minX || ent.maxX <= minx || maxy <= ent.minY || ent.maxY <= miny) continue;
                    Integer prev = solidSeen.put(s, stamp);
                    if (prev != null && prev == stamp) continue;
                    if (!isSolidEnabled(s)) continue;
                    if (polyOverlap(box, ent.poly)) return true;
                }
            }
        }
        for (int vi = 0; vi < 2; vi++) {
            int vid = vi == 0 ? 806 : 812;
            if (e.data.types.size() <= vid) continue;
            List<GameData.Inst> vlist = e.data.types.get(vid).live;
            for (int k = 0, n = vlist.size(); k < n; k++) {
                GameData.Inst s = vlist.get(k);
                if (s == ignore || s.dead || !s.collisionsEnabled || s.y < -400) continue;
                double vr = Math.hypot(s.w, s.h) * 0.75;
                if (maxx <= s.x - vr || s.x + vr <= minx || maxy <= s.y - vr || s.y + vr <= miny) continue;
                if (!isSolidEnabled(s)) continue;
                if (polyOverlap(box, worldPoly(s))) return true;
            }
        }
        for (int k = 0, n = solidTilemaps.size(); k < n; k++) {
            GameData.Inst tm = solidTilemaps.get(k);
            if (tm.dead || !tm.collisionsEnabled || tm.tiles == null || tm.tileW <= 0 || tm.tileH <= 0) continue;
            if (maxx <= tm.x || minx >= tm.x + tm.w || maxy <= tm.y || miny >= tm.y + tm.h) continue;
            int tx0 = Math.max(0, (int) Math.floor((minx - tm.x) / tm.tileW));
            int tx1 = Math.min(tm.mapW - 1, (int) Math.floor((maxx - tm.x) / tm.tileW));
            int ty0 = Math.max(0, (int) Math.floor((miny - tm.y) / tm.tileH));
            int ty1 = Math.min(tm.mapH - 1, (int) Math.floor((maxy - tm.y) / tm.tileH));
            for (int ty = ty0; ty <= ty1; ty++) for (int tx = tx0; tx <= tx1; tx++) {
                double[] tp = tilePoly(tm, tx, ty);
                if (tp != null && polyOverlap(box, tp)) return true;
            }
        }
        return false;
    }
    /** True if line segment (ax,ay)-(bx,by) intersects or passes inside polygon p. */
    private static boolean segIntersectsPoly(double ax, double ay, double bx, double by, double[] p) {
        double sminx = Math.min(ax, bx), smaxx = Math.max(ax, bx), sminy = Math.min(ay, by), smaxy = Math.max(ay, by);
        double pminx = 1e18, pmaxx = -1e18, pminy = 1e18, pmaxy = -1e18;
        for (int q = 0; q < p.length; q += 2) {
            double x = p[q], y = p[q + 1];
            if (x < pminx) pminx = x; if (x > pmaxx) pmaxx = x;
            if (y < pminy) pminy = y; if (y > pmaxy) pmaxy = y;
        }
        if (smaxx < pminx || pmaxx < sminx || smaxy < pminy || pmaxy < sminy) return false;
        int n = p.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if (segHit(ax, ay, bx, by, p[i * 2], p[i * 2 + 1], p[j * 2], p[j * 2 + 1])) return true;
        }
        return inside(p, (ax + bx) * 0.5, (ay + by) * 0.5);
    }
    private boolean rayHitsTilemap(double ax, double ay, double bx, double by, GameData.Inst tm) {
        if (tm.tiles == null || tm.tileW <= 0 || tm.tileH <= 0 || tm.w <= 0 || tm.h <= 0) return false;
        double sminx = Math.min(ax, bx), smaxx = Math.max(ax, bx), sminy = Math.min(ay, by), smaxy = Math.max(ay, by);
        if (smaxx < tm.x || sminx > tm.x + tm.w || smaxy < tm.y || sminy > tm.y + tm.h) return false;
        double dist = Math.hypot(bx - ax, by - ay);
        double step = Math.max(8.0, Math.min(tm.tileW, tm.tileH) * 0.45);
        int steps = Math.max(1, (int) Math.ceil(dist / step));
        int lastTx = -999999, lastTy = -999999;
        for (int k = 0; k <= steps; k++) {
            double u = (double) k / steps;
            double px = ax + (bx - ax) * u, py = ay + (by - ay) * u;
            if (px < tm.x || px > tm.x + tm.w || py < tm.y || py > tm.y + tm.h) continue;
            int tx = (int) Math.floor((px - tm.x) / tm.tileW);
            int ty = (int) Math.floor((py - tm.y) / tm.tileH);
            if (tx == lastTx && ty == lastTy) continue;
            lastTx = tx; lastTy = ty;
            if (tx < 0 || ty < 0 || tx >= tm.mapW || ty >= tm.mapH) continue;
            double[] tp = tilePoly(tm, tx, ty);
            if (tp != null && segIntersectsPoly(ax, ay, bx, by, tp)) return true;
        }
        return false;
    }
    /** Direct LineOfSight check from src (using the given LOS behavior name) to target. */
    boolean hasLosTo(GameData.Inst src, String behName, GameData.Inst target) {
        if (src == null || target == null || src.dead || target.dead || src == target) return false;
        if (e.layout != null && e.layout.name.equals("Map") && (src.y < -400 || target.y < -400)) return false;
        double[] p = src.beh.get(behName);
        if (p == null || p.length < 3) return false;
        int obsMode = (int) p[0];
        double range = p[1];
        double dx = target.x - src.x, dy = target.y - src.y;
        if (dx * dx + dy * dy > range * range) return false;
        if (p[2] < 360.0) {
            double halfCone = Math.toRadians(p[2]) * 0.5 + 1e-6;
            double ang = Math.atan2(dy, dx);
            double diff = Math.abs(Math.atan2(Math.sin(ang - src.angle), Math.cos(ang - src.angle)));
            if (diff > halfCone) return false;
        }
        List<GameData.Type> customObs = obsMode == 1 ? losObstacles.get(src.type.index + "|" + behName) : null;
        return hasClearRay(src.x, src.y, target.x, target.y, src, target, obsMode, customObs);
    }
    /** True when the line of sight ray from (x1,y1) to (x2,y2) is not blocked by any obstacle. */
    private boolean hasClearRay(double x1, double y1, double x2, double y2, GameData.Inst self, GameData.Inst target,
                                int obsMode, List<GameData.Type> customObs) {
        double dx = x2 - x1, dy = y2 - y1;
        double d2 = dx * dx + dy * dy;
        if (d2 < 4.0) return true;
        // For player interaction (t184 -> ground item FAM_t918 or flush world interactables like car trunks/pumps/bushes/cars/bunkers),
        // trim the final 6-8px near the target so an interactable sitting flush against its own car/wall/base solid isn't self-blocked
        if (self != null && self.type.index == 184 && target != null) {
            int tti = target.type.index;
            if (target.type.families.contains(e.data.types.get(918))) {
                double dist = Math.sqrt(d2);
                if (dist <= 12.0) return true;
                double keep = (dist - 8.0) / dist;
                x2 = x1 + dx * keep; y2 = y1 + dy * keep;
            } else if (tti == 232 || tti == 435 || tti == 287 || tti == 854 || tti == 940) {
                double dist = Math.sqrt(d2);
                if (dist <= 10.0) return true;
                double keep = (dist - 6.0) / dist;
                x2 = x1 + dx * keep; y2 = y1 + dy * keep;
            }
        }
        double sminx = Math.min(x1, x2), smaxx = Math.max(x1, x2), sminy = Math.min(y1, y2), smaxy = Math.max(y1, y2);
        if (obsMode == 0) {
            ensureSolidGrid();
            int stamp = ++solidStamp;
            int c0x = (int) Math.floor(sminx / SOLID_CELL), c1x = (int) Math.floor(smaxx / SOLID_CELL);
            int c0y = (int) Math.floor(sminy / SOLID_CELL), c1y = (int) Math.floor(smaxy / SOLID_CELL);
            for (int cy = c0y; cy <= c1y; cy++) {
                for (int cx = c0x; cx <= c1x; cx++) {
                    List<SolidEntry> bucket = solidCells.get(cellKey(cx, cy));
                    if (bucket == null) continue;
                    for (int k = 0, n = bucket.size(); k < n; k++) {
                        SolidEntry ent = bucket.get(k);
                        GameData.Inst s = ent.in;
                        if (s == self || s == target || s.dead || !s.collisionsEnabled) continue;
                        if (smaxx < ent.minX || ent.maxX < sminx || smaxy < ent.minY || ent.maxY < sminy) continue;
                        Integer prev = solidSeen.put(s, stamp);
                        if (prev != null && prev == stamp) continue;
                        if (!isSolidEnabled(s)) continue;
                        if (segIntersectsPoly(x1, y1, x2, y2, ent.poly)) return false;
                    }
                }
            }
            for (int k = 0, n = solidTilemaps.size(); k < n; k++) {
                GameData.Inst tm = solidTilemaps.get(k);
                if (tm.dead || tm == self || tm == target || !tm.collisionsEnabled) continue;
                if (rayHitsTilemap(x1, y1, x2, y2, tm)) return false;
            }
            return true;
        }
        if (customObs == null || customObs.isEmpty()) return true;
        for (int ti = 0; ti < customObs.size(); ti++) {
            GameData.Type ot = customObs.get(ti);
            for (int k = 0, n = ot.live.size(); k < n; k++) {
                GameData.Inst s = ot.live.get(k);
                if (s.dead || s == self || s == target || !s.collisionsEnabled) continue;
                if (s.type.plugin == GameData.P_TILEMAP) {
                    if (rayHitsTilemap(x1, y1, x2, y2, s)) return false;
                    continue;
                }
                double rad = Math.abs(s.w) + Math.abs(s.h);
                if (s.x + rad < sminx || s.x - rad > smaxx || s.y + rad < sminy || s.y - rad > smaxy) continue;
                if (!isSolidEnabled(s)) continue;
                if (segIntersectsPoly(x1, y1, x2, y2, worldPoly(s))) return false;
            }
        }
        return true;
    }
    /** Construct 2 pushOutSolidNearest: pushes an overlapping instance out of solids to the nearest free pixel in 8 directions. */
    private static final double[] PUSH_DX = { 0, 1, 0, -1, 0.70710678, 0.70710678, -0.70710678, -0.70710678 };
    private static final double[] PUSH_DY = { -1, 0, 1, 0, -0.70710678, 0.70710678, 0.70710678, -0.70710678 };
    boolean pushOutSolidNearest(GameData.Inst in, int maxDist) {
        if (e.solidTypes.isEmpty() || !solidHit(in)) return true;
        double ox = in.x, oy = in.y;
        for (int dist = 1; dist <= maxDist; dist++) {
            for (int dir = 0; dir < 8; dir++) {
                in.x = ox + PUSH_DX[dir] * dist;
                in.y = oy + PUSH_DY[dir] * dist;
                if (!solidHit(in)) return true;
            }
        }
        in.x = ox; in.y = oy;
        return false;
    }

    /** DragnDrop state: [axes (0 both, 1 horizontal, 2 vertical), enabled, dragging, offsetX, offsetY, touchId]. */
    private double[] drag(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 6) {
            int origLen = p.length;
            p = Arrays.copyOf(p, 6);
            if (origLen < 2) p[1] = 1;
            p[5] = -1;
            in.beh.put(name, p);
        }
        return p;
    }
    /** Returns the first DragnDrop behavior name on this type (family behaviors come first, matching c2runtime.js GetDragDropBehavior). */
    private static String firstDragBeh(GameData.Type t) {
        for (int b = 0; b < t.bk.length; b++) if (t.bk[b] == Engine.K_DRAG) return t.behaviors.get(b);
        return null;
    }
    void dragDown(int id, double x, double y) {
        if (e.layout == null) return;
        GameData.Inst topmost = null;
        String topName = null;
        int topLayerIdx = -1, topZIdx = -1;
        for (GameData.Type t : e.dragTypes) {
            String name = firstDragBeh(t);
            if (name == null) continue;
            for (int k = 0; k < t.live.size(); k++) {
                GameData.Inst in = t.live.get(k);
                double[] st = drag(in, name);
                if (in.dead || st == null || st[1] == 0 || st[2] != 0) continue;
                if (!e.hit(in, x, y)) continue;
                int li = e.layout.layers.indexOf(in.layer);
                int zi = in.layer == null ? -1 : in.layer.insts.indexOf(in);
                if (topmost == null || li > topLayerIdx || (li == topLayerIdx && zi > topZIdx)) {
                    topmost = in; topName = name; topLayerIdx = li; topZIdx = zi;
                }
            }
        }
        if (topmost != null) {
            double[] st = drag(topmost, topName);
            double[] p = e.screenToLayer(topmost.layer, x, y);
            st[2] = 1; st[3] = topmost.x - p[0]; st[4] = topmost.y - p[1]; st[5] = id;
            e.fire(topmost.type.index, "DragnDrop.cnds.OnDragStart", topmost);
        }
    }
    private boolean isAnyDragging(GameData.Inst in) {
        String name = firstDragBeh(in.type);
        if (name == null) return false;
        double[] st = in.beh.get(name);
        return st != null && st.length > 2 && st[2] != 0;
    }
    void dragMove(int id, double x, double y) {
        for (GameData.Type t : e.dragTypes) {
            String name = firstDragBeh(t);
            if (name == null) continue;
            for (int k = 0; k < t.live.size(); k++) {
                GameData.Inst in = t.live.get(k);
                double[] st = drag(in, name);
                if (in.dead || st == null || st[1] == 0 || st[2] != 1 || (int) st[5] != id) continue;
                double[] p = e.screenToLayer(in.layer, x, y);
                double nx = st[0] != 2 ? p[0] + st[3] : in.x;
                double ny = st[0] != 1 ? p[1] + st[4] : in.y;
                if ((Math.abs(nx - in.x) > 2 || Math.abs(ny - in.y) > 2) && in.type.families.contains(e.data.types.get(925))) {
                    e.hideEmptyOrStaleSubMenu(true);
                }
                in.x = nx; in.y = ny;
            }
        }
    }
    void dragUp(int id) {
        for (GameData.Type t : e.dragTypes) {
            String name = firstDragBeh(t);
            if (name == null) continue;
            for (int k = 0; k < t.live.size(); k++) {
                GameData.Inst in = t.live.get(k);
                double[] st = drag(in, name);
                if (in.dead || st == null || st[2] != 1 || (int) st[5] != id) continue;
                st[2] = 2; // stays non-zero during OnDrop so !IsDragging() excludes self from drop-target overlap
                try {
                    e.fire(in.type.index, "DragnDrop.cnds.OnDrop", in);
                } finally {
                    st[2] = 0; st[5] = -1;
                }
            }
        }
    }

    // ---- Flash behaviour: [0:ontime, 1:offtime, 2:stage(0=on,1=off), 3:stagetimeleft, 4:timeleft, 5:inited]
    private double[] flashState(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 6) { p = new double[6]; p[5] = 1; in.beh.put(name, p); }
        return p;
    }
    private void flashTick(GameData.Inst in, String name, double dt) {
        double[] st = flashState(in, name); if (st == null || st[4] <= 0 || dt == 0) return;
        st[4] -= dt;
        if (st[4] <= 0) {
            st[4] = 0; in.visible = true;
            e.fire(in.type.index, "Flash.cnds.OnFlashEnded", in);
            return;
        }
        st[3] -= dt;
        if (st[3] <= 0) {
            if (st[2] == 0) { in.visible = false; st[2] = 1; st[3] += st[1]; }
            else { in.visible = true; st[2] = 0; st[3] += st[0]; }
        }
    }

    // ---- Rotate behaviour: [0:speedRad, 1:accelRad, 2:inited]
    private double[] rotateState(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 3) {
            double[] q = new double[3];
            q[0] = p.length > 0 ? Math.toRadians(p[0]) : 0;
            q[1] = p.length > 1 ? Math.toRadians(p[1]) : 0;
            q[2] = 1;
            in.beh.put(name, q); p = q;
        }
        return p;
    }
    private void rotateTick(GameData.Inst in, String name, double dt) {
        double[] st = rotateState(in, name); if (st == null || dt == 0) return;
        if (st[1] != 0) st[0] += st[1] * dt;
        if (st[0] != 0) in.angle = clampAngle(in.angle + st[0] * dt);
    }

    // ---- Sin behaviour: [0:active, 1:movement, 2:wave, 3:period, 4:mag, 5:i, 6:initVal, 7:initVal2, 8:ratio, 9:lastVal, 10:lastVal2, 11:inited]
    private double[] sinState(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 12) {
            double[] q = new double[12];
            double active = p.length > 0 && p[0] == 1 ? 1 : 0;
            int mv = p.length > 1 ? (int) p[1] : 0;
            int wave = p.length > 2 ? (int) p[2] : 0;
            double period = (p.length > 3 ? p[3] : 4) + rng.nextDouble() * (p.length > 4 ? p[4] : 0);
            double phase = 0;
            if (period != 0) {
                double po = p.length > 5 ? p[5] : 0, por = p.length > 6 ? p[6] : 0;
                phase = (po / period) * Math.PI * 2.0 + ((rng.nextDouble() * por) / period) * Math.PI * 2.0;
            }
            double mag = (p.length > 7 ? p[7] : 50) + rng.nextDouble() * (p.length > 8 ? p[8] : 0);
            if (mv == 5) mag = Math.toRadians(mag);
            q[0] = active; q[1] = mv; q[2] = wave; q[3] = period; q[4] = mag; q[5] = phase; q[11] = 1;
            sinInit(in, q);
            in.beh.put(name, q); p = q;
        }
        return p;
    }
    private static void sinInit(GameData.Inst in, double[] q) {
        int mv = (int) q[1];
        switch (mv) {
            case 0: q[6] = in.x; break;
            case 1: q[6] = in.y; break;
            case 2: q[6] = in.w; q[8] = in.w != 0 ? in.h / in.w : 1; break;
            case 3: q[6] = in.w; break;
            case 4: q[6] = in.h; break;
            case 5: q[6] = in.angle; break;
            case 6: q[6] = in.opacity; break;
            case 7: q[6] = 0; break;
            case 8: q[6] = in.x; q[7] = in.y; break;
            default: q[6] = 0; break;
        }
        q[9] = q[6]; q[10] = q[7];
    }
    private static double sinWave(int wave, double x) {
        double twoPi = Math.PI * 2.0, pi2 = Math.PI * 0.5, pi32 = Math.PI * 1.5;
        x = ((x % twoPi) + twoPi) % twoPi;
        switch (wave) {
            case 0: return Math.sin(x);
            case 1: return x <= pi2 ? x / pi2 : x <= pi32 ? 1.0 - (2.0 * (x - pi2) / Math.PI) : (x - pi32) / pi2 - 1.0;
            case 2: return 2.0 * x / twoPi - 1.0;
            case 3: return -2.0 * x / twoPi + 1.0;
            case 4: return x < Math.PI ? -1.0 : 1.0;
            default: return 0;
        }
    }
    private static void sinApply(GameData.Inst in, double[] q) {
        double wv = sinWave((int) q[2], q[5]);
        switch ((int) q[1]) {
            case 0: if (in.x != q[9]) q[6] += in.x - q[9]; in.x = q[6] + wv * q[4]; q[9] = in.x; break;
            case 1: if (in.y != q[9]) q[6] += in.y - q[9]; in.y = q[6] + wv * q[4]; q[9] = in.y; break;
            case 2: in.w = q[6] + wv * q[4]; in.h = in.w * q[8]; break;
            case 3: in.w = q[6] + wv * q[4]; break;
            case 4: in.h = q[6] + wv * q[4]; break;
            case 5: if (in.angle != q[9]) q[6] = clampAngle(q[6] + (in.angle - q[9])); in.angle = clampAngle(q[6] + wv * q[4]); q[9] = in.angle; break;
            case 6: in.opacity = Math.max(0, Math.min(1, q[6] + (wv * q[4]) / 100.0)); break;
            case 8:
                if (in.x != q[9]) q[6] += in.x - q[9];
                if (in.y != q[10]) q[7] += in.y - q[10];
                in.x = q[6] + Math.cos(in.angle) * wv * q[4];
                in.y = q[7] + Math.sin(in.angle) * wv * q[4];
                q[9] = in.x; q[10] = in.y; break;
            default: break;
        }
    }
    private void sinTick(GameData.Inst in, String name, double dt) {
        double[] st = sinState(in, name); if (st == null || st[0] == 0 || dt == 0) return;
        if (st[3] == 0) st[5] = 0;
        else st[5] = (st[5] + (dt / st[3]) * Math.PI * 2.0) % (Math.PI * 2.0);
        sinApply(in, st);
    }

    // ---- Anchor behaviour: [0:left, 1:top, 2:right, 3:bottom, 4:enabled, 5:xleft, 6:ytop, 7:xright, 8:ybottom, 9:rdiff, 10:bdiff, 11:inited]
    private double[] anchorState(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 12) {
            double[] q = new double[12];
            for (int k = 0; k < Math.min(5, p.length); k++) q[k] = p[k];
            if (p.length < 5) q[4] = 1;
            q[11] = 1;
            anchorCapture(in, q);
            in.beh.put(name, q); p = q;
        }
        return p;
    }
    private void anchorCapture(GameData.Inst in, double[] q) {
        double bl = in.x - in.hx * in.w, bt = in.y - in.hy * in.h, br = bl + in.w, bb = bt + in.h;
        q[5] = bl; q[6] = bt;
        q[7] = e.data.designW - bl; q[8] = e.data.designH - bt;
        q[9] = e.data.designW - br; q[10] = e.data.designH - bb;
    }
    private void anchorTick(GameData.Inst in, String name) {
        double[] st = anchorState(in, name);
        if (st == null || st[4] == 0 || in.layer == null) return;
        double[] tl = e.screenToLayer(in.layer, 0, 0), br = e.screenToLayer(in.layer, e.viewW, e.viewH);
        double vl = tl[0], vt = tl[1], vr = br[0], vb = br[1];
        if ((int) st[0] == 0) { double bl = in.x - in.hx * in.w; double dx = (vl + st[5]) - bl; if (dx != 0) in.x += dx; }
        else if ((int) st[0] == 1) { double bl = in.x - in.hx * in.w; double dx = (vr - st[7]) - bl; if (dx != 0) in.x += dx; }
        if ((int) st[1] == 0) { double bt = in.y - in.hy * in.h; double dy = (vt + st[6]) - bt; if (dy != 0) in.y += dy; }
        else if ((int) st[1] == 1) { double bt = in.y - in.hy * in.h; double dy = (vb - st[8]) - bt; if (dy != 0) in.y += dy; }
        if ((int) st[2] == 1) { double right = in.x - in.hx * in.w + in.w; double dw = (vr - st[9]) - right; if (dw != 0) in.w = Math.max(0, in.w + dw); }
        if ((int) st[3] == 1) { double bot = in.y - in.hy * in.h + in.h; double dh = (vb - st[10]) - bot; if (dh != 0) in.h = Math.max(0, in.h + dh); }
    }

    /** Fade (exact port of the original): [activeAtStart, fadeIn, wait, fadeOut, destroy, stage, stageTime, maxOpacity, maxOpacitySet]; stage 0 in, 1 wait, 2 out, 3 done. */
    private double[] fadeState(GameData.Inst in, String name) {
        if (in == null || name == null) return null;
        double[] p = in.beh.get(name); if (p == null) return null;
        if (p.length < 9) {
            p = Arrays.copyOf(p, 9); in.beh.put(name, p);
            double baseOp = in.opacity != 0 ? in.opacity : 1.0;
            if (in.type.index == 266) baseOp *= 0.55;
            p[7] = baseOp; p[8] = 0; p[6] = 0;
            boolean active = p[0] == 1; p[5] = active ? 0 : 3;
            if (active) { if (p[1] == 0) { p[5] = 1; if (p[2] == 0) p[5] = 2; } else in.opacity = 0; }
        }
        return p;
    }
    private void fadeStart(GameData.Inst in, double[] f) {
        f[5] = 0; f[6] = 0;
        if (f[1] == 0) { f[5] = 1; if (f[2] == 0) f[5] = 2; } else in.opacity = 0;
    }
    private void fadeTick(GameData.Inst in, double[] f, double dt) {
        f[6] += dt;
        if (f[5] == 0) {
            in.opacity = (f[6] / f[1]) * f[7];
            if (in.opacity >= f[7]) { in.opacity = f[7]; f[5] = 1; f[6] = 0; e.fire(in.type.index, "Fade.cnds.OnFadeInEnd", in); }
        }
        if (f[5] == 1 && f[6] >= f[2]) { f[5] = 2; f[6] = 0; e.fire(in.type.index, "Fade.cnds.OnWaitEnd", in); }
        if (f[5] == 2 && f[3] != 0) {
            in.opacity = f[7] - (f[6] / f[3]) * f[7];
            if (in.opacity < 0) { in.opacity = 0; f[5] = 3; f[6] = 0; e.fire(in.type.index, "Fade.cnds.OnFadeOutEnd", in); if (f[4] == 1) e.destroy(in); }
        }
    }

    private GameData.ParticleSystem particles(GameData.Inst in) {
        if (in == null || in.type.plugin != GameData.P_PARTICLES) return null;
        if (in.partSys == null) in.partSys = new GameData.ParticleSystem(in.partInitProps, in.x, in.y);
        return in.partSys;
    }
    private void tickParticles(double dt) {
        if (dt <= 0) return;
        for (int ti = 0, tn = e.particleTypes.size(); ti < tn; ti++) {
            GameData.Type t = e.particleTypes.get(ti);
            for (int k = t.live.size() - 1; k >= 0; k--) {
                GameData.Inst in = t.live.get(k);
                if (in.dead) continue;
                GameData.ParticleSystem ps = particles(in);
                if (ps == null) continue;
                // Skip emitting from off-screen layout template instances parked above y = -400
                boolean skipEmit = (in.y < -400.0);
                // Rising smoke emitters (t816 car smoke, t798 flare smoke) always drift upward instead of reversing downward from lifeSpeedRandom
                boolean keepUpward = (t.index == 816 || t.index == 798);
                if (ps.tick(in.x, in.y, in.angle, dt, skipEmit, keepUpward)) {
                    e.destroy(in);
                }
            }
        }
    }

    private void initBehaviors(GameData.Inst i) {
        if (i.type.plugin == GameData.P_PARTICLES) particles(i);
        for (int b = 0; b < i.type.bk.length; b++) {
            int kind = i.type.bk[b];
            String bn = i.type.behaviors.get(b);
            if (kind == Engine.K_FADE) fadeState(i, bn);
            else if (kind == Engine.K_SIN) sinState(i, bn);
            else if (kind == Engine.K_ANCHOR) anchorState(i, bn);
            else if (kind == Engine.K_ROTATE) rotateState(i, bn);
        }
    }
    void initLayoutInstances() {
        if (e.layout == null) return;
        for (GameData.Layer ly : e.layout.layers)
            for (GameData.Inst i : ly.insts) initBehaviors(i);
    }
    public void initCreated(GameData.Inst i) {
        // behaviours that change the look must be initialised now, otherwise the new object is drawn once at full opacity before its fade-in starts (flicker)
        initBehaviors(i);
    }
    public void fireCreated(GameData.Inst i) {
        e.fire(i.type.index, "Sprite.cnds.OnCreated", i);
    }
    public void onCreated(GameData.Inst i) {
        initCreated(i);
        fireCreated(i);
    }

    /** Plays sprite animations: frame durations are relative, speed is in frames per second (like the original). */
    private void animate(double dt) {
        for (GameData.Type t : e.animTypes) {
            for (int k = 0; k < t.live.size(); k++) {
                GameData.Inst in = t.live.get(k);
                if (in.dead || in.animStopped) continue;
                if ((in.anim == null || !t.anims.containsKey(in.anim)) && !t.anims.isEmpty()) {
                    in.anim = t.firstAnimName != null ? t.firstAnimName : t.anims.keySet().iterator().next();
                }
                if (in.anim == null) continue;
                if (in.acache != in.anim) { in.acache = in.anim; in.afr = t.anims.get(in.anim); in.aap = t.animProps.get(in.anim); }
                List<GameData.Frame> fr = in.afr; double[] ap = in.aap;
                if (fr == null || fr.size() < 2 || ap == null) continue;
                double speed = in.animSpeed >= 0 ? in.animSpeed : ap[0]; if (speed <= 0) continue;
                in.animAcc += dt * speed;
                int guard = 0;
                int startFrame = in.frame;
                GameData.Frame startF = fr.get(Math.max(0, Math.min(startFrame, fr.size() - 1)));
                while (guard++ < 8) {
                    GameData.Frame f = fr.get(Math.max(0, Math.min(in.frame, fr.size() - 1))); double d = f.dur <= 0 ? 1 : f.dur;
                    if (in.animAcc < d) break;
                    in.animAcc -= d; in.frame++;
                    if (in.frame >= fr.size()) {
                        if (ap[1] != 0) in.frame = (int) Math.max(0, Math.min(fr.size() - 1, ap[2]));
                        else { in.frame = fr.size() - 1; in.animStopped = true; e.fire(t.index, "Sprite.cnds.OnAnimFinished", in, in.anim); break; }
                    }
                }
                if (in.frame != startFrame) applyFrameChange(in, startF, fr.get(Math.max(0, Math.min(in.frame, fr.size() - 1))));
            }
        }
    }

    public void updateBehaviors(double dt) {
        audioTick();
        timerTick(dt);
        animate(dt);
        updateBehaviors0(dt);
        updatePins();
    }
    private void updateBehaviors0(double dt) {
        for (GameData.Type t : e.tickTypes) {
            for (int k = 0; k < t.live.size(); k++) {
                GameData.Inst in = t.live.get(k);
                if (in.dead) continue;
                for (int b = 0; b < t.bk.length; b++) {
                    int kind = t.bk[b];
                    if (kind == Engine.K_NONE || kind == Engine.K_PIN || kind == Engine.K_SCROLLTO || kind == Engine.K_DRAG || kind == Engine.K_SOLID || kind == Engine.K_TIMER) continue;
                    if (kind == Engine.K_TURRET) { turretTick(in, t.behaviors.get(b), dt); continue; }
                    if (kind == Engine.K_CAR) { carTick(in, t.behaviors.get(b), dt); continue; }
                    if (kind == Engine.K_FLASH) { flashTick(in, t.behaviors.get(b), dt); continue; }
                    if (kind == Engine.K_ROTATE) { rotateTick(in, t.behaviors.get(b), dt); continue; }
                    if (kind == Engine.K_SIN) { sinTick(in, t.behaviors.get(b), dt); continue; }
                    if (kind == Engine.K_ANCHOR) { anchorTick(in, t.behaviors.get(b)); continue; }
                    if (kind == Engine.K_BOUND) {                              // BoundToLayout: the object stays inside the layout
                        double l0 = in.x - in.hx * in.w, t0 = in.y - in.hy * in.h;
                        if (l0 < 0) in.x -= l0; else if (l0 + in.w > e.layout.w) in.x -= l0 + in.w - e.layout.w;
                        if (t0 < 0) in.y -= t0; else if (t0 + in.h > e.layout.h) in.y -= t0 + in.h - e.layout.h;
                        continue;
                    }
                    if (kind == Engine.K_DESTROYOUT) {                       // destroyed once it is completely outside the layout
                        double l0 = in.x - in.hx * in.w, t0 = in.y - in.hy * in.h, r0 = l0 + in.w, b0 = t0 + in.h;
                        if (in.layer != null && (r0 < 0 || b0 < 0 || l0 > e.layout.w || t0 > e.layout.h)) e.destroy(in);
                        continue;
                    }
                    String name = t.behaviors.get(b);
                    double[] st = in.beh.get(name); if (st == null) continue;
                    if (kind == Engine.K_BULLET) {
                        bulletTick(in, name, dt);
                    } else if (kind == Engine.K_EIGHTDIR) {
                        double[] m = eightDir(in, name);
                        if (m[6] != 0) {
                            double ax = m[12] - m[11], ay = m[14] - m[13];
                            if (ax != 0 || ay != 0) { double len = Math.hypot(ax, ay); m[7] += ax / len * m[1] * dt; m[8] += ay / len * m[1] * dt; }
                            else if (m[9] == 0) { double sp = Math.hypot(m[7], m[8]); if (sp > 0) { double ns = Math.max(0, sp - m[2] * dt); m[7] *= ns / sp; m[8] *= ns / sp; } }
                            double sp = Math.hypot(m[7], m[8]); if (sp > m[0] && sp > 0) { m[7] *= m[0] / sp; m[8] *= m[0] / sp; }
                            boolean hasSolids = !e.solidTypes.isEmpty();
                            if (hasSolids && solidHit(in)) pushOutSolidNearest(in, 24);  // free asymmetric pivot after SetAngle next to walls/cars
                            double dx = m[7] * dt, dy = m[8] * dt;
                            int steps = Math.max(1, Math.min(12, (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) / 2.0)));
                            double sdx = dx / steps, sdy = dy / steps;
                            for (int stp = 0; stp < steps; stp++) {
                                if (sdx != 0) {
                                    double ox = in.x;
                                    in.x = ox + sdx;
                                    if (hasSolids && solidHit(in)) {
                                        double lo = 0, hi = sdx;
                                        for (int q = 0; q < 4; q++) {
                                            double mid = (lo + hi) * 0.5;
                                            in.x = ox + mid;
                                            if (solidHit(in)) hi = mid; else lo = mid;
                                        }
                                        in.x = ox + lo;
                                        m[7] = 0; sdx = 0;
                                    }
                                }
                                if (sdy != 0) {
                                    double oy = in.y;
                                    in.y = oy + sdy;
                                    if (hasSolids && solidHit(in)) {
                                        double lo = 0, hi = sdy;
                                        for (int q = 0; q < 4; q++) {
                                            double mid = (lo + hi) * 0.5;
                                            in.y = oy + mid;
                                            if (solidHit(in)) hi = mid; else lo = mid;
                                        }
                                        in.y = oy + lo;
                                        m[8] = 0; sdy = 0;
                                    }
                                }
                                if (sdx == 0 && sdy == 0) break;
                            }
                        }
                        m[9] = 0; m[11] = m[12] = m[13] = m[14] = 0;
                    } else if (kind == Engine.K_FADE) {
                        double[] f = fadeState(in, name); if (f != null) fadeTick(in, f, dt);
                    }
                }
            }
        }
        tickParticles(dt);
    }
    /** Pinned objects follow the object they were pinned to (runs after all movement, twice for pin chains). */
    /** Refreshes stored Pin relative offsets for all instances currently pinned to target (after programmatic UI alignment). */
    void refreshPinsTo(GameData.Inst target) {
        if (target == null) return;
        for (GameData.Type t : e.pinTypes) {
            for (int k = 0; k < t.live.size(); k++) {
                GameData.Inst in = t.live.get(k);
                if (in.dead) continue;
                for (int b = 0; b < t.bk.length; b++) {
                    if (t.bk[b] != Engine.K_PIN) continue;
                    double[] p = in.beh.get(t.behaviors.get(b));
                    if (p == null || p.length < 7 || (int) p[0] != target.uid) continue;
                    p[2] = in.x - target.x; p[3] = in.y - target.y;
                    p[4] = in.angle - target.angle;
                    p[5] = Math.hypot(p[2], p[3]);
                    p[6] = Math.atan2(p[3], p[2]) - target.angle;
                }
            }
        }
    }
    void updatePins() {
        boolean anyTouch = !e.touches.isEmpty();
        for (int pass = 0; pass < 3; pass++) {
            boolean moved = false;
            for (int ti = 0, tn = e.pinTypes.size(); ti < tn; ti++) {
                GameData.Type t = e.pinTypes.get(ti);
                List<GameData.Inst> live = t.live;
                int ln = live.size();
                if (ln == 0) continue;
                boolean checkDrag = anyTouch && t.hasDrag;
                for (int b = 0; b < t.bk.length; b++) {
                    if (t.bk[b] != Engine.K_PIN) continue;
                    String name = t.behaviors.get(b);
                    for (int k = 0; k < ln; k++) {
                        GameData.Inst in = live.get(k);
                        if (in.dead) continue;
                        double[] st = in.beh.get(name);
                        if (st == null || st.length < 5 || (checkDrag && isAnyDragging(in))) continue;
                        GameData.Inst o = e.byUid((int) st[0]);
                        if (o == null) { in.beh.put(name, new double[0]); continue; }       // pinned-to object was destroyed
                        double ox = in.x, oy = in.y, oa = in.angle;
                        double mode = st[1];
                        if (mode == 0 || mode == 3) { double c = Math.cos(o.angle), sn = Math.sin(o.angle); in.x = o.x + st[2] * c - st[3] * sn; in.y = o.y + st[2] * sn + st[3] * c; }
                        else if (mode == 1) { in.x = o.x + st[2]; in.y = o.y + st[3]; }
                        if (mode == 0 || mode == 2 || mode == 3) in.angle = o.angle + st[4];
                        if (in.x != ox || in.y != oy || in.angle != oa) {
                            moved = true;
                            if (t.isSolid) markSolidGridDirty();
                        }
                    }
                }
            }
            if (!moved) break;
        }
    }
    private final Map<String, String> kinds = new HashMap<String, String>();
    private String kindOf(GameData.Type t, int b) {
        String key = t.index + ":" + b; String k = kinds.get(key);
        if (k == null) { k = e.fn[Integer.parseInt(t.behaviorKinds.get(b))]; k = k.replaceFirst("^(\\w+).*", "$1"); kinds.put(key, k); }
        return k;
    }
}
