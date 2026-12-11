package com.minidayz.port;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic 15-second 3-phase hardware stress benchmark launched from the Main Menu.
 * Tests CPU AI/physics/LOS (Phase 1), GPU pixel-art sprite/tilemap/atlas batching (Phase 2),
 * and full-screen RGBA8888 Night Lighting FBO + Destination-Out lights (Phase 3),
 * producing a repeatable score and per-phase breakdown for cross-version & cross-device tuning.
 */
public final class BenchmarkRunner {
    private static final double PHASE_SEC = 5.0;
    private static final double TOTAL_SEC = PHASE_SEC * 3.0;
    private static final double WARMUP_SEC = 0.25;
    private static final double WORLD_W = 1600.0;
    private static final double WORLD_H = 1200.0;

    private static final int NUM_AGENTS = 96;
    private static final int NUM_OBSTACLES = 48;
    private static final int NUM_TREES = 80;
    private static final int NUM_HOUSES = 18;
    private static final int NUM_ITEMS = 40;
    private static final int NUM_CARS = 6;
    private static final int NUM_PARTICLES = 320;
    private static final int NUM_LIGHTS = 14;
    private static final int MAX_SAMPLES = 4096;

    private static final class SpriteRef {
        final String file;
        final int ox, oy, w, h;
        final double hx, hy;
        SpriteRef(String file, int ox, int oy, int w, int h, double hx, double hy) {
            this.file = file; this.ox = ox; this.oy = oy; this.w = w; this.h = h; this.hx = hx; this.hy = hy;
        }
    }

    private final SpriteRef[] treeSprites;
    private final SpriteRef[] houseSprites;
    private final SpriteRef[] agentSprites;
    private final SpriteRef[] itemSprites;
    private final SpriteRef carSprite;
    private final SpriteRef nightSprite;
    private final SpriteRef lightRoundSprite;
    private final SpriteRef lightConeSprite;
    private final SpriteRef lightFlashSprite;
    private final SpriteRef btnWoodSprite;
    private final String groundTileTex;

    // Deterministic world state
    private final double[] agX = new double[NUM_AGENTS], agY = new double[NUM_AGENTS];
    private final double[] agVx = new double[NUM_AGENTS], agVy = new double[NUM_AGENTS];
    private final int[] agKind = new int[NUM_AGENTS];

    private final double[] obsL = new double[NUM_OBSTACLES], obsT = new double[NUM_OBSTACLES];
    private final double[] obsR = new double[NUM_OBSTACLES], obsB = new double[NUM_OBSTACLES];

    private final double[] treeX = new double[NUM_TREES], treeY = new double[NUM_TREES];
    private final int[] treeKind = new int[NUM_TREES];

    private final double[] houseX = new double[NUM_HOUSES], houseY = new double[NUM_HOUSES];
    private final int[] houseKind = new int[NUM_HOUSES];

    private final double[] itemX = new double[NUM_ITEMS], itemY = new double[NUM_ITEMS];
    private final int[] itemKind = new int[NUM_ITEMS];

    private final double[] carX = new double[NUM_CARS], carY = new double[NUM_CARS], carAng = new double[NUM_CARS];

    private final double[] partX = new double[NUM_PARTICLES], partY = new double[NUM_PARTICLES];
    private final double[] partVx = new double[NUM_PARTICLES], partVy = new double[NUM_PARTICLES];
    private final double[] partAge = new double[NUM_PARTICLES], partLife = new double[NUM_PARTICLES];

    private final double[] lgtX = new double[NUM_LIGHTS], lgtY = new double[NUM_LIGHTS];
    private final double[] lgtAng = new double[NUM_LIGHTS], lgtSpd = new double[NUM_LIGHTS];
    private final int[] lgtKind = new int[NUM_LIGHTS];

    // Benchmark progress & telemetry
    private boolean active;
    private boolean finished;
    private double elapsed;
    private double camX, camY;
    private double lastTickMs, lastDrawMs;
    private int lastBatches;
    private long peakRamMb;
    private int screenWpx, screenHpx;
    private double scaleUnit = 1.0;

    // Recorded metrics
    private final double[] frameMsSamples = new double[MAX_SAMPLES];
    private int sampleCount;
    private final int[] phaseFrames = new int[3];
    private final double[] phaseSec = new double[3];
    private final double[] phaseTickSum = new double[3];
    private final double[] phaseDrawSum = new double[3];
    private final long[] phaseBatchSum = new long[3];
    private int losHitsChecksum;

