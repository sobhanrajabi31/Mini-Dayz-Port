package com.minidayz.port;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the exported Construct 2 project (data.js) into plain Java objects. */
public final class GameData {
    /** Plugin indices as ordered in cr.getObjectRefTable() of the exported runtime. */
    public static final int P_NINEPATCH = 0, P_AUDIO = 3, P_TILEDBG = 12, P_SPRITEFONT = 13, P_TILEMAP = 14,
            P_TEXTBOX = 16, P_TEXT = 17, P_PARTICLES = 18, P_SPRITE = 19;
    public static final int EFF_NONE = 0, EFF_GRAYSCALE = 1, EFF_HSL = 2, EFF_OUTLINE = 3,
            EFF_SETCOLOR = 4, EFF_TINT = 5, EFF_OVERLAY = 6;

    public static int shaderKind(String id) {
        if (id == null) return EFF_NONE;
        switch (id.toLowerCase()) {
            case "grayscale": return EFF_GRAYSCALE;
            case "hsladjust": return EFF_HSL;
            case "outline": return EFF_OUTLINE;
            case "setcolor": return EFF_SETCOLOR;
            case "tint": return EFF_TINT;
            case "overlay": return EFF_OVERLAY;
            default: return EFF_NONE;
        }
    }

    public static boolean effectParamIsPercent(int kind, int idx) {
        return kind == EFF_GRAYSCALE || kind == EFF_HSL || kind == EFF_SETCOLOR || kind == EFF_TINT;
    }

    public static double[] defaultEffectParams(int kind) {
        switch (kind) {
            case EFF_GRAYSCALE: return new double[]{ 0.0 };
            case EFF_HSL:       return new double[]{ 0.0, 1.0, 1.0 };
            case EFF_OUTLINE:   return new double[]{ 0.0, 0.0, 0.0, 0.0, 0.0 };
            case EFF_SETCOLOR:  return new double[]{ 1.0, 1.0, 1.0 };
            case EFF_TINT:      return new double[]{ 1.0, 1.0, 1.0 };
            default:            return new double[0];
        }
    }

    public static final class Frame {
        public String file; public int ox, oy, w, h; public double hx, hy, dur = 1;
        public double[] poly;                                             // collision polygon: x,y pairs relative to the hotspot, in units of the object size (null = box)
        public List<Object[]> pts = new ArrayList<Object[]>();        // image points: {name, x, y} (normalised)
    }
    public static final class Type {
        public String name; public int plugin; public String tex;   // texture file for TiledBg/NinePatch/Tilemap
        public double[][] tilePolys;                                      // Tilemap: collision polygon per tile id (x,y pairs normalised to the tile), null = none
        public boolean isFamily; public int varCount;                    // Construct 2 families: shared events/behaviours/variables for several object types
        public final List<Type> members = new ArrayList<Type>(), families = new ArrayList<Type>();
        public final Map<Type, Integer> famVarOff = new HashMap<Type, Integer>();   // member only: offset of each family's variables in the instance variable array
        public List<Type> container;                                      // Construct 2 containers: types that are created / destroyed together
        public List<String> behAll = new ArrayList<String>();             // every behaviour slot of an instance (family behaviours first), aligned with the layout data
        // ---- engine (phase 3) ----
        public boolean global;                                          // instances survive layout changes
        public boolean isSolid, hasDrag, isDepthObstacle, isCarOrBuilding;
        public int treeIdx = -1;
        public int[] bk = new int[0];                                   // behaviour kind per behaviour (engine constants)
        public int index, instVarCount; public List<String> behaviors = new ArrayList<String>();
        public List<String> behaviorKinds = new ArrayList<String>();   // refs-table name of each behaviour
        public final List<Inst> live = new ArrayList<Inst>();           // living instances
        public boolean solAll = true; public List<Inst> sol = new ArrayList<Inst>();  // selected-object list
        public Map<String, List<Frame>> anims = new LinkedHashMap<String, List<Frame>>();
        public Map<String, double[]> animProps = new LinkedHashMap<String, double[]>();   // {speed, loop, repeatTo, pingpong}
        public List<Frame> firstAnim;
        public String firstAnimName;
        public String[] effectNames;
        public int[] effectKinds;

