package net.ccbluex.liquidbounce.features.module.modules.movement.speedtelly.core;

/** Immutable throughout the flat row. A click cannot restart or slow this stroke. */
public final class FlatLine {
    private final long start;
    private final int duration;
    private final Arc arc;
    private final float fromPitch, toPitch, bias;
    private final long[] contactTimes;
    private final long[] strokeTimes;
    private final float[] contactPitches;
    private final boolean gentleEntry;

    /** A large-radius circle through the endpoints of the stroke in yaw/pitch space. */
    public static final class Arc {
        private final double centerYaw, centerPitch, radiusSquared, rootSign;
        private final float startYaw, startPitch;
        private final boolean bendLate;
        public Arc(float yaw, float pitch, float endYaw, double bend) {
            this(yaw, pitch, endYaw, bend, false);
        }
        public Arc(float yaw, float pitch, float endYaw, double bend, boolean bendLate) {
            startYaw = yaw;
            startPitch = pitch;
            this.bendLate = bendLate;
            double dx=endYaw-yaw, dy=Math.max(8, 86-pitch);
            double chord=Math.hypot(dx,dy);
            double sag=Math.copySign(Math.max(0.08, Math.min(Math.abs(bend), Math.abs(dx)*0.1)), bend);
            double offset=chord*chord/(8*sag)-sag/2;
            centerYaw=yaw+dx/2+dy/chord*offset;
            centerPitch=pitch+dy/2-dx/chord*offset;
            double x=yaw-centerYaw, y=pitch-centerPitch;
            radiusSquared=x*x+y*y;
            rootSign=Math.signum(x);
        }
        public float yaw(float pitch) {
            double y=pitch-centerPitch;
            float yaw = (float)(centerYaw+rootSign*Math.sqrt(Math.max(0,radiusSquared-y*y)));
            if (!bendLate) return yaw;
            // The first five-flat face is far behind the eye. Keep the early
            // part of the stroke inside it, then carry the bend into the turnout.
            double t = Math.max(0, Math.min(1, (pitch - startPitch) / Math.max(8, 86 - startPitch)));
            return startYaw + (float)((yaw - startYaw) * t * t * (3 - 2 * t));
        }
    }

    public FlatLine(long start, int duration, Arc arc, float fromPitch, float toPitch, float bias) {
        this.start = start;
        this.duration = duration;
        this.arc = arc;
        this.fromPitch = fromPitch;
        this.toPitch = toPitch;
        this.bias = bias;
        contactTimes = null;
        strokeTimes = null;
        contactPitches = null;
        gentleEntry = false;
    }

    public FlatLine(Arc arc, long[] times, float[] pitches) {
        this(arc, times, pitches, false);
    }

    public FlatLine(Arc arc, long[] times, float[] pitches, boolean gentleEntry) {
        this(arc, times, times, pitches, gentleEntry);
    }

    /** Contacts retain their poll times; the camera interpolates on the ticks when they are delivered. */
    public static FlatLine queuedOpening(Arc arc, long[] polls, long[] ticks, float[] pitches) {
        return new FlatLine(arc, polls, ticks, pitches, false);
    }

    private FlatLine(Arc arc, long[] polls, long[] times, float[] pitches, boolean gentleEntry) {
        this.arc = arc;
        this.gentleEntry = gentleEntry;
        contactTimes = polls.clone();
        strokeTimes = polls == times ? contactTimes : times.clone();
        contactPitches = pitches.clone();
        start = times[0];
        duration = (int)(times[times.length - 1] - start);
        fromPitch = pitches[0];
        toPitch = pitches[pitches.length - 1];
        bias = 0;
    }

    public float yaw(float pitch) { return arc.yaw(pitch); }

    public boolean hasContactSchedule() { return contactTimes != null; }

    public long firstContact() { return contactTimes[1]; }

    public long lastSample(boolean queued) {
        long end = start + duration;
        return queued && contactTimes != null && strokeTimes == contactTimes
                ? end + Math.floorMod(-end, (long)TurnPath.SAMPLES_PER_TICK) : end;
    }