    // Final computed results
    private int finalScore;
    private String finalGrade = "-";
    private double resAvgFps, resLow1Fps, resMinFps;
    private double resP1Fps, resP1Tick;
    private double resP2Fps, resP2Draw, resP2Batches;
    private double resP3Fps, resP3Draw, resP3Batches;

    // Touchable button bounds in layout dp coordinates
    private double cancelX, cancelY, cancelW, cancelH;
    private double rerunX, rerunY, rerunW, rerunH;
    private double backX, backY, backW, backH;

    public BenchmarkRunner(GameData d) {
        treeSprites = pickRefs(d, new int[]{ 175, 198, 200, 569, 570 });
        houseSprites = pickRefs(d, new int[]{ 321, 322, 331, 316, 318 });
        agentSprites = pickRefs(d, new int[]{ 710, 847, 197, 212, 394 });
        itemSprites = pickRefs(d, new int[]{ 912, 909, 287, 435 });
        carSprite = firstRef(d, 805);
        nightSprite = firstRef(d, 231);
        lightRoundSprite = firstRef(d, 252);
        lightConeSprite = firstRef(d, 822);
        lightFlashSprite = firstRef(d, 254);
        btnWoodSprite = firstRef(d, 623);
        String gtex = "images/ground_lvl1_tilemap.png";
        if (d != null && d.types.size() > 475 && d.types.get(475).tex != null) gtex = d.types.get(475).tex;
        groundTileTex = gtex;
    }

    private static SpriteRef firstRef(GameData d, int tid) {
        if (d == null || tid < 0 || tid >= d.types.size()) return null;
        GameData.Type t = d.types.get(tid);
        if (t.isFamily && !t.members.isEmpty()) t = t.members.get(0);
        if (t.firstAnim == null || t.firstAnim.isEmpty()) return null;
        GameData.Frame f = t.firstAnim.get(0);
        if (f == null || f.file == null) return null;
        return new SpriteRef(f.file, f.ox, f.oy, f.w, f.h, f.hx, f.hy);
    }

    private static SpriteRef[] pickRefs(GameData d, int[] tids) {
        SpriteRef[] tmp = new SpriteRef[tids.length];
        int n = 0;
        for (int i = 0; i < tids.length; i++) {
            SpriteRef r = firstRef(d, tids[i]);
            if (r != null) tmp[n++] = r;
        }
        return Arrays.copyOf(tmp, n);
    }

    public boolean isActive() { return active; }
    public boolean isFinished() { return finished; }