        public int effectIndex(String name) {
            if (name == null || effectNames == null) return -1;
            for (int i = 0; i < effectNames.length; i++) {
                if (name.equalsIgnoreCase(effectNames[i])) return i;
            }
            return -1;
        }
    }
    /** Construct 2 Particles plugin runtime state (compact primitive arrays, zero per-particle GC allocation). */
    public static final class ParticleSystem {
        public static final int MAX_PARTICLES = 256;
        public double rate, sprayCone, initSpeed, initSize, initOpacity, growRate;
        public double xRandom, yRandom, speedRandom, sizeRandom, growRandom;
        public double acc, g, lifeAngleRandom, lifeSpeedRandom, lifeOpacityRandom, timeout;
        public int sprayType, destroyMode; // sprayType: 0=continuous, 1=one-shot; destroyMode: 0=fade, 1=timeout, 2=stopped
        public boolean spraying = true, firstTick = true;
        public double createCounter;
        public final double[] px = new double[MAX_PARTICLES], py = new double[MAX_PARTICLES];
        public final double[] pspeed = new double[MAX_PARTICLES], pangle = new double[MAX_PARTICLES];
        public final double[] popacity = new double[MAX_PARTICLES], pgrow = new double[MAX_PARTICLES];
        public final double[] psize = new double[MAX_PARTICLES], pgs = new double[MAX_PARTICLES];
        public final double[] page = new double[MAX_PARTICLES];
        public int count;
        public double boxL, boxT, boxR, boxB;

        public ParticleSystem(double[] props, double ix, double iy) {
            if (props != null && props.length >= 19) {
                rate = props[0];
                sprayCone = Math.toRadians(props[1]);
                sprayType = (int) props[2];
                initSpeed = props[3];
                initSize = props[4];
                initOpacity = props[5] / 100.0;
                growRate = props[6];
                xRandom = props[7];
                yRandom = props[8];
                speedRandom = props[9];
                sizeRandom = props[10];
                growRandom = props[11];
                acc = props[12];
                g = props[13];
                lifeAngleRandom = props[14];
                lifeSpeedRandom = props[15];
                lifeOpacityRandom = props[16];
                destroyMode = (int) props[17];
                timeout = props[18];
            } else {
                rate = 0; initSize = 8; initOpacity = 1.0; timeout = 1.0;
            }
            boxL = boxR = ix; boxT = boxB = iy;
            if (sprayType == 1) {
                int n = Math.max(0, Math.min(MAX_PARTICLES, (int) Math.round(rate)));
                for (int k = 0; k < n; k++) {
                    px[k] = ix; py[k] = iy; popacity[k] = 0.0; psize[k] = initSize;
                }
                count = n;
            }
        }

        public void setRate(double r, double ix, double iy) {
            rate = Math.max(0.0, r);
            if (sprayType == 1 && firstTick) {
                int want = Math.max(0, Math.min(MAX_PARTICLES, (int) Math.round(rate)));
                for (int k = count; k < want; k++) {
                    px[k] = ix; py[k] = iy; popacity[k] = 0.0; psize[k] = initSize;
                }
                count = want;
            }
        }

        public void initParticle(int k, double ox, double oy, double oang) {
            px[k] = ox - xRandom * 0.5 + Math.random() * xRandom;
            py[k] = oy - yRandom * 0.5 + Math.random() * yRandom;
            pspeed[k] = initSpeed - speedRandom * 0.5 + Math.random() * speedRandom;
            pangle[k] = oang - sprayCone * 0.5 + Math.random() * sprayCone;
            popacity[k] = initOpacity;
            psize[k] = initSize - sizeRandom * 0.5 + Math.random() * sizeRandom;
            pgrow[k] = growRate - growRandom * 0.5 + Math.random() * growRandom;
            pgs[k] = 0.0;
            page[k] = 0.0;
        }

