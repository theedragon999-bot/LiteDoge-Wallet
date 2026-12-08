package info.litedoge.wallet;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import info.litedoge.wallet.arcade.BoardStore;

/**
 * A small side-scrolling platformer so a shibe has something to do while the node syncs.
 * Everything is drawn with Canvas primitives, so the APK stays asset-free.
 *
 * Controls: on-screen buttons, a gamepad/controller (d-pad, left stick, A / R1 / trigger),
 * or a hardware keyboard (arrows, space).
 */
public class GameActivity extends Activity {

    private GameView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new GameView(this);
        setContentView(view);
        // API 35+ always lays out edge to edge; keep the controls clear of the gesture bar.
        view.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(android.view.View v,
                                                                android.view.WindowInsets insets) {
                view.setInsets(insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        view.requestApplyInsets();
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.resumeLoop();
        view.requestFocus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pauseLoop();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return view.handleKey(keyCode, true) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return view.handleKey(keyCode, false) || super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return view.handleMotion(event) || super.onGenericMotionEvent(event);
    }
}

/**
 * Tile platformer: 12 rows of 32-unit tiles, procedurally generated so every run differs.
 * Physics, collisions and rendering all live here; no external assets or libraries.
 */
class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    // ---------------------------------------------------------------- constants

    static final int TILE = 32;
    static final int ROWS = 12;
    static final int GROUND_ROW = 9;
    static final int LEVEL_W = 240;

    static final float PW = 22f;
    static final float PH = 30f;
    static final float GRAVITY = 2200f;
    static final float MOVE_SPEED = 206f;   // 25% quicker than the original 165
    static final float ACCEL = 1200f;
    static final float FRICTION = 1300f;
    static final float JUMP_V = 880f;   // clears five tiles, so no ledge is out of reach
    static final float MAX_FALL = 1500f;
    static final float ENEMY_SPEED = 70f;

    static final int LEVEL_MEADOW = 0;
    static final int LEVEL_MAZE = 1;
    static final int LEVEL_REEF = 2;
    static final int LEVEL_SKY = 3;
    static final int LEVEL_BOSS = 4;
    static final String[] LEVEL_NAMES = {"MEADOW", "MAZE", "REEF", "SKY", "BOSS"};

    static final float BOSS_W = 76f;
    static final float BOSS_H = 64f;
    static final float SHOT_SPEED = 520f;

    static final float POWER = 24f;
    static final float POWER_TIME = 8f;
    static final int ABILITY_NONE = 0;
    static final int ABILITY_HODL = 1;
    static final int ABILITY_MOON = 2;
    static final int ABILITY_HASH = 3;
    static final int ABILITY_AIRDROP = 4;
    static final String[] ABILITY_NAMES = {"", "HODL", "MOON", "HASH", "AIRDROP"};

    static final int DOG_SHIBE = 0;
    static final int DOG_CORGI = 1;

    static final int OUTFIT_NONE = 0;
    static final int OUTFIT_SPRING = 1;
    static final int OUTFIT_SUMMER = 2;
    static final int OUTFIT_AUTUMN = 3;
    static final int OUTFIT_WINTER = 4;

    static final int RUNNING = 0;
    static final int DEAD = 1;
    static final int WON = 2;
    static final int OVER = 3;

    // ---------------------------------------------------------------- state

    private final SurfaceHolder holder;
    private Thread thread;
    private volatile boolean running;

    private final boolean[][] solid = new boolean[LEVEL_W][ROWS];
    private final List<Coin> coins = new ArrayList<Coin>();
    private final List<Foe> foes = new ArrayList<Foe>();

    private float px, py, vx, vy;
    private boolean onGround, faceRight, jumpHeld, prevJumpHeld;
    private float walkPhase, coyote, jumpBuffer;
    private int state = RUNNING;
    private int lives = 3;
    private int earned;
    private int coinCount;
    private int highScore;
    private float camX;
    private float goalX;
    private float runTime;

    private boolean corgi;
    private int outfit = OUTFIT_NONE;
    private int level = LEVEL_MEADOW;
    /** Right-hand edge of this level in tiles; the boss arena is only part of the grid. */
    private int cols = LEVEL_W;
    /** Row the dog starts on; the sky level has no ground so it gets its own cloud. */
    private int spawnRow = GROUND_ROW;
    private float gravity = GRAVITY;
    private float jumpV = JUMP_V;
    private float maxFall = MAX_FALL;
    private boolean swim;
    private final List<Shot> shots = new ArrayList<Shot>();
    private final List<Shot> enemyShots = new ArrayList<Shot>();
    private Boss boss;
    private boolean fireHeld;
    private float fireCooldown;
    private final List<Power> powers = new ArrayList<Power>();
    private int ability = ABILITY_NONE;
    private float abilityTimer;
    private final RectF btnFire = new RectF();

    private int insetTop, insetBottom;

    private boolean inputLeft, inputRight;
    private final RectF btnLeft = new RectF();
    private final RectF btnRight = new RectF();
    private final RectF btnJump = new RectF();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tilePaint = new Paint();

    /** Device-to-world scale of the current frame, and the camera snapped to a whole pixel. */
    private float renderScale = 1f;
    private float renderCam;
    private final Paint hudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Random rng = new Random();

    private final SharedPreferences prefs;

    // ---------------------------------------------------------------- lifecycle

    GameView(Context context) {
        super(context);
        holder = getHolder();
        holder.addCallback(this);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setKeepScreenOn(true);
        prefs = context.getSharedPreferences("shibe_arcade", Context.MODE_PRIVATE);
        highScore = prefs.getInt("high", 0);
        corgi = prefs.getInt("character", DOG_SHIBE) == DOG_CORGI;
        outfit = prefs.getInt("outfit", OUTFIT_NONE);
        level = prefs.getInt("level", LEVEL_MEADOW);
        if (level < LEVEL_MEADOW || level > LEVEL_BOSS) {
            level = LEVEL_MEADOW;
        }
        hudPaint.setTypeface(android.graphics.Typeface.MONOSPACE);
        hudPaint.setFakeBoldText(true);
        buildLevel();
        resetRun();
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        startLoop();
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        stopLoop();
    }

    /** System bar insets reported by the activity. */
    void setInsets(int top, int bottom) {
        insetTop = Math.max(0, top);
        insetBottom = Math.max(0, bottom);
    }

    void resumeLoop() {
        startLoop();
    }

    void pauseLoop() {
        stopLoop();
    }

    private synchronized void startLoop() {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(this, "shibe-arcade");
        thread.start();
    }