    public void start() {
        active = true;
        finished = false;
        elapsed = 0.0;
        sampleCount = 0;
        peakRamMb = 0;
        lastTickMs = 0;
        lastDrawMs = 0;
        lastBatches = 0;
        Arrays.fill(phaseFrames, 0);
        Arrays.fill(phaseSec, 0.0);
        Arrays.fill(phaseTickSum, 0.0);
        Arrays.fill(phaseDrawSum, 0.0);
        Arrays.fill(phaseBatchSum, 0L);

        // Fixed deterministic PRNG seed so every run executes the exact same workload
        java.util.Random rng = new java.util.Random(0x4D445A10L);
        for (int i = 0; i < NUM_OBSTACLES; i++) {
            double cx = 140.0 + rng.nextDouble() * (WORLD_W - 280.0);
            double cy = 140.0 + rng.nextDouble() * (WORLD_H - 280.0);
            double hw = 20.0 + rng.nextDouble() * 34.0;
            double hh = 18.0 + rng.nextDouble() * 28.0;
            obsL[i] = cx - hw; obsR[i] = cx + hw;
            obsT[i] = cy - hh; obsB[i] = cy + hh;
        }
        for (int i = 0; i < NUM_HOUSES; i++) {
            houseX[i] = 180.0 + (i % 6) * 240.0 + (rng.nextDouble() - 0.5) * 40.0;
            houseY[i] = 180.0 + (i / 6) * 380.0 + (rng.nextDouble() - 0.5) * 40.0;
            houseKind[i] = houseSprites.length > 0 ? (i % houseSprites.length) : 0;
        }
        for (int i = 0; i < NUM_TREES; i++) {
            treeX[i] = 60.0 + rng.nextDouble() * (WORLD_W - 120.0);
            treeY[i] = 60.0 + rng.nextDouble() * (WORLD_H - 120.0);
            treeKind[i] = treeSprites.length > 0 ? rng.nextInt(treeSprites.length) : 0;
        }
        for (int i = 0; i < NUM_ITEMS; i++) {
            itemX[i] = 100.0 + rng.nextDouble() * (WORLD_W - 200.0);
            itemY[i] = 100.0 + rng.nextDouble() * (WORLD_H - 200.0);
            itemKind[i] = itemSprites.length > 0 ? rng.nextInt(itemSprites.length) : 0;
        }
        for (int i = 0; i < NUM_CARS; i++) {
            carX[i] = 260.0 + (i % 3) * 460.0;
            carY[i] = 320.0 + (i / 3) * 460.0;
            carAng[i] = rng.nextDouble() * Math.PI * 2.0;
        }
        for (int i = 0; i < NUM_AGENTS; i++) {
            agX[i] = 120.0 + rng.nextDouble() * (WORLD_W - 240.0);
            agY[i] = 120.0 + rng.nextDouble() * (WORLD_H - 240.0);
            double ang = rng.nextDouble() * Math.PI * 2.0;
            double spd = 55.0 + rng.nextDouble() * 65.0;
            agVx[i] = Math.cos(ang) * spd;
            agVy[i] = Math.sin(ang) * spd;
            agKind[i] = agentSprites.length > 0 ? rng.nextInt(agentSprites.length) : 0;
        }
        for (int i = 0; i < NUM_PARTICLES; i++) {
            partX[i] = rng.nextDouble() * WORLD_W;
            partY[i] = rng.nextDouble() * WORLD_H;
            double ang = rng.nextDouble() * Math.PI * 2.0;
            double spd = 25.0 + rng.nextDouble() * 75.0;
            partVx[i] = Math.cos(ang) * spd;
            partVy[i] = Math.sin(ang) * spd;
            partLife[i] = 0.8 + rng.nextDouble() * 1.4;
            partAge[i] = rng.nextDouble() * partLife[i];
        }
        for (int i = 0; i < NUM_LIGHTS; i++) {
            lgtX[i] = 260.0 + rng.nextDouble() * (WORLD_W - 520.0);
            lgtY[i] = 240.0 + rng.nextDouble() * (WORLD_H - 480.0);
            lgtAng[i] = rng.nextDouble() * Math.PI * 2.0;
            lgtSpd[i] = (i % 2 == 0 ? 1.0 : -1.0) * (0.55 + rng.nextDouble() * 0.9);
            lgtKind[i] = i % 3;
        }
        camX = WORLD_W * 0.5;
        camY = WORLD_H * 0.5;
    }

    public void stop() {
        active = false;
        finished = false;
    }

    /** Handles tap in layout dp units; returns true if the benchmark exited back to Main Menu. */
    public boolean handleTap(double sx, double sy) {
        if (!active) return false;
        if (!finished) {
            if (sx >= cancelX && sx <= cancelX + cancelW && sy >= cancelY && sy <= cancelY + cancelH) {
                stop();
                return true;
            }
            return false;
        }
        if (sx >= rerunX && sx <= rerunX + rerunW && sy >= rerunY && sy <= rerunY + rerunH) {
            start();
            return false;
        }
        if (sx >= backX && sx <= backX + backW && sy >= backY && sy <= backY + backH) {
            stop();
            return true;
        }
        return false;
    }