        /** Advances particles by dt seconds; returns true when a one-shot emitter has finished and should be destroyed. */
        public boolean tick(double ox, double oy, double oang, double dt, boolean skipEmit) {
            return tick(ox, oy, oang, dt, skipEmit, false);
        }
        public boolean tick(double ox, double oy, double oang, double dt, boolean skipEmit, boolean keepPositiveSpeed) {
            if (sprayType == 0 && spraying && !skipEmit && rate > 0 && dt > 0) {
                createCounter += dt * rate;
                int n = (int) Math.floor(createCounter);
                createCounter -= n;
                if (n > 32) n = 32;
                for (int k = 0; k < n && count < MAX_PARTICLES; k++) {
                    initParticle(count++, ox, oy, oang);
                }
            }
            boxL = boxR = ox; boxT = boxB = oy;
            int j = 0;
            for (int k = 0; k < count; k++) {
                if (sprayType == 1 && firstTick) initParticle(k, ox, oy, oang);
                double x = px[k], y = py[k], sp = pspeed[k], ang = pangle[k];
                double op = popacity[k], gr = pgrow[k], sz = psize[k], gs = pgs[k], ag = page[k];
                x += Math.cos(ang) * sp * dt;
                y += Math.sin(ang) * sp * dt + gs * dt;
                sp += acc * dt;
                sz += gr * dt;
                gs += g * dt;
                ag += dt;
                if (sz < 1.0) continue;
                if (lifeAngleRandom != 0.0) ang += (Math.random() - 0.5) * lifeAngleRandom * dt;
                if (lifeSpeedRandom != 0.0) sp += (Math.random() - 0.5) * lifeSpeedRandom * dt;
                if (keepPositiveSpeed && sp < 14.0) sp = 14.0;
                if (lifeOpacityRandom != 0.0) {
                    op += (Math.random() - 0.5) * lifeOpacityRandom * dt;
                    if (op < 0.0) op = 0.0; else if (op > 1.0) op = 1.0;
                }
                if (destroyMode <= 1 && ag >= timeout) continue;
                if (destroyMode == 2 && sp <= 0.0) continue;
                px[j] = x; py[j] = y; pspeed[j] = sp; pangle[j] = ang;
                popacity[j] = op; pgrow[j] = gr; psize[j] = sz; pgs[j] = gs; page[j] = ag;
                double hs = sz * 0.5;
                if (x - hs < boxL) boxL = x - hs;
                if (x + hs > boxR) boxR = x + hs;
                if (y - hs < boxT) boxT = y - hs;
                if (y + hs > boxB) boxB = y + hs;
                j++;
            }
            count = j;
            firstTick = false;
            return sprayType == 1 && count == 0;
        }
    }
    public static final class Inst implements Cloneable {
        public Type type; public int uid;
        public double x, y, w, h, angle, opacity, hx, hy;
        public boolean visible = true, collisionsEnabled = true; public String anim; public int frame, blendMode;
        // ---- engine (phase 3) ----
        public Object[] vars = new Object[0]; public Layer layer; public boolean dead; public List<Object> props;
        public Object textCache;                                          // TextLayout cache (never copied)
        public List<Inst> partners;                                       // container siblings (created / destroyed together)
        public double animAcc, animSpeed = -1; public boolean animStopped;      // sprite animation playback state
        public String acache; public List<Frame> afr; public double[] aap;       // cached animation lookup
        public java.util.Map<String, double[]> beh = new java.util.HashMap<String, double[]>();   // behaviour state by behaviour name
        public Inst copy() {
            try { Inst c = (Inst) super.clone(); c.vars = vars.clone(); c.partners = null; c.textCache = null; c.partSys = null; if (tiles != null) c.tiles = tiles.clone(); if (partInitProps != null) c.partInitProps = partInitProps.clone(); c.beh = new java.util.HashMap<String, double[]>();   // tiles are per instance
                  if (effEnabled != null) c.effEnabled = effEnabled.clone();
                  if (effParams != null) { c.effParams = new double[effParams.length][]; for (int k = 0; k < effParams.length; k++) if (effParams[k] != null) c.effParams[k] = effParams[k].clone(); }
                  for (java.util.Map.Entry<String, double[]> e : beh.entrySet()) c.beh.put(e.getKey(), e.getValue().clone()); return c;
            } catch (CloneNotSupportedException e) { throw new RuntimeException(e); }
        }
        // Effects
        public boolean[] effEnabled;
        public double[][] effParams;
        public void ensureEffects() {
            if (type == null || type.effectKinds == null || type.effectKinds.length == 0 || effEnabled != null) return;
            int n = type.effectKinds.length;
            effEnabled = new boolean[n];
            effParams = new double[n][];
            for (int k = 0; k < n; k++) {
                effEnabled[k] = true;
                effParams[k] = defaultEffectParams(type.effectKinds[k]);
            }
        }
        // Text
        public String text, font, color; public int halign, valign, lineOffset;
        // SpriteFont2
        public int sfCharW, sfCharH, sfCharSpace, sfLineH; public double sfScale = 1.0, sfHueShift; public String sfCharset;
        // Particles
        public double[] partInitProps; public ParticleSystem partSys;
        // Tilemap
        public int mapW, mapH, tileW, tileH, tileXOff, tileYOff, tileXSp, tileYSp; public int[] tiles;
        // NinePatch
        public int mL, mR, mT, mB;
    }
    public static final class Layer {
        public String name; public boolean visible, forceOwnTexture; public double opacity, parallaxX, parallaxY, zoomRate; public double scale = 1;   // scale: SetLayerScale (the game scales its GUI layers on small screens)
        public List<Inst> insts = new ArrayList<Inst>();
    }
    public static final class Layout {
        public String name, sheet; public int w, h; public List<Layer> layers = new ArrayList<Layer>(); public List<Inst> nonWorld = new ArrayList<Inst>();
        public String[] effectNames; public int[] effectKinds; public boolean[] effectEnabled; public double[][] effectParams;
        public int effectIndex(String n) {
            if (n == null || effectNames == null) return -1;
            for (int i = 0; i < effectNames.length; i++) if (n.equalsIgnoreCase(effectNames[i])) return i;
            return -1;
        }
        public Layout copy() {
            Layout l = new Layout(); l.name = name; l.sheet = sheet; l.w = w; l.h = h;
            l.effectNames = effectNames; l.effectKinds = effectKinds;
            if (effectEnabled != null) l.effectEnabled = effectEnabled.clone();
            if (effectParams != null) { l.effectParams = new double[effectParams.length][]; for (int k = 0; k < effectParams.length; k++) if (effectParams[k] != null) l.effectParams[k] = effectParams[k].clone(); }
            for (Layer y : layers) { Layer n = new Layer(); n.name = y.name; n.visible = y.visible; n.forceOwnTexture = y.forceOwnTexture; n.opacity = y.opacity; n.parallaxX = y.parallaxX; n.parallaxY = y.parallaxY; n.zoomRate = y.zoomRate; n.scale = y.scale;
                for (Inst i : y.insts) { Inst c = i.copy(); c.layer = n; n.insts.add(c); } l.layers.add(n); }
            for (Inst i : nonWorld) l.nonWorld.add(i.copy());
            return l;
        }
    }

