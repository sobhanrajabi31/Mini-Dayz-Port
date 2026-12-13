package com.minidayz.port;

import java.util.ArrayList;
import java.util.List;

/** Construct 2 event sheets as plain Java objects (phase 3: model + loader; execution comes next). */
public final class EventModel {
    public static final int EV_BLOCK = 0, EV_VARIABLE = 1, EV_INCLUDE = 2;
    public static final int P_NUMBER = 0, P_STRING = 1, P_AUDIO = 2, P_COMBO = 3, P_OBJECT = 4, P_LAYER = 5,
            P_LAYOUT = 6, P_ANY = 7, P_CMP = 8, P_KEY = 9, P_INSTVAR = 10, P_EVENTVAR = 11, P_FILE = 12, P_VARIADIC = 13;
    /** Expression node types (same numbering as the exported runtime). */
    public static final int X_INT = 0, X_FLOAT = 1, X_STRING = 2, X_NEG = 3, X_ADD = 4, X_SUB = 5, X_MUL = 6, X_DIV = 7,
            X_MOD = 8, X_POW = 9, X_AND = 10, X_OR = 11, X_EQ = 12, X_NE = 13, X_LT = 14, X_LE = 15, X_GT = 16, X_GE = 17,
            X_COND = 18, X_SYSTEM = 19, X_OBJECT = 20, X_INSTVAR = 21, X_BEHAVIOR = 22, X_EVENTVAR = 23;

    public static final class Expr {
        public int type; public Object value;               // literals
        public Expr a, b, c;                                  // operands
        public int func = -1;                                 // index in the function reference table (system/object/behavior exp)
        public int objType = -1, varIndex = -1; public boolean returnsString;
        public String name;                                   // behaviour name / event variable name
        public Expr instance;                                 // "object(index).Expression" instance picker
        public List<Expr> args = new ArrayList<Expr>();
    }
    public static final class Param {
        public int type; public Expr expr; public Object raw; public List<Param> sub;
    }
    public static final class Cnd {
        public int objType = -1;   // -1 = System
        public int func; public String behavior; public int trigger; public boolean looping, inverted, isStatic; public long sid;
        public byte pure;                                     // engine cache: 0 unknown, 1 = parameters do not depend on the instance, 2 = they do
        public byte hot;                                      // 0 unknown, -1 none, >0 = handled inline by the engine
        public int groupId = -2;                              // engine cache for constant IsGroupActive (-2 unknown, -1 dynamic)
        public boolean isAiVisionDayMode;                     // engine cache for Day_mode stealth override
        public double nextEveryTime = Double.NaN;             // engine cache for system.cnds.Every
        public int lastTriggerTick = -10;                     // engine cache for system.cnds.TriggerOnce
        public String timerKey;                               // engine cache for constant Timer.cnds.OnTimer tag
        public List<Param> params = new ArrayList<Param>();
    }
    public static final class Act {
        public int objType = -1; public int func; public String behavior; public long sid;
        public byte varies; public byte hot;                                   // engine cache: 0 unknown, 1 = same parameters for every instance, 2 = varies
        public List<Param> params = new ArrayList<Param>();
    }
    public static final class Event {
        public int kind; public boolean orBlock; public boolean isGroup; public boolean groupActive; public String groupName;
        public int groupId = -1;                              // engine: integer group index for O(1) active check
        public long sid; public List<Cnd> conds = new ArrayList<Cnd>(); public List<Act> acts = new ArrayList<Act>();
        public List<Event> subs = new ArrayList<Event>();
        public Event parent;                                  // engine: enclosing event (null at top level)
        public Object raw;                                    // variables / includes keep their raw array
        public int[] solTypes = new int[0];                   // engine: object types whose selection this block may change
        public boolean isElse, hasElse, isTrigger, topLevel, hasLocalVars;  // engine: flags computed at load
    }
    public static final class Sheet { public String name; public List<Event> events = new ArrayList<Event>(); public Event[] runnableTop; }

    public final List<Sheet> sheets = new ArrayList<Sheet>();
    public final List<String> refs;                           // function reference table: index -> "cr.plugins_.Sprite.prototype.acts.SetX"
    public int blocks, conditions, actions, params, exprNodes, variables, includes, groups;

    public EventModel(List<String> refs) { this.refs = refs; }

    @SuppressWarnings("unchecked")
    public static EventModel parse(Object projectArray, List<String> refs) {
        EventModel m = new EventModel(refs);
        List<Object> pm = (List<Object>) projectArray;
        for (Object so : (List<Object>) pm.get(6)) {
            List<Object> sm = (List<Object>) so;
            Sheet sh = new Sheet(); sh.name = (String) sm.get(0);
            for (Object eo : (List<Object>) sm.get(1)) m.event((List<Object>) eo, sh.events);
            m.sheets.add(sh);
        }
        return m;
    }

