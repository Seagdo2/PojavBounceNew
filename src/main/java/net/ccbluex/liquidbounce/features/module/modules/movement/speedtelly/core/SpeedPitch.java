package net.ccbluex.liquidbounce.features.module.modules.movement.speedtelly.core;

/** The vertical arc across a Classic rebound continues through the horizontal reversal. */
public final class SpeedPitch {
    private boolean active;
    private long start, end, descent = Long.MAX_VALUE, contact;
    private float lowSight, highSight, placementSight;
    private double remainingDrop, followTime, approachBias;

    public void lift(long start, long end, float from, float to) {
        active = true;
        this.start = start;
        this.end = Math.max(start + 1, end);
        lowSight = from;
        highSight = to;
        remainingDrop = 0;
        approachBias = 0;
        descent = Long.MAX_VALUE;
    }

    /** Reach a single sight without overshooting it. Vary the approach once per turn. */
    public void approach(long start, long by, float from, float target, double bias) {
        lift(start, by, from, target);
        approachBias = bias;
        descent = contact = end;
        placementSight = target;
    }

    /** Approach the ground sight, then keep lowering gently until the turn begins. */
    public void lookTowardGround(long start, long nearGround, float from, float ground, double reserve, double duration) {
        double tail = Math.min(reserve, Math.max(0, ground - from) * .18);
        lift(start, nearGround, from, (float)(ground - tail));
        if (tail == 0) return;
        remainingDrop = tail;
        followTime = Math.max(duration, tail * (end - start) / (2 * (highSight - lowSight)));
    }

    public void settle(long at, long by, float pitch) {
        descent = at;
        contact = Math.max(at + 1, by);
        placementSight = pitch;
    }

    public boolean active() { return active; }
    public void clear() { active = false; }
    public boolean finished(long sample) { return descent != Long.MAX_VALUE && sample >= contact; }

    public float at(long sample) {
        if (sample >= contact && descent == contact) return placementSight;
        float fraction = smooth(sample, start, end);
        fraction += (float)(approachBias * fraction * (1 - fraction));
        float lifted = lowSight + (highSight - lowSight) * fraction;
        if (remainingDrop > 0) {
            if (sample < end) {
                double t = Math.max(0, (sample - start) / (double)(end - start));
                lifted += (float)(remainingDrop / followTime * (end - start) * t*t*(t-1));
            } else {
                double elapsed = sample - end;
                lifted += (float)(remainingDrop * elapsed / (followTime + elapsed));
            }
        }
        if (sample <= descent) return lifted;
        return lifted + (placementSight - lifted) * smooth(sample, descent, contact);
    }

    private static float smooth(long sample, long from, long to) {
        double t = Math.min(1, Math.max(0, (sample - from) / (double)(to - from)));
        return (float)(t*t*(3 - 2*t));
    }
}
