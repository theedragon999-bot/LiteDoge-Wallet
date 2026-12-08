package info.litedoge.wallet.pool;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Eight-ball on a 2:1 table, in table units (1000 x 500) so the physics do not care about the
 * screen size. The engine owns the rack, the shot, the rules and the turn; the view only draws
 * it and hands it an aim.
 *
 * <p>Rules: open table after the break, groups assigned by the first legal pot, call pocket not
 * required, fouls give ball in hand, potting the 8 early or on a foul loses. The 8 on the break
 * is re-spotted.
 */
public final class Pool implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final float W = 1000f;
    public static final float H = 500f;
    public static final float RAIL = 26f;
    public static final float R = 11.6f;
    public static final float POCKET = 24f;
    public static final float FRICTION = 1.35f;
    public static final float STOP = 4f;

    public static final int OPEN = 2;
    public static final int SOLIDS = 0;
    public static final int STRIPES = 1;

    public static final class Ball implements Serializable {
        private static final long serialVersionUID = 1L;

        public final int id;
        public float x;
        public float y;
        public float vx;
        public float vy;
        public boolean onTable = true;

        Ball(int id) {
            this.id = id;
        }

        public boolean cue() {
            return id == 0;
        }

        public boolean eight() {
            return id == 8;
        }

        public boolean solid() {
            return id >= 1 && id <= 7;
        }

        public boolean striped() {
            return id >= 9 && id <= 15;
        }

        public int group() {
            return solid() ? SOLIDS : striped() ? STRIPES : -1;
        }
    }

    public final Ball[] balls = new Ball[16];
    public int turn;
    public final int[] group = {OPEN, OPEN};
    public boolean ballInHand;
    public boolean shooting;
    public boolean gameOver;
    public int winner = -1;
    public String message = "";
    public String lastEvent = "";
    public int shots;

    private int firstHit = -1;
    private boolean railAfterHit;
    private final List<Integer> potted = new ArrayList<Integer>();
    private boolean cuePotted;
    private int groupAtShot = OPEN;
    private int remainingAtShot = 99;
    public boolean breakShot = true;
    private final Random rng = new Random(20261206L);

    public Pool() {
        for (int i = 0; i < balls.length; i++) {
            balls[i] = new Ball(i);
        }
        rack();
    }

    // ------------------------------------------------------------------ setup

    public final void rack() {
        for (Ball b : balls) {
            b.onTable = true;
            b.vx = 0f;
            b.vy = 0f;
        }
        turn = 0;
        group[0] = OPEN;
        group[1] = OPEN;
        ballInHand = false;
        shooting = false;
        gameOver = false;
        winner = -1;
        message = "";
        lastEvent = "";
        shots = 0;
        breakShot = true;
        firstHit = -1;
        potted.clear();
        cuePotted = false;

        balls[0].x = W * 0.25f;
        balls[0].y = H * 0.5f;

        int[] order = {1, 9, 2, 3, 8, 10, 11, 4, 12, 5, 6, 13, 7, 14, 15};
        // Shuffle the non-8 balls a little; the 8 stays at the heart of the pack.
        for (int i = 0; i < order.length; i++) {
            if (order[i] == 8) {
                continue;
            }
            int j = rng.nextInt(order.length);
            if (order[j] != 8) {
                int t = order[i];
                order[i] = order[j];
                order[j] = t;
            }
        }
        float apexX = W * 0.7f;
        float dx = 2f * R * 0.866f;
        int at = 0;
        for (int row = 0; row < 5; row++) {
            for (int i = 0; i <= row; i++) {
                Ball b = balls[order[at++]];
                b.x = apexX + row * dx;
                b.y = H * 0.5f + (i - row / 2f) * (2f * R + 0.6f);
            }
        }
    }

    public static float[][] pockets() {
        return new float[][]{
                {RAIL, RAIL}, {W / 2f, RAIL + 2f}, {W - RAIL, RAIL},
                {RAIL, H - RAIL}, {W / 2f, H - RAIL - 2f}, {W - RAIL, H - RAIL}
        };
    }

    // ------------------------------------------------------------------ shot

    public void shoot(float dirX, float dirY, float power) {
        if (shooting || gameOver) {
            return;
        }
        Ball cue = balls[0];
        if (!cue.onTable) {
            return;
        }
        float len = (float) Math.hypot(dirX, dirY);
        if (len < 1e-4f) {
            return;
        }
        float speed = 260f + Math.max(0f, Math.min(1f, power)) * 1520f;
        cue.vx = dirX / len * speed;
        cue.vy = dirY / len * speed;
        firstHit = -1;
        railAfterHit = false;
        potted.clear();
        cuePotted = false;
        groupAtShot = group[turn];
        remainingAtShot = remaining(groupAtShot);
        shooting = true;
        shots++;
        ballInHand = false;
        message = "";
    }

    /** Advances the table. Returns true while anything is still rolling. */
    public boolean step(float dt) {
        if (!shooting) {
            return false;
        }
        int sub = Math.max(1, Math.min(10, (int) Math.ceil(dt / 0.0035f)));
        float h = dt / sub;
        for (int i = 0; i < sub; i++) {
            simulate(h);
            if (!moving()) {
                break;
            }
        }
        if (!moving()) {
            endShot();
            return false;
        }
        return true;
    }

    private boolean moving() {
        for (Ball b : balls) {
            if (b.onTable && (b.vx * b.vx + b.vy * b.vy) > STOP * STOP) {
                return true;
            }
        }
        return false;
    }

    private void simulate(float h) {
        for (Ball b : balls) {
            if (!b.onTable) {
                continue;
            }
            b.x += b.vx * h;
            b.y += b.vy * h;
            float damp = Math.max(0f, 1f - FRICTION * h);
            b.vx *= damp;
            b.vy *= damp;
            if (b.vx * b.vx + b.vy * b.vy < STOP * STOP) {
                b.vx = 0f;
                b.vy = 0f;
            }
        }
        collide();
        for (Ball b : balls) {
            if (!b.onTable) {
                continue;
            }
            pockets(b);
            if (b.onTable) {
                cushions(b);
            }
        }
    }

    private void collide() {
        for (int i = 0; i < balls.length; i++) {
            Ball a = balls[i];
            if (!a.onTable) {
                continue;
            }
            for (int j = i + 1; j < balls.length; j++) {
                Ball b = balls[j];
                if (!b.onTable) {
                    continue;
                }
                float dx = b.x - a.x;
                float dy = b.y - a.y;
                float d2 = dx * dx + dy * dy;
                float min = 2f * R;
                if (d2 >= min * min || d2 < 1e-6f) {
                    continue;
                }
                float d = (float) Math.sqrt(d2);
                float nx = dx / d;
                float ny = dy / d;
                float push = (min - d) / 2f;
                a.x -= nx * push;
                a.y -= ny * push;
                b.x += nx * push;
                b.y += ny * push;
                float rvn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
                if (rvn < 0f) {
                    float imp = -(1f + 0.96f) * rvn / 2f;
                    a.vx -= imp * nx;
                    a.vy -= imp * ny;
                    b.vx += imp * nx;
                    b.vy += imp * ny;
                    if (firstHit < 0) {
                        if (a.id == 0) {
                            firstHit = b.id;
                        } else if (b.id == 0) {
                            firstHit = a.id;
                        }
                    }
                }
            }
        }
    }

    private void pockets(Ball b) {
        for (float[] p : pockets()) {
            float dx = b.x - p[0];
            float dy = b.y - p[1];
            if (dx * dx + dy * dy < POCKET * POCKET) {
                b.onTable = false;
                b.vx = 0f;
                b.vy = 0f;
                if (b.id == 0) {
                    cuePotted = true;
                } else {
                    potted.add(b.id);
                }
                return;
            }
        }
    }

    private void cushions(Ball b) {
        float minX = RAIL + R;
        float maxX = W - RAIL - R;
        float minY = RAIL + R;
        float maxY = H - RAIL - R;
        boolean hit = false;
        if (b.x < minX) {
            b.x = minX;
            b.vx = Math.abs(b.vx) * 0.9f;
            hit = true;
        } else if (b.x > maxX) {
            b.x = maxX;
            b.vx = -Math.abs(b.vx) * 0.9f;
            hit = true;
        }
        if (b.y < minY) {
            b.y = minY;
            b.vy = Math.abs(b.vy) * 0.9f;
            hit = true;
        } else if (b.y > maxY) {
            b.y = maxY;
            b.vy = -Math.abs(b.vy) * 0.9f;
            hit = true;
        }
        if (hit && firstHit >= 0) {
            railAfterHit = true;
        }
    }

    // ------------------------------------------------------------------ rules

    private void endShot() {
        shooting = false;
        lastEvent = "";
        int me = turn;
        int opp = 1 - turn;
        boolean foul = cuePotted;

        if (!foul) {
            if (firstHit < 0) {
                foul = true;
                lastEvent = "No ball was hit";
            } else if (group[me] == OPEN) {
                if (firstHit == 8) {
                    foul = true;
                    lastEvent = "The 8 is not a legal first ball on an open table";
                }
            } else if (firstHit == 8) {
                if (remainingAtShot > 0) {
                    foul = true;
                    lastEvent = "The 8 can only be hit once your group is cleared";
                }
            } else if (balls[firstHit].group() != group[me]) {
                foul = true;
                lastEvent = "Wrong group hit first";
            }
            if (!foul && potted.isEmpty() && !railAfterHit) {
                foul = true;
                lastEvent = "Nothing reached a cushion after the hit";
            }
        }

        boolean eight = potted.contains(8);
        if (eight) {
            if (breakShot && !foul) {
                respotEight();
                potted.remove(Integer.valueOf(8));
                lastEvent = "8 on the break — re-spotted";
            } else {
                boolean legal = !foul && groupAtShot != OPEN && remainingAtShot == 0
                        && firstHit == 8;
                win(legal ? me : opp, legal
                        ? "Potted the 8 after clearing the table."
                        : "The 8 went down early.");
                return;
            }
        }

        if (!foul && groupAtShot == OPEN) {
            int solids = 0;
            int stripes = 0;
            for (int id : potted) {
                Ball b = balls[id];
                if (b.solid()) {
                    solids++;
                } else if (b.striped()) {
                    stripes++;
                }
            }
            if (solids > 0 && stripes == 0) {
                group[me] = SOLIDS;
                group[opp] = STRIPES;
                lastEvent = names(me) + " take the solids";
            } else if (stripes > 0 && solids == 0) {
                group[me] = STRIPES;
                group[opp] = SOLIDS;
                lastEvent = names(me) + " take the stripes";
            }
        }

        boolean keepTurn = !foul && !potted.isEmpty();
        if (foul) {
            ballInHand = true;
            turn = opp;
            if (!balls[0].onTable) {
                balls[0].onTable = true;
                balls[0].vx = 0f;
                balls[0].vy = 0f;
                balls[0].x = W * 0.25f;
                balls[0].y = H * 0.5f;
            }
            lastEvent = (lastEvent.length() == 0 ? "Foul" : lastEvent) + " — ball in hand";
        } else if (!keepTurn) {
            turn = opp;
        }
        breakShot = false;
        if (potted.isEmpty() && !foul) {
            lastEvent = "Safe";
        }
        message = lastEvent;
    }

    private void win(int who, String why) {
        gameOver = true;
        winner = who;
        message = why;
        shooting = false;
    }

    private void respotEight() {
        Ball eight = balls[8];
        eight.onTable = true;
        eight.vx = 0f;
        eight.vy = 0f;
        eight.x = W * 0.7f;
        eight.y = H * 0.5f;
        for (int tries = 0; tries < 80 && !holeFree(eight.x, eight.y, 8); tries++) {
            eight.x = W * 0.7f + (tries % 8) * 26f;
            eight.y = H * 0.5f + (tries / 8) * 26f - 100f;
        }
    }

    private boolean holeFree(float x, float y, int ignore) {
        for (Ball b : balls) {
            if (b.onTable && b.id != ignore) {
                float dx = b.x - x;
                float dy = b.y - y;
                if (dx * dx + dy * dy < 4f * R * R) {
                    return false;
                }
            }
        }
        return true;
    }

    public int remaining(int g) {
        if (g != SOLIDS && g != STRIPES) {
            return 99;
        }
        int n = 0;
        for (Ball b : balls) {
            if (b.onTable && b.group() == g) {
                n++;
            }
        }
        return n;
    }

    public int remainingFor(int seat) {
        return remaining(group[seat]);
    }

    /** Ball ids that may be hit first by this seat right now. */
    public int[] legalTargets(int seat) {
        int g = group[seat];
        List<Integer> ids = new ArrayList<Integer>();
        if (g == OPEN) {
            for (int i = 1; i <= 15; i++) {
                if (i != 8) {
                    ids.add(i);
                }
            }
        } else {
            for (int i = 1; i <= 15; i++) {
                if (balls[i].group() == g) {
                    ids.add(i);
                }
            }
            if (remaining(g) == 0) {
                ids.add(8);
            }
        }
        int[] out = new int[ids.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ids.get(i);
        }
        return out;
    }

    /** Ball in hand: put the cue down, anywhere inside the rails that is not on another ball. */
    public boolean placeCue(float x, float y) {
        if (gameOver) {
            return false;
        }
        x = Math.max(RAIL + R + 0.5f, Math.min(W - RAIL - R - 0.5f, x));
        y = Math.max(RAIL + R + 0.5f, Math.min(H - RAIL - R - 0.5f, y));
        if (!holeFree(x, y, 0)) {
            return false;
        }
        Ball cue = balls[0];
        cue.onTable = true;
        cue.x = x;
        cue.y = y;
        cue.vx = 0f;
        cue.vy = 0f;
        ballInHand = false;
        return true;
    }

    public boolean canPlaceCue(float x, float y) {
        float minX = RAIL + R;
        float maxX = W - RAIL - R;
        float minY = RAIL + R;
        float maxY = H - RAIL - R;
        return x >= minX && x <= maxX && y >= minY && y <= maxY && holeFree(x, y, 0);
    }

    public String names(int seat) {
        return seat == 0 ? "You" : "Corgi";
    }

    public String groupName(int seat) {
        int g = group[seat];
        return g == SOLIDS ? "solids" : g == STRIPES ? "stripes" : "open table";
    }
}
