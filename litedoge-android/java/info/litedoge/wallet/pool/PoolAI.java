package info.litedoge.wallet.pool;

import java.util.Random;

/**
 * The Corgi at the other end of the table. It looks for a ball it may hit, a pocket to send it
 * to, and a clear line for both the cue and the object ball; if nothing pots, it plays a safe
 * at the nearest legal ball rather than handing over an easy table. A little aim error keeps
 * it beatable.
 */
public final class PoolAI {

    private final Random rng;

    public PoolAI(long seed) {
        rng = new Random(seed);
    }

    /** {dirX, dirY, power} for the current shooter. */
    public float[] shot(Pool p) {
        if (p.ballInHand) {
            placeCue(p);
        }
        Pool.Ball cue = p.balls[0];
        int[] legal = p.legalTargets(p.turn);
        float bestScore = Float.MAX_VALUE;
        float dirX = 0f;
        float dirY = 1f;
        float power = 0.5f;

        for (int id : legal) {
            Pool.Ball b = p.balls[id];
            if (!b.onTable) {
                continue;
            }
            for (float[] pocket : Pool.pockets()) {
                float px = pocket[0] - b.x;
                float py = pocket[1] - b.y;
                float pd = (float) Math.hypot(px, py);
                if (pd < 1f) {
                    continue;
                }
                float ux = px / pd;
                float uy = py / pd;
                float gx = b.x - ux * 2f * Pool.R;
                float gy = b.y - uy * 2f * Pool.R;
                if (gx < Pool.RAIL + Pool.R || gx > Pool.W - Pool.RAIL - Pool.R
                        || gy < Pool.RAIL + Pool.R || gy > Pool.H - Pool.RAIL - Pool.R) {
                    continue;
                }
                if (!clear(p, cue.x, cue.y, gx, gy, 0, id)) {
                    continue;
                }
                if (!clear(p, b.x, b.y, pocket[0], pocket[1], id, -1)) {
                    continue;
                }
                float cd = (float) Math.hypot(gx - cue.x, gy - cue.y);
                float score = cd + pd * 1.35f;
                if (score < bestScore) {
                    bestScore = score;
                    dirX = gx - cue.x;
                    dirY = gy - cue.y;
                    power = 0.34f + Math.min(0.55f, (cd + pd) / 1800f);
                }
            }
        }

        if (bestScore == Float.MAX_VALUE) {
            float nearest = Float.MAX_VALUE;
            for (int id : legal) {
                Pool.Ball b = p.balls[id];
                if (!b.onTable) {
                    continue;
                }
                float d = (float) Math.hypot(b.x - cue.x, b.y - cue.y);
                if (d < nearest) {
                    nearest = d;
                    dirX = b.x - cue.x;
                    dirY = b.y - cue.y;
                    power = 0.60f;
                }
            }
            if (nearest == Float.MAX_VALUE) {
                dirX = 1f;
                dirY = 0f;
                power = 0.3f;
            }
        }

        float len = (float) Math.hypot(dirX, dirY);
        if (len < 1e-4f) {
            return new float[]{1f, 0f, 0.4f};
        }
        float err = (rng.nextFloat() - 0.5f) * 0.028f;
        float cos = (float) Math.cos(err);
        float sin = (float) Math.sin(err);
        float nx = (dirX * cos - dirY * sin) / len;
        float ny = (dirX * sin + dirY * cos) / len;
        return new float[]{nx, ny, power};
    }

    private void placeCue(Pool p) {
        for (float y = Pool.H * 0.28f; y <= Pool.H * 0.72f; y += 16f) {
            for (float x = Pool.W * 0.16f; x <= Pool.W * 0.46f; x += 16f) {
                if (p.canPlaceCue(x, y)) {
                    p.placeCue(x, y);
                    return;
                }
            }
        }
        p.placeCue(Pool.W * 0.25f, Pool.H * 0.5f);
    }

    /** True when the straight line between the two points passes no ball (bar the ignored ones). */
    private boolean clear(Pool p, float x0, float y0, float x1, float y1, int ignoreA, int ignoreB) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len2 = dx * dx + dy * dy;
        for (Pool.Ball b : p.balls) {
            if (!b.onTable || b.id == ignoreA || b.id == ignoreB) {
                continue;
            }
            float t = len2 < 1e-6f ? 0f : ((b.x - x0) * dx + (b.y - y0) * dy) / len2;
            t = Math.max(0f, Math.min(1f, t));
            float cx = x0 + dx * t;
            float cy = y0 + dy * t;
            float d = (float) Math.hypot(b.x - cx, b.y - cy);
            if (d < 2f * Pool.R * 0.98f) {
                return false;
            }
        }
        return true;
    }
}