    private synchronized void stopLoop() {
        running = false;
        Thread t = thread;
        thread = null;
        if (t != null) {
            try {
                t.join(600);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public void run() {
        long last = System.nanoTime();
        while (running) {
            long now = System.nanoTime();
            float dt = (now - last) / 1000000000f;
            last = now;
            if (dt > 0.05f) {
                dt = 0.05f;
            }
            if (state == RUNNING) {
                update(dt);
            }
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas != null) {
                    renderFrame(canvas);
                }
            } catch (RuntimeException ignored) {
                // Surface can vanish mid-frame while the activity is going away.
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas);
                    } catch (RuntimeException ignored) {
                        // Same as above.
                    }
                }
            }
            try {
                Thread.sleep(15L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    // ---------------------------------------------------------------- level

    private void buildLevel() {
        for (int x = 0; x < LEVEL_W; x++) {
            for (int y = 0; y < ROWS; y++) {
                solid[x][y] = false;
            }
        }
        coins.clear();
        foes.clear();
        shots.clear();
        enemyShots.clear();
        powers.clear();
        ability = ABILITY_NONE;
        abilityTimer = 0f;
        boss = null;
        cols = LEVEL_W;
        spawnRow = GROUND_ROW;
        gravity = GRAVITY;
        jumpV = JUMP_V;
        maxFall = MAX_FALL;
        swim = false;

        rng.setSeed(48105L + level * 7919L);

        if (level == LEVEL_MAZE) {
            buildMaze();
        } else if (level == LEVEL_REEF) {
            buildReef();
        } else if (level == LEVEL_SKY) {
            buildSky();
        } else if (level == LEVEL_BOSS) {
            buildBoss();
        } else {
            buildMeadow();
        }
        placePowers(level == LEVEL_BOSS ? 4 : 6);
    }

    /** Crates on the first free tile above a surface, so every one can be reached. */
    private void placePowers(int count) {
        for (int i = 0; i < count; i++) {
            for (int tries = 0; tries < 80; tries++) {
                int col = 3 + rng.nextInt(Math.max(1, cols - 9));
                int row = 2 + rng.nextInt(ROWS - 5);
                if (solid[col][row] || solid[col][row + 1] || !solid[col][row + 2]) {
                    continue;
                }
                float px0 = col * TILE + 4f;
                boolean tooClose = false;
                for (int k = 0; k < powers.size(); k++) {
                    if (Math.abs(powers.get(k).x - px0) < 90f) {
                        tooClose = true;
                        break;
                    }
                }
                if (tooClose) {
                    continue;
                }
                powers.add(new Power(px0, row * TILE + 4f));
                break;
            }
        }
    }

    /** Random each time, so a run never has the same kit twice. */
    private void grantPower() {
        ability = ABILITY_HODL + rng.nextInt(4);
        abilityTimer = POWER_TIME;
        earned += 100;
    }

    /** Walls on every side so a builder cannot leave the world open. */
    private void wallEdges() {
        for (int y = 0; y < ROWS; y++) {
            solid[0][y] = true;
            solid[cols - 1][y] = true;
        }
    }

    /** Corridors stacked in a serpentine, joined at alternating ends: a maze you can finish. */
    private void buildMaze() {
        for (int x = 0; x < LEVEL_W; x++) {
            for (int y = 1; y < GROUND_ROW; y++) {
                solid[x][y] = true;
            }
        }
        for (int x = 0; x < LEVEL_W; x++) {
            solid[x][GROUND_ROW] = true;
            solid[x][GROUND_ROW + 1] = true;
            solid[x][GROUND_ROW + 2] = true;
        }

        int segment = 18;
        for (int start = 1; start < LEVEL_W - 1; start += segment) {
            int end = Math.min(LEVEL_W - 2, start + segment - 1);
            int top = ((start / segment) % 2 == 0) ? 6 : 3;
            for (int x = start; x <= end; x++) {
                for (int y = top; y <= top + 2; y++) {
                    solid[x][y] = false;
                }
            }
            // Shaft at the far end, with alternating footholds so it can be climbed.
            if (end + 3 < LEVEL_W - 1) {
                for (int x = end; x <= end + 2; x++) {
                    for (int y = 2; y < GROUND_ROW; y++) {
                        solid[x][y] = false;
                    }
                }
                // Two-tile footholds, zig-zagging up the shaft: wide enough to land on with
                // the 22-unit dog, and only one jump apart.
                for (int y = GROUND_ROW - 2; y > 3; y -= 2) {
                    int from = (y / 2) % 2 == 0 ? end : end + 1;
                    solid[from][y] = true;
                    solid[from + 1][y] = true;
                }
            }
        }
        wallEdges();

        for (int i = 0; i < 90; i++) {
            int cx = 3 + rng.nextInt(LEVEL_W - 8);
            int row = 2 + rng.nextInt(8);
            if (!solid[cx][row] && cx < LEVEL_W - 10) {
                coins.add(new Coin(cx * TILE + TILE / 2f, row * TILE + 8f));
            }
        }
        for (int i = 0; i < 9; i++) {
            int cx = 10 + rng.nextInt(LEVEL_W - 30);
            if (!solid[cx][GROUND_ROW - 1]) {
                foes.add(new Foe(cx * TILE + 4f, GROUND_ROW * TILE - PH));
            }
        }

        goalX = cols * TILE - 40f;
        for (int k = cols - 6; k < cols - 1; k++) {
            for (int y = GROUND_ROW - 3; y < GROUND_ROW; y++) {
                solid[k][y] = false;
            }
        }
    }

    /** Underwater: low gravity, a swim stroke instead of a jump, coral shelves and jellyfish. */
    private void buildReef() {
        gravity = 780f;
        jumpV = 430f;
        maxFall = 520f;
        swim = true;

        for (int x = 0; x < LEVEL_W; x++) {
            solid[x][ROWS - 1] = true;
            if (rng.nextInt(10) < 6) {
                solid[x][ROWS - 2] = true;
            }
            if (rng.nextInt(10) < 3) {
                solid[x][ROWS - 3] = true;
            }
        }
        for (int i = 0; i < 48; i++) {
            int cx = 6 + rng.nextInt(LEVEL_W - 16);
            int row = 3 + rng.nextInt(5);
            int len = 2 + rng.nextInt(4);
            for (int k = cx; k < Math.min(LEVEL_W - 2, cx + len); k++) {
                solid[k][row] = true;
            }
            if (rng.nextInt(3) == 0) {
                coins.add(new Coin(cx * TILE + TILE, row * TILE - 22f));
            }
        }
        for (int i = 0; i < 70; i++) {
            int cx = 4 + rng.nextInt(LEVEL_W - 12);
            int row = 2 + rng.nextInt(6);
            if (!solid[cx][row]) {
                coins.add(new Coin(cx * TILE + TILE / 2f, row * TILE + 10f));
            }
        }
        for (int i = 0; i < 12; i++) {
            int cx = 20 + rng.nextInt(LEVEL_W - 44);
            foes.add(new Foe(cx * TILE, (3 + rng.nextInt(4)) * TILE));
        }
        wallEdges();
        goalX = cols * TILE - 40f;
    }

    /** Sky: no ground at all, cloud platforms two to three tiles apart. */
    private void buildSky() {
        gravity = 1950f;
        jumpV = 830f;

        // Launch cloud, otherwise the first frame is already a fall into the void.
        for (int k = 1; k < 9; k++) {
            solid[k][5] = true;
        }
        spawnRow = 5;

        int x = 12;
        while (x < LEVEL_W - 14) {
            int len = 3 + rng.nextInt(4);
            int row = 4 + rng.nextInt(3);
            for (int k = x; k < Math.min(LEVEL_W - 4, x + len); k++) {
                solid[k][row] = true;
            }
            if (rng.nextInt(2) == 0) {
                coins.add(new Coin((x + len / 2) * TILE + TILE / 2f, row * TILE - 24f));
            }
            x += len + 2 + rng.nextInt(2);
        }
        for (int i = 0; i < 9; i++) {
            int cx = 14 + rng.nextInt(LEVEL_W - 34);
            int row = 4 + rng.nextInt(3);
            if (solid[cx][row] && !solid[cx][row - 1]) {
                foes.add(new Foe(cx * TILE + 4f, row * TILE - PH));
            }
        }
        // Landing island for the flag.
        for (int k = LEVEL_W - 16; k < LEVEL_W - 2; k++) {
            solid[k][5] = true;
        }
        wallEdges();
        goalX = LEVEL_W * TILE - 90f;
    }

    /** Boss arena: short flat room, two ledges, and something with hit points. */
    private void buildBoss() {
        // Short enough that the boss walks into view after a couple of steps.
        cols = 20;
        for (int x = 0; x < LEVEL_W; x++) {
            solid[x][GROUND_ROW] = true;
            solid[x][GROUND_ROW + 1] = true;
            solid[x][GROUND_ROW + 2] = true;
        }
        // Flat floor only: any ledge between the dog and the boss swallows the shots.
        for (int k = 15; k < 19; k++) {
            solid[k][7] = true;
        }
        for (int y = 0; y < ROWS; y++) {
            solid[cols - 1][y] = true;
        }
        for (int i = 0; i < 6; i++) {
            coins.add(new Coin((4 + i * 2) * TILE, 5 * TILE));
        }
        boss = new Boss(10 * TILE, 3 * TILE, 14);
        goalX = Float.MAX_VALUE;   // this level is won by shooting, not by reaching a flag
    }

    /** Rolling ground with gaps, floating platforms and patrolling grumps. */
    private void buildMeadow() {

        // Ground with gaps.
        int x = 0;
        while (x < LEVEL_W) {
            int run = 6 + rng.nextInt(14);
            for (int i = 0; i < run && x < LEVEL_W; i++, x++) {
                solid[x][GROUND_ROW] = true;
                solid[x][GROUND_ROW + 1] = true;
                solid[x][GROUND_ROW + 2] = true;
            }
            if (x > 12 && x < LEVEL_W - 20) {
                int gap = 2 + rng.nextInt(2);
                x += gap;
            }
        }
        // Walls at the edges.
        for (int y = 0; y < ROWS; y++) {
            solid[0][y] = true;
            solid[LEVEL_W - 1][y] = true;
        }

        // Floating platforms and coins.
        for (int i = 0; i < 34; i++) {
            int cx = 8 + rng.nextInt(LEVEL_W - 24);
            int row = 4 + rng.nextInt(4);
            int len = 2 + rng.nextInt(4);
            boolean clear = true;
            for (int k = cx; k < Math.min(LEVEL_W - 2, cx + len); k++) {
                if (solid[k][row]) {
                    clear = false;
                }
            }
            if (!clear) {
                continue;
            }
            for (int k = cx; k < Math.min(LEVEL_W - 2, cx + len); k++) {
                solid[k][row] = true;
            }
            for (int k = cx; k < Math.min(LEVEL_W - 2, cx + len); k++) {
                coins.add(new Coin(k * TILE + TILE / 2f, row * TILE - 26f));
            }
        }

        // Coins resting on the ground.
        for (int i = 0; i < 40; i++) {
            int cx = 6 + rng.nextInt(LEVEL_W - 16);
            if (solid[cx][GROUND_ROW]) {
                coins.add(new Coin(cx * TILE + TILE / 2f, GROUND_ROW * TILE - 24f));
            }
        }

        // Patrolling foes on flat ground.
        for (int i = 0; i < 14; i++) {
            int cx = 16 + rng.nextInt(LEVEL_W - 40);
            if (solid[cx][GROUND_ROW] && solid[cx - 1][GROUND_ROW] && solid[cx + 1][GROUND_ROW]) {
                foes.add(new Foe(cx * TILE + 4f, GROUND_ROW * TILE - PH));
            }
        }

        goalX = (LEVEL_W - 8) * TILE;
        // The finish line needs solid ground under it.
        for (int k = LEVEL_W - 12; k < LEVEL_W - 2; k++) {
            solid[k][GROUND_ROW] = true;
            solid[k][GROUND_ROW + 1] = true;
        }
    }

    private void resetRun() {
        px = 3 * TILE;
        py = spawnRow * TILE - PH;
        vx = 0f;
        vy = 0f;
        onGround = true;
        faceRight = true;
        camX = 0f;
        coyote = 0f;
        jumpBuffer = 0f;
        walkPhase = 0f;
        runTime = 0f;
    }

    /** Bullets, enemy fire and the boss, advanced once per frame. */
    private void updateWeapons(float dt) {
        fireCooldown -= dt;
        if (fireHeld && fireCooldown <= 0f && state == RUNNING) {
            float speed = swim ? SHOT_SPEED * 0.6f : SHOT_SPEED;
            fireCooldown = swim ? 0.34f : 0.22f;
            float sx = px + (faceRight ? PW : -4f);
            float sy = py + PH * 0.42f;
            float bvx = faceRight ? speed : -speed;
            float bvy = 0f;
            if (boss != null && boss.hp > 0) {
                // The boss hovers above head height, so shots bend toward it; otherwise the
                // fight would be unwinnable without a platform perfectly at its altitude.
                float dx = (boss.x + BOSS_W / 2f) - sx;
                float dy = (boss.y + BOSS_H / 2f) - sy;
                if ((faceRight && dx > 0f) || (!faceRight && dx < 0f)) {
                    float len = Math.max(1f, (float) Math.hypot(dx, dy));
                    bvx = dx / len * speed;
                    bvy = dy / len * speed;
                }
            }
            shots.add(new Shot(sx, sy, bvx, bvy, false));
            if (ability == ABILITY_HASH) {
                // HASH: three barrels, one fork.
                shots.add(new Shot(sx, sy, bvx * 0.98f, bvy - 150f, false));
                shots.add(new Shot(sx, sy, bvx * 0.98f, bvy + 150f, false));
            }
        }

        float cam = camX;
        float view = viewWidthWorld();
        for (int i = shots.size() - 1; i >= 0; i--) {
            Shot s = shots.get(i);
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            if (s.x < cam - 260f || s.x > cam + view + 300f || s.y < -120f) {
                shots.remove(i);
                continue;
            }
            boolean gone = false;
            for (int k = 0; k < foes.size(); k++) {
                Foe f = foes.get(k);
                if (!f.alive) {
                    continue;
                }
                if (s.x > f.x && s.x < f.x + PW && s.y > f.y && s.y < f.y + PH) {
                    f.alive = false;
                    earned += 200;
                    gone = true;
                    break;
                }
            }
            if (!gone) {
                for (int k = powers.size() - 1; k >= 0; k--) {
                    Power p = powers.get(k);
                    if (s.x > p.x && s.x < p.x + POWER && s.y > p.y && s.y < p.y + POWER) {
                        powers.remove(k);
                        grantPower();
                        gone = true;
                        break;
                    }
                }
            }
            if (!gone && boss != null && boss.hp > 0
                    && s.x > boss.x && s.x < boss.x + BOSS_W
                    && s.y > boss.y && s.y < boss.y + BOSS_H) {
                boss.hp--;
                boss.hitFlash = 0.18f;
                earned += 50;
                gone = true;
                if (boss.hp <= 0) {
                    win();
                }
            }
            if (!gone && blocked((int) (s.x / TILE), (int) (s.y / TILE))) {
                gone = true;
            }
            if (gone) {
                shots.remove(i);
            }
        }

        if (boss != null) {
            boss.hitFlash = Math.max(0f, boss.hitFlash - dt);
            if (boss.hp > 0 && state == RUNNING) {
                boss.x += boss.dir * 42f * dt;
                if (boss.x < 7 * TILE) {
                    boss.x = 7 * TILE;
                    boss.dir = 1f;
                }
                if (boss.x > (cols - 7) * TILE) {
                    boss.x = (cols - 7) * TILE;
                    boss.dir = -1f;
                }
                boss.phase += dt;
                boss.y = 2.4f * TILE + (float) Math.sin(boss.phase * 1.4f) * 26f;
                boss.shotTimer -= dt;
                if (boss.shotTimer <= 0f) {
                    boss.shotTimer = 1.6f;
                    float sx = boss.x + BOSS_W / 2f;
                    float sy = boss.y + BOSS_H;
                    float dx = (px + PW / 2f) - sx;
                    float dy = (py + PH / 2f) - sy;
                    float len = Math.max(1f, (float) Math.hypot(dx, dy));
                    enemyShots.add(new Shot(sx, sy, dx / len * 270f, dy / len * 270f, true));
                }
            }
        }

        for (int i = enemyShots.size() - 1; i >= 0; i--) {
            Shot s = enemyShots.get(i);
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            if (s.y > ROWS * TILE || s.x < cam - 320f || s.x > cam + view + 320f) {
                enemyShots.remove(i);
                continue;
            }
            if (blocked((int) (s.x / TILE), (int) (s.y / TILE))) {
                enemyShots.remove(i);
                continue;
            }
            if (state == RUNNING && s.x + 6f > px && s.x - 6f < px + PW
                    && s.y + 6f > py && s.y - 6f < py + PH) {
                enemyShots.remove(i);
                die();
            }
        }
    }

    /** Called inside the scaled world block, so these are world units, like every other sprite. */
    private void drawPowers(Canvas canvas) {
        for (int i = 0; i < powers.size(); i++) {
            Power p = powers.get(i);
            float bob = (float) Math.sin(runTime * 3f + p.x) * 2.5f;
            float x = snapX(p.x);
            float y = snapY(p.y + bob);
            paint.setColor(0xFF6E4E0C);
            canvas.drawRoundRect(new RectF(x, y, x + POWER, y + POWER), 6f, 6f, paint);
            paint.setColor(0xFFF7C948);
            canvas.drawRoundRect(new RectF(x + 1.8f, y + 1.8f, x + POWER - 1.8f, y + POWER - 1.8f),
                    5f, 5f, paint);
            paint.setColor(0xFF3B2A06);
            // hand-drawn question mark
            canvas.drawRect(x + 8f, y + 5.5f, x + 16f, y + 8f, paint);
            canvas.drawRect(x + 14f, y + 8f, x + 16f, y + 12.5f, paint);
            canvas.drawRect(x + 10f, y + 11f, x + 14.5f, y + 13.5f, paint);
            canvas.drawRect(x + 9.5f, y + 15f, x + 14.5f, y + 18.5f, paint);
        }
    }

    private void drawShots(Canvas canvas) {
        for (int i = 0; i < shots.size(); i++) {
            Shot s = shots.get(i);
            paint.setColor(0x55F7C948);
            canvas.drawCircle(s.x, s.y, 9f, paint);
            paint.setColor(0xFFFFF7E6);
            canvas.drawCircle(s.x, s.y, 4.5f, paint);
        }
        for (int i = 0; i < enemyShots.size(); i++) {
            Shot s = enemyShots.get(i);
            paint.setColor(0x44FF6B5E);
            canvas.drawCircle(s.x, s.y, 11f, paint);
            paint.setColor(0xFFFF6B5E);
            canvas.drawCircle(s.x, s.y, 6f, paint);
        }
    }

    private void drawBoss(Canvas canvas) {
        if (boss == null) {
            return;
        }
        float x = snapX(boss.x);
        float y = snapY(boss.y);
        float w = BOSS_W;
        float h = BOSS_H;
        boolean flash = boss.hitFlash > 0f;

        paint.setColor(flash ? 0xFFFFFFFF : 0xFFB03A5B);
        canvas.drawRoundRect(new RectF(x, y, x + w, y + h), 14f, 14f, paint);

        paint.setColor(flash ? 0xFFFFE9B0 : 0xFF7A2038);
        path.reset();
        path.moveTo(x + w * 0.18f, y + 4f);
        path.lineTo(x + w * 0.30f, y - h * 0.34f);
        path.lineTo(x + w * 0.42f, y + 4f);
        path.close();
        canvas.drawPath(path, paint);
        path.reset();
        path.moveTo(x + w * 0.58f, y + 4f);
        path.lineTo(x + w * 0.70f, y - h * 0.34f);
        path.lineTo(x + w * 0.82f, y + 4f);
        path.close();
        canvas.drawPath(path, paint);

        paint.setColor(0xFFF7C948);
        canvas.drawCircle(x + w * 0.32f, y + h * 0.36f, h * 0.11f, paint);
        canvas.drawCircle(x + w * 0.68f, y + h * 0.36f, h * 0.11f, paint);
        paint.setColor(0xFF20100A);
        float look = boss.dir > 0f ? 4f : -4f;
        canvas.drawCircle(x + w * 0.32f + look, y + h * 0.36f, h * 0.05f, paint);
        canvas.drawCircle(x + w * 0.68f + look, y + h * 0.36f, h * 0.05f, paint);

        paint.setColor(0xFF2A0F18);
        canvas.drawRoundRect(new RectF(x + w * 0.30f, y + h * 0.60f, x + w * 0.70f, y + h * 0.80f),
                6f, 6f, paint);
    }

    private void restart() {
        buildLevel();
        lives = 3;
        earned = 0;
        coinCount = 0;
        state = RUNNING;
        resetRun();
    }

    // ---------------------------------------------------------------- update

    private void update(float dt) {
        runTime += dt;
        if (ability != ABILITY_NONE) {
            abilityTimer -= dt;
            if (abilityTimer <= 0f) {
                ability = ABILITY_NONE;
                abilityTimer = 0f;
            }
        }

        boolean jumpPressed = jumpHeld && !prevJumpHeld;
        prevJumpHeld = jumpHeld;
        if (jumpPressed) {
            jumpBuffer = 0.12f;
        } else {
            jumpBuffer -= dt;
        }
        coyote = onGround ? 0.1f : coyote - dt;

        float target = 0f;
        if (inputLeft && !inputRight) {
            target = -MOVE_SPEED;
            faceRight = false;
        } else if (inputRight && !inputLeft) {
            target = MOVE_SPEED;
            faceRight = true;
        }
        if (target == 0f) {
            if (vx > 0f) {
                vx = Math.max(0f, vx - FRICTION * dt);
            } else if (vx < 0f) {
                vx = Math.min(0f, vx + FRICTION * dt);
            }
        } else if (vx * target < 0f) {
            vx += Math.signum(target) * ACCEL * 2f * dt;
        } else {
            vx += Math.signum(target) * ACCEL * dt;
            if (Math.abs(vx) > MOVE_SPEED) {
                vx = (float) Math.signum(vx) * MOVE_SPEED;
            }
        }

        if (jumpBuffer > 0f && coyote > 0f) {
            vy = -(ability == ABILITY_MOON ? jumpV * 1.28f : jumpV);
            onGround = false;
            coyote = 0f;
            jumpBuffer = 0f;
        } else if (swim && jumpBuffer > 0f) {
            // Underwater there is nothing to push off, so every tap is a swim stroke.
            vy = -jumpV * 1.2f;
            jumpBuffer = 0f;
        }
        // Variable jump height: release early and the arc is shorter.
        if (!jumpHeld && vy < -240f && !swim) {
            vy = -240f;
        }

        vy += gravity * dt;
        if (vy > maxFall) {
            vy = maxFall;
        }

        moveX(vx * dt);
        moveY(vy * dt);
        updateWeapons(dt);

        if (onGround && Math.abs(vx) > 20f) {
            walkPhase += dt * 12f;
        } else if (onGround) {
            walkPhase = 0f;
        }

        for (int i = 0; i < coins.size(); i++) {
            Coin c = coins.get(i);
            if (c.taken) {
                continue;
            }
            if (ability == ABILITY_AIRDROP) {
                float dx = (px + PW / 2f) - c.x;
                float dy = (py + PH / 2f) - c.y;
                float d = (float) Math.hypot(dx, dy);
                if (d < 175f && d > 1f) {
                    c.x += dx / d * 270f * dt;
                    c.y += dy / d * 270f * dt;
                }
            }
            if (Math.abs(c.x - (px + PW / 2f)) < 26f && Math.abs(c.y - (py + PH / 2f)) < 30f) {
                c.taken = true;
                coinCount++;
                earned += 100;
            }
        }

        for (int i = powers.size() - 1; i >= 0; i--) {
            Power p = powers.get(i);
            // Generous box: a crate hovering a tile up is grabbed by jumping under it, and
            // a running dog clipping its corner still gets the power.
            if (p.x + POWER + 6f > px && p.x - 6f < px + PW
                    && p.y + POWER + 44f > py && p.y - 20f < py + PH) {
                powers.remove(i);
                grantPower();
            }
        }

        for (int i = 0; i < foes.size(); i++) {
            Foe f = foes.get(i);
            if (!f.alive) {
                continue;
            }
            f.x += f.dir * ENEMY_SPEED * dt;
            int col = (int) ((f.x + (f.dir > 0 ? PW : 0f)) / TILE);
            int row = (int) ((f.y + PH - 4f) / TILE);
            boolean wall = blocked(col, (int) (f.y / TILE)) || blocked(col, row);
            boolean floorAhead = blocked(col, (int) ((f.y + PH + 4f) / TILE));
            if (wall || (!swim && !floorAhead)) {
                f.dir = -f.dir;
                f.x += f.dir * 2f;
            }

            boolean hit = px + PW > f.x && px < f.x + PW && py + PH > f.y && py < f.y + PH;
            if (hit) {
                boolean stomp = vy > 80f && py + PH - vy * dt < f.y + PH * 0.6f;
                if (stomp) {
                    f.alive = false;
                    earned += 200;
                    vy = -520f;
                } else {
                    die();
                }
            }
        }

        // camX is in world units, so the viewport has to be converted from screen pixels
        // before it can be used for the dead zone or the right-hand clamp.
        float viewW = viewWidthWorld();
        float wantCam = px + PW / 2f - viewW * 0.38f;
        camX += (wantCam - camX) * Math.min(1f, dt * 8f);
        float maxCam = Math.max(0f, cols * TILE - viewW);
        if (camX < 0f) {
            camX = 0f;
        }
        if (camX > maxCam) {
            camX = maxCam;
        }

        if (py > ROWS * TILE + 120f) {
            die();
        }
        if (px + PW > goalX) {
            win();
        }
    }

    private void die() {
        if (state != RUNNING) {
            return;
        }
        if (ability == ABILITY_HODL) {
            // HODL eats one death: you are put back at the start, but keep the life.
            ability = ABILITY_NONE;
            abilityTimer = 0f;
            state = DEAD;
            postDelayed(new Runnable() {
                public void run() {
                    if (state == DEAD) {
                        resetRun();
                        state = RUNNING;
                    }
                }
            }, 900L);
            return;
        }
        lives--;
        if (lives <= 0) {
            state = OVER;
            if (earned > highScore) {
                highScore = earned;
                prefs.edit().putInt("high", highScore).apply();
            }
            publishRun();
        } else {
            state = DEAD;
            postDelayed(new Runnable() {
                public void run() {
                    if (state == DEAD) {
                        resetRun();
                        state = RUNNING;
                    }
                }
            }, 900L);
        }
    }

    private void win() {
        if (state != RUNNING) {
            return;
        }
        state = WON;
        earned += 1000 + lives * 250;
        if (earned > highScore) {
            highScore = earned;
            prefs.edit().putInt("high", highScore).apply();
        }
        publishRun();
    }

    /**
     * Signs the finished run onto the community board. Done on its own thread: the board reads and
     * re-checks every entry it holds, which has no business happening between two frames.
     */
    private void publishRun() {
        final Context context = getContext();
        final int score = earned;
        final String detail = "LEVEL " + LEVEL_NAMES[level];
        Thread worker = new Thread(new Runnable() {
            public void run() {
                BoardStore.publishRun(context, score, detail);
            }
        }, "arcade-board");
        worker.setDaemon(true);
        worker.start();
    }

    /** How much of the world fits on screen, in world units (tiles), not pixels. */
    private float viewWidthWorld() {
        float scale = getHeight() / (float) (ROWS * TILE);
        if (scale <= 0f) {
            return LEVEL_W * TILE;
        }
        return getWidth() / scale;
    }

    private boolean blocked(int col, int row) {
        if (col < 0 || col >= LEVEL_W) {
            return true;
        }
        if (row < 0 || row >= ROWS) {
            return false;
        }
        return solid[col][row];
    }

    private void moveX(float dx) {
        px += dx;
        int top = (int) (py / TILE);
        int bottom = (int) ((py + PH - 1f) / TILE);
        if (dx > 0f) {
            int col = (int) ((px + PW) / TILE);
            for (int r = top; r <= bottom; r++) {
                if (blocked(col, r)) {
                    px = col * TILE - PW;
                    vx = 0f;
                    break;
                }
            }
        } else if (dx < 0f) {
            int col = (int) (px / TILE);
            for (int r = top; r <= bottom; r++) {
                if (blocked(col, r)) {
                    px = (col + 1) * TILE;
                    vx = 0f;
                    break;
                }
            }
        }
        if (px < TILE) {
            px = TILE;
            vx = 0f;
        }
        float maxX = (cols - 1) * TILE - PW;
        if (px > maxX) {
            px = maxX;
            vx = 0f;
        }
    }

    private void moveY(float dy) {
        py += dy;
        int left = (int) (px / TILE);
        int right = (int) ((px + PW - 1f) / TILE);
        if (dy > 0f) {
            int row = (int) ((py + PH) / TILE);
            for (int c = left; c <= right; c++) {
                if (blocked(c, row)) {
                    py = row * TILE - PH;
                    vy = 0f;
                    onGround = true;
                    break;
                }
            }
        } else if (dy < 0f) {
            int row = (int) (py / TILE);
            for (int c = left; c <= right; c++) {
                if (blocked(c, row)) {
                    py = (row + 1) * TILE;
                    vy = 0f;
                    break;
                }
            }
        }
        if (dy > 0f) {
            // Walked off a ledge: stop counting as grounded.
            int row = (int) ((py + PH + 1f) / TILE);
            boolean support = false;
            for (int c = left; c <= right; c++) {
                if (blocked(c, row)) {
                    support = true;
                    break;
                }
            }
            if (!support) {
                onGround = false;
            }
        }
    }

    // ---------------------------------------------------------------- input

    boolean handleKey(int keyCode, boolean down) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_A:
                inputLeft = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_D:
                inputRight = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_W:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_BUTTON_R2:
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
                jumpHeld = down;
                if (down && (state == OVER || state == WON)) {
                    restart();
                }
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BUTTON_START:
                if (down && (state == OVER || state == WON)) {
                    restart();
                }
                return true;
            case KeyEvent.KEYCODE_X:
            case KeyEvent.KEYCODE_F:
            case KeyEvent.KEYCODE_BUTTON_X:
                fireHeld = down;
                return true;
            default:
                return false;
        }
    }