    @SuppressWarnings("unchecked")
    private void event(List<Object> e, List<Event> into) {
        Event ev = new Event(); ev.kind = i(e.get(0));
        switch (ev.kind) {
            case EV_BLOCK:
                blocks++;
                if (e.get(1) instanceof List) { List<Object> g = (List<Object>) e.get(1); ev.isGroup = true; ev.groupActive = i(g.get(0)) != 0; ev.groupName = (String) g.get(1); groups++; }
                ev.orBlock = e.get(2) != null && !Boolean.FALSE.equals(e.get(2)) && !(e.get(2) instanceof Double && ((Double) e.get(2)) == 0);
                ev.sid = l(e.get(4));
                for (Object co : (List<Object>) e.get(5)) ev.conds.add(cnd((List<Object>) co));
                for (Object ao : (List<Object>) e.get(6)) ev.acts.add(act((List<Object>) ao));
                if (e.size() == 8) for (Object so : (List<Object>) e.get(7)) event((List<Object>) so, ev.subs);
                break;
            case EV_VARIABLE: variables++; ev.raw = e; break;
            case EV_INCLUDE: includes++; ev.raw = e; break;
            default: throw new IllegalStateException("unknown event kind " + ev.kind);
        }
        into.add(ev);
    }

    @SuppressWarnings("unchecked")
    private Cnd cnd(List<Object> m) {
        conditions++;
        Cnd c = new Cnd(); c.objType = i(m.get(0)); c.func = i(m.get(1)); c.behavior = m.get(2) instanceof String ? (String) m.get(2) : null;
        c.trigger = i(m.get(3)); c.looping = truthy(m.get(4)); c.inverted = truthy(m.get(5)); c.isStatic = truthy(m.get(6)); c.sid = l(m.get(7));
        if (m.size() == 10) for (Object po : (List<Object>) m.get(9)) c.params.add(param((List<Object>) po));
        return c;
    }

    @SuppressWarnings("unchecked")
    private Act act(List<Object> m) {
        actions++;
        Act a = new Act(); a.objType = i(m.get(0)); a.func = i(m.get(1)); a.behavior = m.get(2) instanceof String ? (String) m.get(2) : null; a.sid = l(m.get(3));
        if (m.size() == 6) for (Object po : (List<Object>) m.get(5)) a.params.add(param((List<Object>) po));
        return a;
    }

    @SuppressWarnings("unchecked")
    private Param param(List<Object> m) {
        params++;
        Param p = new Param(); p.type = i(m.get(0));
        switch (p.type) {
            case P_NUMBER: case P_STRING: case P_LAYER: case P_ANY: p.expr = expr((List<Object>) m.get(1)); break;
            case P_VARIADIC: p.sub = new ArrayList<Param>(); for (int k = 1; k < m.size(); k++) p.sub.add(param((List<Object>) m.get(k))); break;
            default: p.raw = m.size() > 1 ? m.get(1) : null;
        }
        return p;
    }

    @SuppressWarnings("unchecked")
    private Expr expr(List<Object> m) {
        exprNodes++;
        Expr x = new Expr(); x.type = i(m.get(0));
        switch (x.type) {
            case X_INT: case X_FLOAT: case X_STRING: x.value = m.get(1); break;
            case X_NEG: x.a = expr((List<Object>) m.get(1)); break;
            case X_COND: x.a = expr((List<Object>) m.get(1)); x.b = expr((List<Object>) m.get(2)); x.c = expr((List<Object>) m.get(3)); break;
            case X_SYSTEM:
                x.func = i(m.get(1));
                if (m.size() == 3) for (Object ao : (List<Object>) m.get(2)) x.args.add(expr((List<Object>) ao));
                break;
            case X_OBJECT:
                x.objType = i(m.get(1)); x.func = i(m.get(2)); x.returnsString = truthy(m.get(3));
                if (m.get(4) != null && m.get(4) instanceof List) x.instance = expr((List<Object>) m.get(4));
                if (m.size() == 6) for (Object ao : (List<Object>) m.get(5)) x.args.add(expr((List<Object>) ao));
                break;
            case X_INSTVAR:
                x.objType = i(m.get(1)); x.returnsString = truthy(m.get(2));
                if (m.get(3) != null && m.get(3) instanceof List) x.instance = expr((List<Object>) m.get(3));
                x.varIndex = i(m.get(4)); break;
            case X_BEHAVIOR:
                x.objType = i(m.get(1)); x.name = (String) m.get(2); x.func = i(m.get(3)); x.returnsString = truthy(m.get(4));
                if (m.get(5) != null && m.get(5) instanceof List) x.instance = expr((List<Object>) m.get(5));
                if (m.size() == 7) for (Object ao : (List<Object>) m.get(6)) x.args.add(expr((List<Object>) ao));
                break;
            case X_EVENTVAR: x.name = (String) m.get(1); break;
            default: // binary operators 4..17
                if (x.type < X_ADD || x.type > X_GE) throw new IllegalStateException("unknown expression node " + x.type);
                x.a = expr((List<Object>) m.get(1)); x.b = expr((List<Object>) m.get(2));
        }
        return x;
    }

    private static int i(Object o) { return o == null ? 0 : o instanceof Boolean ? (((Boolean) o) ? 1 : 0) : (int) ((Double) o).doubleValue(); }
    private static long l(Object o) { return o == null ? 0 : o instanceof Boolean ? (((Boolean) o) ? 1 : 0) : (long) ((Double) o).doubleValue(); }
    private static boolean truthy(Object o) { return o != null && !Boolean.FALSE.equals(o) && !(o instanceof Double && ((Double) o) == 0); }
}