    public final List<Type> types = new ArrayList<Type>();
    public final List<Layout> layouts = new ArrayList<Layout>();
    /** Design ("original") size of the project; the parallax origin is its centre. */
    public int designW = 1024, designH = 768;
    /** Audio plugin properties from data.js: [timescale, saveload, playInBg, panModel, distModel, listenerZ, refDist, maxDist, rolloff]. */
    public double[] audioProps;

    public static GameData parse(String dataJs) { return parse(Json.parseEmbedded(dataJs)); }

    @SuppressWarnings("unchecked")
    public static GameData parse(Object rootObj) {
        Map<String, Object> root = (Map<String, Object>) rootObj;
        List<Object> pm = (List<Object>) root.get("project");
        GameData d = new GameData();
        d.designW = i(pm.get(10)); d.designH = i(pm.get(11));
        for (Object o : (List<Object>) pm.get(3)) {
            List<Object> t = (List<Object>) o;
            Type ty = new Type();
            ty.name = (String) t.get(0); ty.plugin = i(t.get(1));
            if (t.size() > 13 && t.get(13) instanceof List) { List<Object> tp = (List<Object>) t.get(13); ty.tilePolys = new double[tp.size()][];
                for (int q = 0; q < tp.size(); q++) if (tp.get(q) instanceof List) { List<Object> pl = (List<Object>) tp.get(q); double[] arr = new double[pl.size()]; for (int r = 0; r < arr.length; r++) arr[r] = n(pl.get(r)); if (arr.length >= 6) ty.tilePolys[q] = arr; } } ty.isFamily = truthy(t.get(2)); ty.varCount = t.get(3) instanceof List ? ((List<Object>) t.get(3)).size() : 0; ty.index = d.types.size(); ty.instVarCount = i(t.get(4)); ty.global = t.size() > 9 && Boolean.TRUE.equals(t.get(9));
            if (t.size() > 8 && t.get(8) instanceof List) for (Object bo : (List<Object>) t.get(8)) { List<Object> b = (List<Object>) bo; ty.behaviors.add((String) b.get(0)); ty.behaviorKinds.add(String.valueOf(i(b.get(1)))); }
            ty.behAll.addAll(ty.behaviors);
            if (t.size() > 6 && t.get(6) instanceof List) ty.tex = (String) ((List<Object>) t.get(6)).get(0);
            if (ty.plugin == P_SPRITE && t.get(7) instanceof List) {
                for (Object ao : (List<Object>) t.get(7)) {
                    List<Object> a = (List<Object>) ao;
                    List<Frame> frames = new ArrayList<Frame>();
                    for (Object fo : (List<Object>) a.get(7)) {
                        List<Object> f = (List<Object>) fo;
                        Frame fr = new Frame();
                        fr.file = (String) f.get(0); fr.ox = i(f.get(2)); fr.oy = i(f.get(3));
                        fr.w = i(f.get(4)); fr.h = i(f.get(5)); fr.hx = n(f.get(7)); fr.hy = n(f.get(8)); fr.dur = n(f.get(6));
                        if (f.size() > 9 && f.get(9) instanceof List) for (Object po : (List<Object>) f.get(9)) { List<Object> pp = (List<Object>) po; fr.pts.add(new Object[]{pp.get(0), n(pp.get(1)), n(pp.get(2))}); }
                        if (f.size() > 10 && f.get(10) instanceof List && ((List<Object>) f.get(10)).size() >= 6) { List<Object> pl = (List<Object>) f.get(10); fr.poly = new double[pl.size()]; for (int q = 0; q < fr.poly.length; q++) fr.poly[q] = n(pl.get(q)); }
                        frames.add(fr);
                    }
                    String aname = (String) a.get(0);
                    ty.anims.put(aname, frames);
                    ty.animProps.put(aname, new double[]{n(a.get(1)), a.get(2) instanceof Boolean ? (((Boolean) a.get(2)) ? 1 : 0) : n(a.get(2)), n(a.get(4)), a.get(5) instanceof Boolean ? (((Boolean) a.get(5)) ? 1 : 0) : n(a.get(5))});
                    if (ty.firstAnim == null) { ty.firstAnim = frames; ty.firstAnimName = aname; }
                }
            }
            if (ty.plugin == P_AUDIO && t.size() > 14 && t.get(14) instanceof List) {
                List<Object> ap = (List<Object>) t.get(14);
                d.audioProps = new double[ap.size()];
                for (int q = 0; q < ap.size(); q++) d.audioProps[q] = ap.get(q) instanceof Double ? (Double) ap.get(q) : 0.0;
            }
            if (t.size() > 12 && t.get(12) instanceof List) {
                List<Object> effs = (List<Object>) t.get(12);
                if (!effs.isEmpty()) {
                    ty.effectNames = new String[effs.size()];
                    ty.effectKinds = new int[effs.size()];
                    for (int ei = 0; ei < effs.size(); ei++) {
                        List<Object> ef = (List<Object>) effs.get(ei);
                        ty.effectKinds[ei] = shaderKind((String) ef.get(0));
                        ty.effectNames[ei] = (String) ef.get(1);
                    }
                }
            }
            d.types.add(ty);
        }
        // ---- families: members get the family behaviours (first) and variables (first, in family order)
        if (pm.size() > 4 && pm.get(4) instanceof List) for (Object fo : (List<Object>) pm.get(4)) {
            List<Object> f = (List<Object>) fo; Type ft = d.types.get(i(f.get(0)));
            for (int k = 1; k < f.size(); k++) { Type mt = d.types.get(i(f.get(k))); mt.families.add(ft); ft.members.add(mt); }
        }
        for (Type mt : d.types) {
            if (mt.isFamily || mt.families.isEmpty()) continue;
            List<String> names = new ArrayList<String>(), kinds = new ArrayList<String>(), all = new ArrayList<String>(); int off = 0;
            for (Type ft : mt.families) {
                mt.famVarOff.put(ft, off); off += ft.varCount;
                for (int b = 0; b < ft.behaviors.size(); b++) { all.add(ft.behaviors.get(b)); if (!names.contains(ft.behaviors.get(b))) { names.add(ft.behaviors.get(b)); kinds.add(ft.behaviorKinds.get(b)); } }
            }
            for (int b = 0; b < mt.behaviors.size(); b++) { all.add(mt.behaviors.get(b)); if (!names.contains(mt.behaviors.get(b))) { names.add(mt.behaviors.get(b)); kinds.add(mt.behaviorKinds.get(b)); } }
            mt.behaviors = names; mt.behaviorKinds = kinds; mt.behAll = all;
            // Propagate family effects onto member types (avoiding duplicates by name)
            List<String> eNames = new ArrayList<String>();
            List<Integer> eKinds = new ArrayList<Integer>();
            if (mt.effectNames != null) {
                for (int ei = 0; ei < mt.effectNames.length; ei++) { eNames.add(mt.effectNames[ei]); eKinds.add(mt.effectKinds[ei]); }
            }
            for (Type ft : mt.families) {
                if (ft.effectNames == null) continue;
                for (int ei = 0; ei < ft.effectNames.length; ei++) {
                    String en = ft.effectNames[ei];
                    boolean dup = false;
                    for (int x = 0; x < eNames.size(); x++) if (eNames.get(x).equalsIgnoreCase(en)) { dup = true; break; }
                    if (!dup) { eNames.add(en); eKinds.add(ft.effectKinds[ei]); }
                }
            }
            if (!eNames.isEmpty()) {
                mt.effectNames = eNames.toArray(new String[0]);
                mt.effectKinds = new int[eKinds.size()];
                for (int ei = 0; ei < eKinds.size(); ei++) mt.effectKinds[ei] = eKinds.get(ei);
            }
        }
        // ---- containers
        if (pm.size() > 28 && pm.get(28) instanceof List) for (Object co : (List<Object>) pm.get(28)) {
            List<Type> group = new ArrayList<Type>(); for (Object k : (List<Object>) co) group.add(d.types.get(i(k)));
            for (Type ct : group) ct.container = group;
        }
        for (Object lo : (List<Object>) pm.get(5)) {
            List<Object> lm = (List<Object>) lo;
            Layout l = new Layout();
            l.name = (String) lm.get(0); l.w = i(lm.get(1)); l.h = i(lm.get(2)); l.sheet = (String) lm.get(4);
            if (lm.size() > 8 && lm.get(8) instanceof List) {
                List<Object> le = (List<Object>) lm.get(8);
                if (!le.isEmpty()) {
                    l.effectNames = new String[le.size()];
                    l.effectKinds = new int[le.size()];
                    l.effectEnabled = new boolean[le.size()];
                    l.effectParams = new double[le.size()][];
                    for (int ei = 0; ei < le.size(); ei++) {
                        List<Object> ef = (List<Object>) le.get(ei);
                        int kd = shaderKind((String) ef.get(0));
                        l.effectKinds[ei] = kd;
                        l.effectNames[ei] = (String) ef.get(1);
                        l.effectEnabled[ei] = true;
                        double[] dp = defaultEffectParams(kd);
                        if (ef.size() > 2 && ef.get(2) instanceof List) {
                            List<Object> ep = (List<Object>) ef.get(2);
                            for (int pi = 0; pi < ep.size() && pi < dp.length; pi++) dp[pi] = n(ep.get(pi));
                        }
                        l.effectParams[ei] = dp;
                    }
                }
            }
            for (Object yo : (List<Object>) lm.get(6)) {
                List<Object> ym = (List<Object>) yo;
                Layer ly = new Layer();
                ly.name = (String) ym.get(0); ly.visible = Boolean.TRUE.equals(ym.get(3)); ly.forceOwnTexture = ym.size() > 9 && Boolean.TRUE.equals(ym.get(9));
                ly.parallaxX = n(ym.get(6)); ly.parallaxY = n(ym.get(7)); ly.opacity = n(ym.get(8)); ly.zoomRate = n(ym.get(11));
                for (Object io : (List<Object>) ym.get(14)) {
                    List<Object> im = (List<Object>) io;
                    List<Object> wm = (List<Object>) im.get(0);
                    Inst in = new Inst();
                    in.type = d.types.get(i(im.get(1))); in.uid = i(im.get(2));
                    in.vars = vars(im.size() > 3 ? im.get(3) : null);
                    if (im.size() > 4 && im.get(4) instanceof List) { List<Object> bl = (List<Object>) im.get(4);
                        for (int bi = 0; bi < bl.size() && bi < in.type.behAll.size(); bi++) { List<Object> bp = (List<Object>) bl.get(bi); double[] arr = new double[bp.size()];
                            for (int k = 0; k < arr.length; k++) arr[k] = bp.get(k) instanceof Double ? (Double) bp.get(k) : bp.get(k) instanceof Boolean ? (((Boolean) bp.get(k)) ? 1 : 0) : 0; if (!in.beh.containsKey(in.type.behAll.get(bi))) in.beh.put(in.type.behAll.get(bi), arr); } }
                    in.x = n(wm.get(0)); in.y = n(wm.get(1)); in.w = n(wm.get(3)); in.h = n(wm.get(4));
                    in.angle = n(wm.get(6)); in.opacity = n(wm.get(7)); in.hx = n(wm.get(8)); in.hy = n(wm.get(9));
                    in.blendMode = wm.size() > 10 ? i(wm.get(10)) : 0;
                    if (in.type.effectKinds != null && in.type.effectKinds.length > 0) {
                        in.ensureEffects();
                        if (wm.size() > 12 && wm.get(12) instanceof List) {
                            List<Object> epList = (List<Object>) wm.get(12);
                            for (int ei = 0; ei < epList.size() && ei < in.effParams.length; ei++) {
                                if (epList.get(ei) instanceof List) {
                                    List<Object> ep = (List<Object>) epList.get(ei);
                                    for (int pi = 0; pi < ep.size() && pi < in.effParams[ei].length; pi++) {
                                        in.effParams[ei][pi] = n(ep.get(pi));
                                    }
                                }
                            }
                        }
                    }
                    List<Object> pr = (im.size() > 5 && im.get(5) instanceof List) ? (List<Object>) im.get(5) : null;
                    if (pr != null) switch (in.type.plugin) {
                        case P_SPRITE:   // [invisible, animation, frame, collisions]
                            in.visible = i(pr.get(0)) == 0; in.anim = (String) pr.get(1); in.frame = i(pr.get(2));
                            if ((in.anim == null || !in.type.anims.containsKey(in.anim)) && !in.type.anims.isEmpty()) {
                                in.anim = in.type.anims.keySet().iterator().next();
                            }
                            in.collisionsEnabled = pr.size() <= 3 || i(pr.get(3)) != 0; break;
                        case P_TEXT:     // [text, invisible, font, color, halign, valign, ?, wrap, lineOffset]
                            in.text = (String) pr.get(0); in.visible = i(pr.get(1)) == 0; in.font = (String) pr.get(2);
                            in.color = String.valueOf(pr.get(3)); in.halign = i(pr.get(4)); in.valign = i(pr.get(5));
                            in.lineOffset = pr.size() > 8 ? i(pr.get(8)) : 0; break;
                        case P_SPRITEFONT: // [charW, charH, charset, text, scale, invisible, halign, valign, hotspot, wrap, charSpace, lineHeight]
                            in.sfCharW = i(pr.get(0)); in.sfCharH = i(pr.get(1));
                            in.sfCharset = String.valueOf(pr.get(2));
                            in.text = pr.size() > 3 && pr.get(3) != null ? String.valueOf(pr.get(3)) : "";
                            in.sfScale = pr.size() > 4 ? n(pr.get(4)) : 1.0;
                            in.visible = pr.size() <= 5 || i(pr.get(5)) == 0;
                            in.halign = pr.size() > 6 ? i(pr.get(6)) : 0;
                            in.valign = pr.size() > 7 ? i(pr.get(7)) : 0;
                            in.sfCharSpace = pr.size() > 10 ? i(pr.get(10)) : 0;
                            in.sfLineH = pr.size() > 11 ? i(pr.get(11)) : 0; break;
                        case P_TILEDBG:  in.visible = i(pr.get(0)) == 0; break;
                        case P_NINEPATCH: // [left, right, top, bottom, edges, fill, invisible, ?, seamless]
                            in.mL = i(pr.get(0)); in.mR = i(pr.get(1)); in.mT = i(pr.get(2)); in.mB = i(pr.get(3));
                            in.visible = i(pr.get(6)) == 0; break;
                        case P_TILEMAP:  // [invisible, tw, th, xoff, yoff, xsp, ysp, seamless] + wm[13] = [mapw, maph, rle]
                            in.visible = i(pr.get(0)) == 0; in.tileW = i(pr.get(1)); in.tileH = i(pr.get(2));
                            in.tileXOff = i(pr.get(3)); in.tileYOff = i(pr.get(4)); in.tileXSp = i(pr.get(5)); in.tileYSp = i(pr.get(6));
                            if (wm.size() > 13 && wm.get(13) instanceof List) {
                                List<Object> tm = (List<Object>) wm.get(13);
                                in.mapW = i(tm.get(0)); in.mapH = i(tm.get(1)); in.tiles = rle((String) tm.get(2), in.mapW * in.mapH);
                            }
                            break;
                        case P_PARTICLES: {
                            in.partInitProps = new double[pr.size()];
                            for (int k = 0; k < pr.size(); k++) in.partInitProps[k] = n(pr.get(k));
                            break;
                        }
                        default: break;
                    }
                    ly.insts.add(in);
                }
                l.layers.add(ly);
            }
            if (lm.size() > 7 && lm.get(7) instanceof List) for (Object no : (List<Object>) lm.get(7)) {   // non-world objects: arrays, dictionaries, XML ...
                List<Object> nm = (List<Object>) no; Inst in = new Inst();
                in.type = d.types.get(i(nm.get(1))); in.uid = i(nm.get(2)); in.vars = vars(nm.size() > 3 ? nm.get(3) : null);
                if (nm.size() > 5 && nm.get(5) instanceof List) in.props = (List<Object>) nm.get(5);
                l.nonWorld.add(in);
            }
            d.layouts.add(l);
        }
        return d;
    }