    boolean handleMotion(MotionEvent event) {
        int source = event.getSource();
        boolean pad = (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                || (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (source & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD;
        if (!pad) {
            return false;
        }
        float x = event.getAxisValue(MotionEvent.AXIS_X);
        float hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float ax = Math.abs(x) > Math.abs(hatX) ? x : hatX;
        inputLeft = ax < -0.4f;
        inputRight = ax > 0.4f;

        float y = event.getAxisValue(MotionEvent.AXIS_Y);
        float hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        float ay = Math.abs(y) > Math.abs(hatY) ? y : hatY;
        boolean up = ay < -0.6f;
        if (up && !jumpHeld && (state == OVER || state == WON)) {
            restart();
        }
        jumpHeld = up;
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (state == OVER || state == WON) {
                restart();
                return true;
            }
        }

        boolean left = false;
        boolean right = false;
        boolean jump = false;
        boolean fire = false;
        int count = event.getPointerCount();
        for (int i = 0; i < count; i++) {
            float x = event.getX(i);
            float y = event.getY(i);
            if (btnLeft.contains(x, y)) {
                left = true;
            } else if (btnRight.contains(x, y)) {
                right = true;
            } else if (btnJump.contains(x, y)) {
                jump = true;
            } else if (btnFire.contains(x, y)) {
                fire = true;
            }
        }
        inputLeft = left;
        inputRight = right;
        jumpHeld = jump;
        fireHeld = fire;
        return true;
    }

    // ---------------------------------------------------------------- render

    private void renderFrame(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float scale = h / (float) (ROWS * TILE);
        renderScale = scale;
        // Whole device pixels only: a fractionally placed world smears every moving sprite
        // across two pixel rows and reads as a ghost copy behind it.
        renderCam = Math.round(camX * scale) / scale;

        // Sky, drawn in screen space so it never scrolls.
        int[] sky;
        if (level == LEVEL_REEF) {
            sky = new int[]{0xFF062D4A, 0xFF0B5A73, 0xFF12879B, 0xFF36C2C0};
        } else if (level == LEVEL_SKY) {
            sky = new int[]{0xFF2B5FA8, 0xFF4F8FD6, 0xFF9BD0EE, 0xFFF3E4B8};
        } else if (level == LEVEL_MAZE) {
            sky = new int[]{0xFF0B0A14, 0xFF1D1533, 0xFF3A2350, 0xFF6B3A5E};
        } else if (level == LEVEL_BOSS) {
            sky = new int[]{0xFF160309, 0xFF3A0A16, 0xFF7A1220, 0xFFC0402A};
        } else {
            sky = new int[]{0xFF1B1035, 0xFF3B2140, 0xFFB85C2A, 0xFFF2A24B};
        }
        paint.setShader(new LinearGradient(0f, 0f, 0f, h, sky,
                new float[]{0f, 0.45f, 0.78f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, paint);
        paint.setShader(null);

        drawParallax(canvas, w, h, scale);

        canvas.save();
        canvas.scale(scale, scale);
        canvas.translate(-renderCam, 0f);

        drawTiles(canvas, scale);
        drawCoins(canvas);
        drawPowers(canvas);
        drawGoal(canvas);
        drawBoss(canvas);
        drawFoes(canvas);
        drawShibe(canvas);
        drawShots(canvas);

        canvas.restore();

        drawHud(canvas, w, h);
        drawPad(canvas, w, h);
    }

    private void drawParallax(Canvas canvas, int w, int h, float scale) {
        float horizon = h * 0.74f;
        paint.setColor(0xFF2A1B3D);
        path.reset();
        path.moveTo(0f, horizon);
        for (int i = 0; i <= w + 80; i += 80) {
            float worldX = (camX * 0.15f) + i;
            float bump = (float) (Math.sin(worldX * 0.004f) * 46f + Math.sin(worldX * 0.011f) * 20f);
            path.lineTo(i, horizon - 60f - bump);
        }
        path.lineTo(w, h);
        path.lineTo(0f, h);
        path.close();
        canvas.drawPath(path, paint);

        paint.setColor(0xFF3A2450);
        path.reset();
        path.moveTo(0f, horizon + 20f);
        for (int i = 0; i <= w + 60; i += 60) {
            float worldX = (camX * 0.3f) + i;
            float bump = (float) (Math.sin(worldX * 0.007f) * 30f);
            path.lineTo(i, horizon - 10f - bump);
        }
        path.lineTo(w, h);
        path.lineTo(0f, h);
        path.close();
        canvas.drawPath(path, paint);
    }

    private void drawTiles(Canvas canvas, float scale) {
        int firstCol = Math.max(0, (int) (camX / TILE) - 1);
        int lastCol = Math.min(LEVEL_W - 1, (int) ((camX + viewWidthWorld()) / TILE) + 1);
        for (int c = firstCol; c <= lastCol; c++) {
            for (int r = 0; r < ROWS; r++) {
                if (!solid[c][r]) {
                    continue;
                }
                float x = c * TILE;
                float y = r * TILE;
                boolean top = r == 0 || !solid[c][r - 1];
                tilePaint.setColor(top ? 0xFF8A5A22 : 0xFF5B3A16);
                canvas.drawRect(x, y, x + TILE, y + TILE, tilePaint);
                if (top) {
                    tilePaint.setColor(0xFFD9A15B);
                    canvas.drawRect(x, y, x + TILE, y + 6f, tilePaint);
                    tilePaint.setColor(0xFF6B4419);
                    canvas.drawRect(x, y + 6f, x + TILE, y + 9f, tilePaint);
                }
                tilePaint.setColor(0x22000000);
                canvas.drawRect(x + TILE - 2f, y, x + TILE, y + TILE, tilePaint);
            }
        }
    }

    private void drawCoins(Canvas canvas) {
        float viewW = viewWidthWorld();
        for (int i = 0; i < coins.size(); i++) {
            Coin c = coins.get(i);
            if (c.taken || c.x < camX - 40f || c.x > camX + viewW + 40f) {
                continue;
            }
            float bob = (float) Math.sin((runTime * 3f) + c.x * 0.05f) * 3f;
            float x = snapX(c.x);
            float y = snapY(c.y + bob);
            // Rim, band and face as three flat fills: a stroked circle here used to outline the
            // coin with an unset (black) paint, which read as a blurry shadow around every coin.
            paint.setColor(0xFF7A5310);
            canvas.drawCircle(x, y, 10f, paint);
            paint.setColor(0xFFC08A17);
            canvas.drawCircle(x, y, 8.6f, paint);
            paint.setColor(0xFFF7C948);
            canvas.drawCircle(x, y, 6.8f, paint);
            paint.setColor(0xFF7A5310);
            canvas.drawRect(x - 1.6f, y - 4f, x + 1.6f, y + 4f, paint);
        }
    }

    private void drawFoes(Canvas canvas) {
        float viewW = viewWidthWorld();
        for (int i = 0; i < foes.size(); i++) {
            Foe f = foes.get(i);
            if (!f.alive || f.x < camX - 60f || f.x > camX + viewW + 60f) {
                continue;
            }
            float wobble = (float) Math.sin(runTime * 8f + f.x) * 2f;
            float x = snapX(f.x);
            float y = snapY(f.y + wobble);
            paint.setColor(0xFF7A2418);
            canvas.drawRoundRect(new RectF(x, y, x + PW, y + PH), 8f, 8f, paint);
            paint.setColor(0xFFE8695C);
            canvas.drawRoundRect(new RectF(x + 1.2f, y + 1.2f, x + PW - 1.2f, y + PH - 1.2f), 7f, 7f, paint);
            paint.setColor(0xFFFFE0D6);
            canvas.drawCircle(x + 7f, y + 11f, 3.5f, paint);
            canvas.drawCircle(x + 15f, y + 11f, 3.5f, paint);
            paint.setColor(0xFF2A1512);
            canvas.drawCircle(x + 7f, y + 11f, 1.8f, paint);
            canvas.drawCircle(x + 15f, y + 11f, 1.8f, paint);
        }
    }

    private void drawGoal(Canvas canvas) {
        if (level == LEVEL_BOSS) {
            return;   // the boss is the goal; goalX is deliberately unusable there
        }
        float x = goalX;
        paint.setColor(0xFFF2EFE6);
        canvas.drawRect(x, GROUND_ROW * TILE - 150f, x + 5f, GROUND_ROW * TILE, paint);
        paint.setColor(0xFFF7C948);
        path.reset();
        path.moveTo(x + 5f, GROUND_ROW * TILE - 150f);
        path.lineTo(x + 75f, GROUND_ROW * TILE - 132f);
        path.lineTo(x + 5f, GROUND_ROW * TILE - 112f);
        path.close();
        canvas.drawPath(path, paint);
    }

    private void drawShibe(Canvas canvas) {
        float bob = onGround ? (float) Math.sin(walkPhase) * 1.5f : 0f;
        float x = snapX(px);
        float y = snapY(py + bob);
        if (corgi) {
            drawCorgi(canvas, x, y);
        } else {
            drawShibeBody(canvas, x, y);
        }
        drawOutfit(canvas, x, y);
        if (ability == ABILITY_HODL) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.6f);
            paint.setColor(0xCC66E0FF);
            canvas.drawCircle(x + PW / 2f, y + PH / 2f, 25f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    /** Low-slung corgi: same 22x30 hitbox, orange coat, white blaze, tall ears. */
    private void drawCorgi(Canvas canvas, float x, float y) {
        paint.setColor(0xFFE08A3C);
        canvas.drawRoundRect(new RectF(x, y + 13f, x + PW, y + PH), 6f, 6f, paint);

        paint.setColor(0xFFFBF3E6);
        canvas.drawRoundRect(new RectF(x + 4f, y + 19f, x + PW - 4f, y + PH), 5f, 5f, paint);

        paint.setColor(0xFFC9711F);
        path.reset();
        path.moveTo(x + 1f, y + 12f);
        path.lineTo(x + 4f, y - 4f);
        path.lineTo(x + 10f, y + 11f);
        path.close();
        canvas.drawPath(path, paint);
        path.reset();
        path.moveTo(x + 12f, y + 11f);
        path.lineTo(x + 18f, y - 4f);
        path.lineTo(x + 21f, y + 12f);
        path.close();
        canvas.drawPath(path, paint);

        paint.setColor(0xFFFBF3E6);
        canvas.drawRoundRect(new RectF(x + 5f, y + 10f, x + PW - 5f, y + 22f), 5f, 5f, paint);

        paint.setColor(0xFF241A10);
        float eyeShift = faceRight ? 3f : 0f;
        canvas.drawCircle(x + 8f + eyeShift, y + 15f, 1.9f, paint);
        canvas.drawCircle(x + 14f + eyeShift, y + 15f, 1.9f, paint);

        paint.setColor(0xFF2A1C10);
        canvas.drawCircle(x + (faceRight ? 16f : 6f), y + 19f, 2f, paint);

        paint.setColor(0xFFE08A3C);
        float step = onGround ? (float) Math.sin(walkPhase) * 3f : 1.5f;
        canvas.drawRect(x + 3f + step, y + PH - 3f, x + 7f + step, y + PH + 2f, paint);
        canvas.drawRect(x + PW - 7f - step, y + PH - 3f, x + PW - 3f - step, y + PH + 2f, paint);

        paint.setColor(0xFFFBF3E6);
        canvas.drawCircle(faceRight ? x - 1f : x + PW + 1f, y + 18f, 3f, paint);
    }

    /** Seasonal accessory drawn over whichever dog is playing. */
    private void drawOutfit(Canvas canvas, float x, float y) {
        if (outfit == OUTFIT_SPRING) {
            paint.setColor(0xFF5FA84A);
            canvas.drawRoundRect(new RectF(x + 1f, y + 3f, x + PW - 1f, y + 7f), 2f, 2f, paint);
            paint.setColor(0xFFFF8FB8);
            canvas.drawCircle(x + 4f, y + 2f, 2.8f, paint);
            canvas.drawCircle(x + 16f, y + 2f, 2.8f, paint);
            paint.setColor(0xFFFFE066);
            canvas.drawCircle(x + 4f, y + 2f, 1f, paint);
            canvas.drawCircle(x + 16f, y + 2f, 1f, paint);
        } else if (outfit == OUTFIT_SUMMER) {
            // straw visor, then sunglasses over the eyes
            paint.setColor(0xFFE8C377);
            canvas.drawRoundRect(new RectF(x - 2f, y + 1f, x + PW + 2f, y + 6f), 3f, 3f, paint);
            paint.setColor(0xFF1F1B16);
            canvas.drawRoundRect(new RectF(x + 2f, y + 9f, x + PW - 2f, y + 16f), 3f, 3f, paint);
            paint.setColor(0xFFFFF7E6);
            canvas.drawRect(x + 2f, y + 9f, x + PW - 2f, y + 10.4f, paint);
        } else if (outfit == OUTFIT_AUTUMN) {
            paint.setColor(0xFFD9622B);
            canvas.drawRoundRect(new RectF(x + 1f, y + 22f, x + PW - 1f, y + 26f), 2f, 2f, paint);
            canvas.drawRect(x + 3f, y + 26f, x + 7f, y + PH + 1f, paint);
        } else if (outfit == OUTFIT_WINTER) {
            paint.setColor(0xFFC0392B);
            canvas.drawRoundRect(new RectF(x + 2f, y - 1f, x + PW - 2f, y + 7f), 3f, 3f, paint);
            paint.setColor(0xFFF7F2E8);
            canvas.drawRoundRect(new RectF(x + 1f, y + 6f, x + PW - 1f, y + 10f), 2f, 2f, paint);
            canvas.drawCircle(x + PW / 2f, y - 3f, 2.6f, paint);
            canvas.drawRect(x + 1f, y + 22f, x + PW - 1f, y + 26f, paint);
        }
    }

    private void drawShibeBody(Canvas canvas, float x, float y) {
        float bob = 0f;

        paint.setColor(0xFFD9A15B);
        canvas.drawRoundRect(new RectF(x, y + 8f + bob, x + PW, y + PH), 7f, 7f, paint);

        // ears
        paint.setColor(0xFFB87A38);
        path.reset();
        path.moveTo(x + 1f, y + 10f + bob);
        path.lineTo(x + 6f, y - 2f + bob);
        path.lineTo(x + 11f, y + 9f + bob);
        path.close();
        canvas.drawPath(path, paint);
        path.reset();
        path.moveTo(x + 12f, y + 9f + bob);
        path.lineTo(x + 17f, y - 2f + bob);
        path.lineTo(x + 21f, y + 10f + bob);
        path.close();
        canvas.drawPath(path, paint);

        // muzzle
        paint.setColor(0xFFF7EAD2);
        canvas.drawRoundRect(new RectF(x + 3f, y + 15f + bob, x + PW - 3f, y + 25f + bob), 5f, 5f, paint);

        // eyes
        paint.setColor(0xFF241A10);
        float eyeShift = faceRight ? 3f : 0f;
        canvas.drawCircle(x + 7f + eyeShift, y + 13f + bob, 2f, paint);
        canvas.drawCircle(x + 15f + eyeShift, y + 13f + bob, 2f, paint);

        // nose
        paint.setColor(0xFF2A1C10);
        canvas.drawCircle(x + (faceRight ? 16f : 6f), y + 20f + bob, 2.2f, paint);

        // tail
        paint.setColor(0xFFC98F4C);
        float tail = (float) Math.sin(walkPhase * 0.9f) * 5f;
        path.reset();
        path.moveTo(faceRight ? x - 1f : x + PW + 1f, y + 16f + bob);
        path.quadTo(faceRight ? x - 10f : x + PW + 10f, y + 10f + tail, faceRight ? x - 4f : x + PW + 4f, y + 4f + bob);
        path.lineTo(faceRight ? x + 1f : x + PW - 1f, y + 12f + bob);
        path.close();
        canvas.drawPath(path, paint);

        // legs
        paint.setColor(0xFF8A5A22);
        float step = onGround ? (float) Math.sin(walkPhase) * 4f : 2f;
        canvas.drawRect(x + 3f + step, y + PH - 5f, x + 8f + step, y + PH + 2f, paint);
        canvas.drawRect(x + PW - 9f - step, y + PH - 5f, x + PW - 4f - step, y + PH + 2f, paint);
    }

    /** World x of a sprite, nudged so it lands on a whole device pixel. */
    private float snapX(float worldX) {
        if (renderScale <= 0f) {
            return worldX;
        }
        return renderCam + Math.round((worldX - renderCam) * renderScale) / renderScale;
    }

    private float snapY(float worldY) {
        if (renderScale <= 0f) {
            return worldY;
        }
        return Math.round(worldY * renderScale) / renderScale;
    }

    private void drawHud(Canvas canvas, int w, int h) {
        float top = 56f + insetTop;
        hudPaint.setTextSize(34f);
        hudPaint.setColor(0xFFFFF7E6);
        hudPaint.setShadowLayer(6f, 0f, 2f, 0xCC000000);
        canvas.drawText("SCORE " + earned, 28f, top, hudPaint);
        canvas.drawText("HIGH " + highScore, 28f, top + 40f, hudPaint);

        hudPaint.setColor(0xFFF7C948);
        canvas.drawText("LDOGE " + coinCount * 100, w - 330f, top, hudPaint);
        hudPaint.setColor(0xFFFFF7E6);
        canvas.drawText("LIVES " + Math.max(0, lives), w - 330f, top + 40f, hudPaint);

        if (runTime < 4f && state == RUNNING) {
            hudPaint.setTextSize(30f);
            hudPaint.setColor(0xDDF7C948);
            String hint;
            if (level == LEVEL_BOSS) {
                hint = "SHOOT THE BOSS";
            } else if (level == LEVEL_REEF) {
                hint = "TAP JUMP TO SWIM UP";
            } else if (level == LEVEL_SKY) {
                hint = "DO NOT LOOK DOWN";
            } else {
                hint = "GET TO THE FLAG";
            }
            canvas.drawText(hint, w / 2f - hint.length() * 8.6f, h * 0.32f, hudPaint);
        }

        if (ability != ABILITY_NONE) {
            hudPaint.setTextSize(26f);
            hudPaint.setColor(0xFF7FE08A);
            canvas.drawText(ABILITY_NAMES[ability] + " " + Math.round(abilityTimer) + "s",
                    28f, top + 84f, hudPaint);
        }

        hudPaint.setTextSize(26f);
        hudPaint.setColor(0xCCF7C948);
        String tag = "LEVEL " + LEVEL_NAMES[level];
        canvas.drawText(tag, w / 2f - tag.length() * 7.2f, top + 4f, hudPaint);

        if (boss != null) {
            float barW = w * 0.5f;
            float barH = 18f;
            float bx = (w - barW) / 2f;
            float by = top + 52f;
            paint.setColor(0x88000000);
            canvas.drawRoundRect(new RectF(bx, by, bx + barW, by + barH), 9f, 9f, paint);
            float frac = Math.max(0f, boss.hp / (float) boss.maxHp);
            paint.setColor(0xFFFF6B5E);
            canvas.drawRoundRect(new RectF(bx, by, bx + barW * frac, by + barH), 9f, 9f, paint);
            hudPaint.setTextSize(24f);
            hudPaint.setColor(0xFFFFF7E6);
            canvas.drawText("BOSS", bx - 76f, by + 15f, hudPaint);
        }

        if (state == OVER || state == WON) {
            paint.setColor(0xAA000000);
            canvas.drawRect(0f, 0f, w, h, paint);
            hudPaint.setTextSize(64f);
            hudPaint.setColor(state == WON ? 0xFFF7C948 : 0xFFFF6B5E);
            String title = state == WON ? "SUCH WIN" : "GAME OVER";
            canvas.drawText(title, w / 2f - title.length() * 19f, h * 0.44f, hudPaint);
            hudPaint.setTextSize(34f);
            hudPaint.setColor(0xFFFFF7E6);
            String hint = "score " + earned + "   ·   tap or press A to run again";
            canvas.drawText(hint, w / 2f - hint.length() * 8.6f, h * 0.56f, hudPaint);
        }
        if (state == DEAD) {
            hudPaint.setTextSize(44f);
            hudPaint.setColor(0xFFFF6B5E);
            canvas.drawText("MUCH OOPS", w / 2f - 130f, h * 0.34f, hudPaint);
        }
    }

    private void drawPad(Canvas canvas, int w, int h) {
        float pad = 22f;
        float size = h * 0.19f;
        float bottom = h - insetBottom;
        hudPaint.setTextSize(30f);
        btnLeft.set(pad, bottom - pad - size, pad + size, bottom - pad);
        btnRight.set(pad + size + 14f, bottom - pad - size, pad + size * 2f + 14f, bottom - pad);
        float jumpSize = size * 1.15f;
        btnJump.set(w - pad - jumpSize, bottom - pad - jumpSize, w - pad,
                bottom - pad - jumpSize * 0.15f);
        float fireSize = size * 0.92f;
        btnFire.set(btnJump.left - fireSize - 16f, btnJump.centerY() - fireSize / 2f,
                btnJump.left - 16f, btnJump.centerY() + fireSize / 2f);

        paint.setColor(0x33FFF7E6);
        canvas.drawRoundRect(btnLeft, 24f, 24f, paint);
        canvas.drawRoundRect(btnRight, 24f, 24f, paint);
        paint.setColor(0x44F7C948);
        canvas.drawCircle(btnJump.centerX(), btnJump.centerY(), jumpSize / 2f, paint);
        paint.setColor(0x44FF6B5E);
        canvas.drawCircle(btnFire.centerX(), btnFire.centerY(), fireSize / 2f, paint);

        paint.setColor(0xCCFFF7E6);
        canvas.drawText("<", btnLeft.centerX() - 12f, btnLeft.centerY() + 16f, hudPaint);
        canvas.drawText(">", btnRight.centerX() - 12f, btnRight.centerY() + 16f, hudPaint);
        hudPaint.setColor(0xFFFFF7E6);
        canvas.drawText("JUMP", btnJump.centerX() - 46f, btnJump.centerY() + 12f, hudPaint);
        canvas.drawText("FIRE", btnFire.centerX() - 38f, btnFire.centerY() + 11f, hudPaint);
    }

    // ---------------------------------------------------------------- model

    static class Shot {
        float x;
        float y;
        float vx;
        float vy;
        final boolean enemy;

        Shot(float x, float y, float vx, boolean enemy) {
            this(x, y, vx, 0f, enemy);
        }

        Shot(float x, float y, float vx, float vy, boolean enemy) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.enemy = enemy;
        }
    }

    static class Boss {
        float x;
        float y;
        int hp;
        final int maxHp;
        float dir = -1f;
        float phase;
        float shotTimer = 1.4f;
        float hitFlash;

        Boss(float x, float y, int hp) {
            this.x = x;
            this.y = y;
            this.hp = hp;
            this.maxHp = hp;
        }
    }

    static class Power {
        final float x;
        final float y;

        Power(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    static class Coin {
        float x;
        float y;
        boolean taken;

        Coin(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    static class Foe {
        float x;
        final float y;
        float dir = 1f;
        boolean alive = true;

        Foe(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }
}