    /** Runs one frame of the benchmark (simulation + rendering) and records exact timings. */
    public void renderFrame(Gfx g, double dtSec, int scrWpx, int scrHpx, double unit) {
        if (!active) return;
        screenWpx = scrWpx;
        screenHpx = scrHpx;
        scaleUnit = unit;
        double vw = scrWpx / unit;
        double vh = scrHpx / unit;
        double dt = Math.min(0.1, Math.max(0.001, dtSec));

        int phase = Math.min(2, (int) (elapsed / PHASE_SEC));
        long simStart = System.nanoTime();
        if (!finished) {
            stepSimulation(dt, phase);
        }
        double tickMs = (System.nanoTime() - simStart) / 1e6;

        long drawStart = System.nanoTime();
        drawScene(g, scrWpx, scrHpx, unit, vw, vh, finished ? 2 : phase);
        if (!finished) {
            drawRunningHud(g, vw, vh, phase);
        } else {
            drawResultsOverlay(g, vw, vh);
        }
        double drawMs = (System.nanoTime() - drawStart) / 1e6;

        if (!finished) {
            lastTickMs = lastTickMs == 0.0 ? tickMs : (lastTickMs * 0.8 + tickMs * 0.2);
            lastDrawMs = lastDrawMs == 0.0 ? drawMs : (lastDrawMs * 0.8 + drawMs * 0.2);
            lastBatches = g.lastDrawCalls();

            Runtime rt = Runtime.getRuntime();
            long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
            if (usedMb > peakRamMb) peakRamMb = usedMb;

            if (elapsed >= WARMUP_SEC) {
                phaseFrames[phase]++;
                phaseSec[phase] += dt;
                phaseTickSum[phase] += tickMs;
                phaseDrawSum[phase] += drawMs;
                phaseBatchSum[phase] += lastBatches;
                if (sampleCount < MAX_SAMPLES) frameMsSamples[sampleCount++] = dt * 1000.0;
            }
            elapsed += dt;
            if (elapsed >= TOTAL_SEC) {
                finishBenchmark();
            }
        }
    }

    private void stepSimulation(double dt, int phase) {
        // Smooth deterministic camera figure-8 pan across the town/forest arena
        double t = elapsed;
        camX = WORLD_W * 0.5 + Math.cos(t * 0.65) * 320.0;
        camY = WORLD_H * 0.5 + Math.sin(t * 0.90) * 220.0;

        // Move agents + bounce off obstacle boxes (heaviest AI + LOS workload in Phase 1, lighter in Phases 2/3)
        int losRaysPerAgent = (phase == 0) ? 2 : 0;
        int hits = 0;
        for (int i = 0; i < NUM_AGENTS; i++) {
            double nx = agX[i] + agVx[i] * dt;
            double ny = agY[i] + agVy[i] * dt;
            if (nx < 80.0 || nx > WORLD_W - 80.0) { agVx[i] = -agVx[i]; nx = agX[i]; }
            if (ny < 80.0 || ny > WORLD_H - 80.0) { agVy[i] = -agVy[i]; ny = agY[i]; }
            for (int o = 0; o < NUM_OBSTACLES; o++) {
                if (nx + 10.0 > obsL[o] && nx - 10.0 < obsR[o] && ny + 10.0 > obsT[o] && ny - 10.0 < obsB[o]) {
                    if (agX[i] + 10.0 <= obsL[o] || agX[i] - 10.0 >= obsR[o]) agVx[i] = -agVx[i];
                    else agVy[i] = -agVy[i];
                    nx = agX[i]; ny = agY[i];
                    break;
                }
            }
            agX[i] = nx; agY[i] = ny;
            // Phase 1 CPU stress: exact segment-vs-AABB LOS raycasts + neighbor separation checks
            for (int r = 0; r < losRaysPerAgent; r++) {
                int j = (i + r * 17 + 5) % NUM_AGENTS;
                double tx = agX[j], ty = agY[j];
                double minx = Math.min(nx, tx), maxx = Math.max(nx, tx);
                double miny = Math.min(ny, ty), maxy = Math.max(ny, ty);
                for (int o = 0; o < NUM_OBSTACLES; o++) {
                    if (maxx < obsL[o] || obsR[o] < minx || maxy < obsT[o] || obsB[o] < miny) continue;
                    if (segBoxHit(nx, ny, tx, ty, obsL[o], obsT[o], obsR[o], obsB[o])) { hits++; break; }
                }
            }
        }
        if (phase == 0) {
            // Pairwise agent proximity check (simulates OnCollision / Turret target acquisition across 96 entities)
            for (int i = 0; i < NUM_AGENTS; i++) {
                double ax = agX[i], ay = agY[i];
                for (int j = i + 1; j < NUM_AGENTS; j++) {
                    double dx = agX[j] - ax, dy = agY[j] - ay;
                    if (dx * dx + dy * dy < 324.0) hits++;
                }
            }
        }
        losHitsChecksum ^= hits;

        // Animate swirling particles
        for (int i = 0; i < NUM_PARTICLES; i++) {
            partAge[i] += dt;
            if (partAge[i] >= partLife[i]) {
                partAge[i] -= partLife[i];
                int anchor = i % NUM_AGENTS;
                partX[i] = agX[anchor];
                partY[i] = agY[anchor];
            } else {
                partX[i] += partVx[i] * dt;
                partY[i] += partVy[i] * dt;
            }
        }

        // Rotate sweeping night lights
        for (int i = 0; i < NUM_LIGHTS; i++) {
            lgtAng[i] += lgtSpd[i] * dt;
        }
    }