    /** Join from the live camera to the first scheduled face on its actual delivery tick. */
    public Entry entry(long from, float pitch, double rate, long nextPoll, boolean queued) {
        long poll = contactTimes == null ? nextPoll : contactTimes[1];
        long end = queued ? poll + Math.floorMod(-poll, (long)TurnPath.SAMPLES_PER_TICK) : poll;
        if (end <= from) return null;
        float at = pitch(queued && contactTimes != null ? queuedSample(end, poll) : poll);
        long after = queued && contactTimes != null ? queuedSample(end + 4, Long.MAX_VALUE) : poll + 4;
        double span = end - from;
        double rise = at - pitch;
        if (rise <= 0) return null;
        double in = Math.max(0, rate * span);
        double out = Math.max(0, (pitch(after) - at) * span / 4);
        double scale = Math.min(1, 3 * rise / Math.max(1e-9, Math.hypot(in, out)));
        return new Entry(from, end, pitch, at, in * scale, out * scale);
    }

    public static final class Entry {
        private final long start, end;
        private final float from, to;
        private final double in, out;

        private Entry(long start, long end, float from, float to, double in, double out) {
            this.start = start;
            this.end = end;
            this.from = from;
            this.to = to;
            this.in = in;
            this.out = out;
        }

        public long end() { return end; }

        public float pitch(long sample) {
            double t = Math.max(0, Math.min(1, (sample - start) / (double)(end - start)));
            double left = 1 - t;
            return (float)(from + (to - from)*t*t*(3 - 2*t) + t*left*(left*in - t*out));
        }
    }

    public boolean contactDue(int index, long sample) {
        return contactTimes == null || index >= 0 && index + 1 < contactTimes.length
                && sample >= contactTimes[index + 1];
    }

    /** Map a frame to the original stroke. Queued contacts arrive together at the next tick. */
    public long queuedSample(long wallTime, long pressTime) {
        if (strokeTimes != contactTimes) return wallTime;
        long previousWall = start, previousPose = start;
        final int step = TurnPath.SAMPLES_PER_TICK;
        for (int i = 1; i < contactTimes.length; ) {
            long first = contactTimes[i++];
            long boundary = first + Math.floorMod(-first, (long)step);
            long last = first;
            while (i < contactTimes.length && contactTimes[i] <= boundary) last = contactTimes[i++];
            if (wallTime < boundary) {
                long elapsed = Math.max(0, wallTime - previousWall);
                return previousPose + elapsed * (first - previousPose) / (boundary - previousWall);
            }
            if (wallTime == boundary) return Math.max(first, Math.min(last, pressTime));
            previousWall = boundary;
            previousPose = last;
        }
        return previousPose;
    }

    public float pitch(long sample) {
        if (contactTimes != null) return openingPitch(sample);
        double t = Math.min(1, Math.max(0, (sample-start) / (double)duration));
        double u = t + bias*t*(1-t);
        // One acceleration and one deceleration across the entire row.
        double progress = u*u*(3-2*u);
        return fromPitch + (float)((toPitch-fromPitch)*progress);
    }

    /** Interpolate along the same arc with a continuous slope through each contact. */
    private float openingPitch(long sample) {
        if (sample <= start) return fromPitch;
        if (sample >= start + duration) return toPitch;
        int i = 0;
        while (sample > strokeTimes[i + 1]) i++;
        double span = strokeTimes[i + 1] - strokeTimes[i];
        double t = (sample - strokeTimes[i]) / span;
        if (gentleEntry && i == 0) {
            // Leave the raised sight with zero velocity and acceleration. Join
            // the first contact with its original position, velocity and curvature.
            double rest = 1 - t;
            t -= t * rest * rest * rest;
        }
        double left = 1 - t;
        return (float)(left * left * (1 + 2*t) * contactPitches[i] + t*t * (3 - 2*t) * contactPitches[i+1]
                + span * t * left * (left * slope(i) - t * slope(i+1)));
    }

    private double slope(int i) {
        if (i == 0) return 0;
        double a = (double)(contactPitches[i] - contactPitches[i-1]) / (strokeTimes[i] - strokeTimes[i-1]);
        if (i == strokeTimes.length - 1) return a;
        double b = (double)(contactPitches[i+1] - contactPitches[i]) / (strokeTimes[i+1] - strokeTimes[i]);
        return a*b <= 0 ? 0 : 2*a*b/(a+b);
    }

    public float yawSpeed(long sample) { return yaw(pitch(sample))-yaw(pitch(sample-1)); }
}