    /** Initial instance variables are stored as [[value], [value], ...]; unwrap them (the list length is the variable count). */
    @SuppressWarnings("unchecked")
    static Object[] vars(Object raw) {
        if (!(raw instanceof List)) return new Object[0];
        List<Object> l = (List<Object>) raw; Object[] r = new Object[l.size()];
        for (int k = 0; k < r.length; k++) {
            Object v = l.get(k);
            if (v instanceof List) v = ((List<Object>) v).isEmpty() ? null : ((List<Object>) v).get(0);
            if (v instanceof Boolean) v = ((Boolean) v) ? 1.0 : 0.0;
            r[k] = v == null ? (Object) 0.0 : v;
        }
        return r;
    }

    /** Run-length decoder for Construct 2 tilemap data ("7x6,7,2x15h,..."). -1 = empty tile. */
    static int[] rle(String str, int expect) {
        int[] out = new int[Math.max(expect, 0)]; int n = 0;
        for (String p : str.split(",")) {
            int x = p.indexOf('x'); int count = 1; String part = p;
            if (x > -1) { count = Integer.parseInt(p.substring(0, x)); part = p.substring(x + 1); }
            int digits = 0; while (digits < part.length() && (Character.isDigit(part.charAt(digits)) || part.charAt(digits) == '-')) digits++;
            int t = Integer.parseInt(part.substring(0, digits));
            if (part.indexOf('h') > -1) t |= 0x80000000;
            if (part.indexOf('v') > -1) t |= 0x40000000;
            if (part.indexOf('d') > -1) t |= 0x20000000;
            for (; count > 0 && n < out.length; count--) out[n++] = t;
        }
        return out;
    }

    public Layout layout(String name) {
        for (Layout l : layouts) if (l.name.equals(name)) return l;
        return null;
    }

    static boolean truthy(Object o) { return o != null && !Boolean.FALSE.equals(o) && !(o instanceof Double && ((Double) o) == 0); }
    private static int i(Object o) { return (int) ((Double) o).doubleValue(); }
    private static double n(Object o) { return ((Double) o).doubleValue(); }
}