    private static boolean segBoxHit(double x1, double y1, double x2, double y2,
                                     double l, double t, double r, double b) {
        double dx = x2 - x1, dy = y2 - y1;
        double t0 = 0.0, t1 = 1.0;
        double[] p = { -dx, dx, -dy, dy };
        double[] q = { x1 - l, r - x1, y1 - t, b - y1 };
        for (int k = 0; k < 4; k++) {
            if (Math.abs(p[k]) < 1e-9) {
                if (q[k] < 0.0) return false;
            } else {
                double u = q[k] / p[k];
                if (p[k] < 0.0) { if (u > t1) return false; if (u > t0) t0 = u; }
                else { if (u < t0) return false; if (u < t1) t1 = u; }
            }
        }
        return t0 <= t1;
    }

    private void drawScene(Gfx g, int scrWpx, int scrHpx, double unit, double vw, double vh, int phase) {
        g.beginFrame(scrWpx, scrHpx, unit);
        g.pushLayer(camX, camY, 1.0);

        double vl = camX - vw * 0.5 - 64.0, vr = camX + vw * 0.5 + 64.0;
        double vt = camY - vh * 0.5 - 64.0, vb = camY + vh * 0.5 + 64.0;

        // 1. Pixel-art tiled grass floor (60x60 tiles matching Island 1 ground_lvl1_tilemap.png)
        int tx0 = (int) Math.floor(vl / 60.0), tx1 = (int) Math.floor(vr / 60.0);
        int ty0 = (int) Math.floor(vt / 60.0), ty1 = (int) Math.floor(vb / 60.0);
        for (int ty = ty0; ty <= ty1; ty++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                int variant = ((tx * 31 + ty * 17) & 3);
                g.tile(groundTileTex, variant * 60, 0, 60, 60, tx * 60.0, ty * 60.0, 60.0, 60.0, 0);
            }
        }

        // 2. Ground items
        if (itemSprites.length > 0) {
            for (int i = 0; i < NUM_ITEMS; i++) {
                SpriteRef sr = itemSprites[itemKind[i]];
                g.sprite(sr.file, sr.ox, sr.oy, sr.w, sr.h, itemX[i], itemY[i], sr.w, sr.h, sr.hx, sr.hy, 0.0, 1.0);
            }
        }

        // 3. Houses & vehicles
        if (houseSprites.length > 0) {
            for (int i = 0; i < NUM_HOUSES; i++) {
                SpriteRef sr = houseSprites[houseKind[i]];
                g.sprite(sr.file, sr.ox, sr.oy, sr.w, sr.h, houseX[i], houseY[i], sr.w, sr.h, sr.hx, sr.hy, 0.0, 1.0);
            }
        }
        if (carSprite != null) {
            for (int i = 0; i < NUM_CARS; i++) {
                g.sprite(carSprite.file, carSprite.ox, carSprite.oy, carSprite.w, carSprite.h,
                        carX[i], carY[i], carSprite.w, carSprite.h, carSprite.hx, carSprite.hy, carAng[i], 1.0);
            }
        }

        // 4. Moving agents (zombies/survivors)
        if (agentSprites.length > 0) {
            int agentDrawCount = (phase == 0) ? NUM_AGENTS : NUM_AGENTS;
            for (int i = 0; i < agentDrawCount; i++) {
                SpriteRef sr = agentSprites[agKind[i]];
                double w = agVx[i] < 0 ? -sr.w : sr.w;
                g.sprite(sr.file, sr.ox, sr.oy, sr.w, sr.h, agX[i], agY[i], w, sr.h, sr.hx, sr.hy, 0.0, 1.0);
            }
        }

        // 5. Dense trees (more visible canopy overlap in Phases 2 & 3)
        if (treeSprites.length > 0) {
            for (int i = 0; i < NUM_TREES; i++) {
                SpriteRef sr = treeSprites[treeKind[i]];
                g.sprite(sr.file, sr.ox, sr.oy, sr.w, sr.h, treeX[i], treeY[i], sr.w, sr.h, sr.hx, sr.hy, 0.0, 1.0);
            }
        }

        // 6. Particles (using glow/flash sprite for crisp visual motion)
        if (lightFlashSprite != null) {
            int pCount = (phase == 0) ? 180 : NUM_PARTICLES;
            for (int i = 0; i < pCount; i++) {
                double op = Math.max(0.0, 1.0 - partAge[i] / partLife[i]) * 0.65;
                g.sprite(lightFlashSprite.file, lightFlashSprite.ox, lightFlashSprite.oy, lightFlashSprite.w, lightFlashSprite.h,
                        partX[i], partY[i], 10.0, 10.0, 0.5, 0.5, 0.0, op);
            }
        }
        g.popLayer();

        // 7. Phase 3: Authentic full-screen RGBA8888 Night Lighting FBO with 14 moving Destination-Out light cutouts!
        if (phase == 2 && nightSprite != null) {
            boolean fboOk = g.beginLayerTexture(camX, camY, 1.0);
            g.setBlendMode(Gfx.BLEND_NORMAL);
            g.sprite(nightSprite.file, nightSprite.ox, nightSprite.oy, nightSprite.w, nightSprite.h,
                    camX, camY, vw + 80.0, vh + 80.0, 0.5, 0.5, 0.0, 0.88);
            if (fboOk) {
                g.setBlendMode(Gfx.BLEND_DEST_OUT);
                for (int i = 0; i < NUM_LIGHTS; i++) {
                    double lx = camX + Math.cos(lgtAng[i] * 0.7 + i) * (vw * 0.36);
                    double ly = camY + Math.sin(lgtAng[i] * 0.9 + i * 1.3) * (vh * 0.34);
                    if (lgtKind[i] == 0 && lightConeSprite != null) {
                        g.sprite(lightConeSprite.file, lightConeSprite.ox, lightConeSprite.oy, lightConeSprite.w, lightConeSprite.h,
                                lx, ly, 210.0, 108.0, 0.15, 0.5, lgtAng[i], 0.95);
                    } else if (lgtKind[i] == 1 && lightRoundSprite != null) {
                        g.sprite(lightRoundSprite.file, lightRoundSprite.ox, lightRoundSprite.oy, lightRoundSprite.w, lightRoundSprite.h,
                                lx, ly, 160.0, 160.0, 0.5, 0.5, 0.0, 0.90);
                    } else if (lightFlashSprite != null) {
                        double pulse = 110.0 + Math.sin(elapsed * 11.0 + i) * 18.0;
                        g.sprite(lightFlashSprite.file, lightFlashSprite.ox, lightFlashSprite.oy, lightFlashSprite.w, lightFlashSprite.h,
                                lx, ly, pulse, pulse, 0.5, 0.5, 0.0, 0.85);
                    }
                }
                g.setBlendMode(Gfx.BLEND_NORMAL);
                g.endLayerTexture(1.0);
            } else {
                g.popLayer();
            }
        }
    }

    private void drawRunningHud(Gfx g, double vw, double vh, int phase) {
        g.pushLayer(vw * 0.5, vh * 0.5, 1.0);
        // Top translucent status bar
        g.fillRect(0, 0, vw, 42.0, 0xBB101418);
        String phaseName = phase == 0 ? "Phase 1/3: CPU, AI & LOS"
                : phase == 1 ? "Phase 2/3: GPU, Atlas & Batches"
                : "Phase 3/3: Night Lighting FBO";
        g.setFont("sans-serif", 13.0, true, false, 0xFFFFE066);
        g.drawText("BENCHMARK  -  " + phaseName, 14.0, 17.0, 1.0);

        int liveFps = lastDrawMs + lastTickMs > 0.1 ? (int) Math.min(999, Math.round(1000.0 / Math.max(1.0, lastDrawMs + lastTickMs))) : 60;
        String stats = String.format(Locale.US, "Draw: %.1f ms | Tick: %.1f ms | Batches: %d | %.0f%%",
                lastDrawMs, lastTickMs, lastBatches, Math.min(100.0, (elapsed / TOTAL_SEC) * 100.0));
        g.setFont("monospace", 10.5, false, false, 0xFFE6E6E6);
        g.drawText(stats, 14.0, 33.0, 1.0);

        // Progress bar along bottom of top banner
        double prog = Math.max(0.0, Math.min(1.0, elapsed / TOTAL_SEC));
        g.fillRect(0, 39.0, vw, 3.0, 0xFF2B323A);
        g.fillRect(0, 39.0, vw * prog, 3.0, phase == 2 ? 0xFF64B5F6 : (liveFps >= 50 ? 0xFF6CFF6C : 0xFFFFB74D));

        // Cancel button (top-right)
        cancelW = 78.0; cancelH = 26.0;
        cancelX = vw - cancelW - 12.0; cancelY = 7.0;
        g.fillRect(cancelX, cancelY, cancelW, cancelH, 0xDD7A2323);
        g.setFont("sans-serif", 11.5, true, false, 0xFFFFFFFF);
        double cw = g.measure("Cancel");
        g.drawText("Cancel", cancelX + (cancelW - cw) * 0.5, cancelY + 17.0, 1.0);

        g.popLayer();
    }

    private void finishBenchmark() {
        finished = true;
        int totalFrames = phaseFrames[0] + phaseFrames[1] + phaseFrames[2];
        double totalSec = phaseSec[0] + phaseSec[1] + phaseSec[2];
        resAvgFps = totalSec > 0.05 ? (totalFrames / totalSec) : 0.0;

        resP1Fps = phaseSec[0] > 0.05 ? (phaseFrames[0] / phaseSec[0]) : 0.0;
        resP1Tick = phaseFrames[0] > 0 ? (phaseTickSum[0] / phaseFrames[0]) : 0.0;

        resP2Fps = phaseSec[1] > 0.05 ? (phaseFrames[1] / phaseSec[1]) : 0.0;
        resP2Draw = phaseFrames[1] > 0 ? (phaseDrawSum[1] / phaseFrames[1]) : 0.0;
        resP2Batches = phaseFrames[1] > 0 ? ((double) phaseBatchSum[1] / phaseFrames[1]) : 0.0;

        resP3Fps = phaseSec[2] > 0.05 ? (phaseFrames[2] / phaseSec[2]) : 0.0;
        resP3Draw = phaseFrames[2] > 0 ? (phaseDrawSum[2] / phaseFrames[2]) : 0.0;
        resP3Batches = phaseFrames[2] > 0 ? ((double) phaseBatchSum[2] / phaseFrames[2]) : 0.0;

        if (sampleCount > 0) {
            double[] sorted = Arrays.copyOf(frameMsSamples, sampleCount);
            Arrays.sort(sorted);
            int idx99 = Math.min(sampleCount - 1, (int) Math.floor(sampleCount * 0.99));
            double p99Ms = Math.max(0.5, sorted[idx99]);
            double maxMs = Math.max(0.5, sorted[sampleCount - 1]);
            resLow1Fps = 1000.0 / p99Ms;
            resMinFps = 1000.0 / maxMs;
        } else {
            resLow1Fps = resAvgFps;
            resMinFps = resAvgFps;
        }

        // Composite 0..10,000+ benchmark score (60 FPS locked + fast tick = ~9,000..10,000)
        double avgPart = Math.min(1.5, resAvgFps / 60.0) * 4400.0;
        double lowPart = Math.min(1.5, resLow1Fps / 60.0) * 2400.0;
        double fboPart = Math.min(1.5, resP3Fps / 60.0) * 1600.0;
        double cpuPart = Math.min(1.0, 4.0 / Math.max(0.5, resP1Tick)) * 1600.0;
        finalScore = (int) Math.round(avgPart + lowPart + fboPart + cpuPart);

        if (finalScore >= 9200) finalGrade = "S";
        else if (finalScore >= 7800) finalGrade = "A";
        else if (finalScore >= 6200) finalGrade = "B";
        else if (finalScore >= 4500) finalGrade = "C";
        else finalGrade = "D";
    }

    private void drawResultsOverlay(Gfx g, double vw, double vh) {
        g.pushLayer(vw * 0.5, vh * 0.5, 1.0);
        // Fullscreen dark backdrop
        g.fillRect(0, 0, vw, vh, 0xB8000000);

        double cardW = Math.min(460.0, vw - 28.0);
        double cardH = Math.min(268.0, vh - 24.0);
        double cx = (vw - cardW) * 0.5;
        double cy = (vh - cardH) * 0.5;

        // Card border & background
        g.fillRect(cx - 2.0, cy - 2.0, cardW + 4.0, cardH + 4.0, 0xFF6B5B45);
        g.fillRect(cx, cy, cardW, cardH, 0xEE181C20);

        // Header
        String title = "MINI DAYZ BENCHMARK  (v" + Engine.PORT_VERSION + ")";
        g.setFont("sans-serif", 13.5, true, false, 0xFFF2E2C4);
        double tw = g.measure(title);
        g.drawText(title, cx + (cardW - tw) * 0.5, cy + 22.0, 1.0);
        g.fillRect(cx + 16.0, cy + 30.0, cardW - 32.0, 1.0, 0xFF4A4235);

        // Big score & grade banner
        int gradeCol = "S".equals(finalGrade) || "A".equals(finalGrade) ? 0xFF6CFF6C
                : ("B".equals(finalGrade) ? 0xFFFFE066 : 0xFFFF6B6B);
        String scoreLine = String.format(Locale.US, "SCORE: %,d   [ Grade %s ]", finalScore, finalGrade);
        g.setFont("sans-serif", 18.0, true, false, gradeCol);
        double sw = g.measure(scoreLine);
        g.drawText(scoreLine, cx + (cardW - sw) * 0.5, cy + 56.0, 1.0);

        // Metrics table (monospace for clean alignment)
        double tx = cx + 18.0;
        double y = cy + 82.0;
        double stepY = 22.0;
        g.setFont("monospace", 11.0, true, false, 0xFFFFFFFF);
        g.drawText(String.format(Locale.US, "Overall : Avg %.1f FPS | 1%% Low %.1f | Min %.1f",
                resAvgFps, resLow1Fps, resMinFps), tx, y, 1.0);
        y += stepY;

        g.setFont("monospace", 10.5, false, false, 0xFFD8E4F0);
        g.drawText(String.format(Locale.US, "P1 CPU  : %.1f FPS | Tick %.2f ms (96 AI + 192 LOS)",
                resP1Fps, resP1Tick), tx, y, 1.0);
        y += stepY;

        g.drawText(String.format(Locale.US, "P2 GPU  : %.1f FPS | Draw %.1f ms | Batches %.0f",
                resP2Fps, resP2Draw, resP2Batches), tx, y, 1.0);
        y += stepY;

        g.drawText(String.format(Locale.US, "P3 FBO  : %.1f FPS | Draw %.1f ms | Batches %.0f (14 Lights)",
                resP3Fps, resP3Draw, resP3Batches), tx, y, 1.0);
        y += stepY;

        g.setFont("monospace", 10.0, false, false, 0xFFB8B8B8);
        g.drawText(String.format(Locale.US, "Device  : %dx%d (%.1fx) | Peak RAM %d MB",
                screenWpx, screenHpx, scaleUnit, peakRamMb), tx, y, 1.0);

        // Bottom buttons: Re-run & Main Menu
        double btnW = Math.min(150.0, (cardW - 48.0) * 0.5);
        double btnH = 34.0;
        double btnY = cy + cardH - btnH - 14.0;
        double gap = 16.0;
        rerunX = cx + (cardW - (btnW * 2.0 + gap)) * 0.5;
        rerunY = btnY; rerunW = btnW; rerunH = btnH;
        backX = rerunX + btnW + gap;
        backY = btnY; backW = btnW; backH = btnH;

        drawCardButton(g, rerunX, rerunY, rerunW, rerunH, "Re-run");
        drawCardButton(g, backX, backY, backW, backH, "Main Menu");

        g.popLayer();
    }

    private void drawCardButton(Gfx g, double x, double y, double w, double h, String label) {
        if (btnWoodSprite != null) {
            g.sprite(btnWoodSprite.file, btnWoodSprite.ox, btnWoodSprite.oy, btnWoodSprite.w, btnWoodSprite.h,
                    x + w * 0.5, y + h * 0.5, w, h, 0.5, 0.5, 0.0, 1.0);
        } else {
            g.fillRect(x, y, w, h, 0xFF4A3D2C);
        }
        g.setFont("sans-serif", 13.0, true, false, 0xFFFFFFFF);
        double lw = g.measure(label);
        g.drawText(label, x + (w - lw) * 0.5, y + h * 0.5 + 4.5, 1.0);
    }
}
