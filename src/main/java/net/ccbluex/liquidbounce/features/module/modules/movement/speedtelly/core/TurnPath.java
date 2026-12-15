package net.ccbluex.liquidbounce.features.module.modules.movement.speedtelly.core;

/** Integrated angular speed, indexed in 125-microsecond samples at the normal game tick rate. */
public final class TurnPath {
    public static final int SAMPLES_PER_TICK = 400;
    private long start;
    private int length;
    private double peakTime = 0.65, entrySpeed, pitchBow;
    private float yaw, pitch, yawDistance, pitchDistance;
    private boolean openingReturn;
    private double pitchCrestTime;
    private float pitchCrest;
    private int openingLead;
    private boolean evenSpeed, sweepSpeed;
    private double rampFraction;
    private double forwardBias;
    // 127 packed steps are still directional; 128 is an ambiguous half-turn.
    public static final float MAX_SAMPLED_SWEEP = 178f;
    private double entryYawRate, entryPitchRate, tangentLength;
    // Normalized angular travel at eighths of several visible turns in the reference rush.
    // The camera accelerates later on the way out than on the way back to the bridge.
    private static final double[][] TO_FORWARD = {
        {0,.008,.048,.150,.335,.559,.831,.974,1},
        {0,.016,.059,.173,.351,.573,.805,.935,1},
        {0,.042,.126,.281,.473,.695,.910,.994,1}
    };
    private static final double[][] TO_BLOCKS = {
        {0,.006,.079,.232,.514,.729,.921,.989,1},
        {0,.027,.128,.255,.523,.772,.933,.993,1},
        {0,.040,.149,.389,.617,.823,.960,.998,1}
    };
    private final double[] controls = new double[13];
    private final double[] work = new double[13];
    private boolean sampledStroke, reboundStroke;
    private double jumpFraction, sourceSlope, carriedYawRate, timeBias;
    private double placementCruise, placementRamp;
    private double accelerationSpan, brakingSpan, reversalSpan, sourceAcceleration;

    public void begin(long sample, int duration, float fromYaw, float fromPitch, float toYaw, float toPitch) {
        begin(sample, duration, fromYaw, fromPitch, toYaw, toPitch, 0, 0.65, 0);
    }

    public void begin(long sample, int duration, float fromYaw, float fromPitch, float toYaw, float toPitch,
                      double incomingYawSpeed, double peakTime, double pitchBow) {
        rhythm = 0;
        openingPitchArc = 0;
        openingReturn = false;
        pitchCrestTime = 0;
        openingLead = 0;
        sampledStroke = reboundStroke = evenSpeed = sweepSpeed = false;
        carriedYawRate = 0;
        reversalSpan = 0;
        timeBias = 0;
        placementCruise = 0;
        forwardBias = 0;
        this.peakTime = peakTime;
        this.pitchBow = pitchBow;
        double rate = Math.max(0, incomingYawSpeed * duration / Math.max(1, Math.abs(toYaw - fromYaw)));
        double area = peakTime / 2 + 0.05 + (0.83 - peakTime) * 0.25 + 0.01125;
        entrySpeed = Math.min(0.3, rate * area / Math.max(0.1, 1 - rate * peakTime / 2));
        start = sample;
        length = Math.max(1, duration);
        yaw = fromYaw;
        pitch = fromPitch;
        yawDistance = toYaw - fromYaw;
        pitchDistance = toPitch - fromPitch;
    }

    /** Round the opener's downward stroke into the return while preserving both angular velocities. */
    public void beginOpeningReturn(long sample, int duration, float fromYaw, float fromPitch,
                                   float toYaw, float toPitch, FlatLine line) {
        beginOpeningReturn(sample, duration, fromYaw, fromPitch, toYaw, toPitch, line, sample);
    }

    public void beginOpeningReturn(long sample, int duration, float fromYaw, float fromPitch,
                                   float toYaw, float toPitch, FlatLine line, long lastStrokeSample) {
        beginOpeningReturn(sample, duration, fromYaw, fromPitch, toYaw, toPitch, line, lastStrokeSample, 0);
    }

    public void beginOpeningReturn(long sample, int duration, float fromYaw, float fromPitch,
                                   float toYaw, float toPitch, FlatLine line, long lastStrokeSample, double peak) {
        begin(sample, duration, fromYaw, fromPitch, toYaw, toPitch);
        if (peak > 0) useSweepSpeed(peak);
        openingReturn = true;
        entryYawRate = line.yawSpeed(lastStrokeSample);
        entryPitchRate = line.pitch(lastStrokeSample) - line.pitch(lastStrokeSample - 1);
        tangentLength = length * 0.65;
        if (entryPitchRate > 0) {
            // Leave room to round the corner before Minecraft's straight-down pitch limit.
            tangentLength = Math.min(tangentLength, (90.0 - fromPitch) / entryPitchRate);
        }
        if (length > 2) {
            // Very short sweeps can visibly accelerate within a single sample. Carry the
            // incoming finite difference across that first sample, then ease to the same deadline.
            double progress = openingProgress(start + 1);
            double tail = tangentWeight(start + 1) - 1;
            if (Math.abs(yawDistance * progress + entryYawRate * tail) > 0.001
                    || Math.abs(pitchDistance * progress + entryPitchRate * tail) > 0.001) {
                openingLead = 1;
                tangentLength = Math.max(0, tangentLength - 1);
            }
        }
    }

    private double openingProgress(long sample) {
        double t = Math.max(0, Math.min(1, (sample - start - openingLead) / (double)(length - openingLead)));
        t = strokeTime(t);
        return sweepSpeed ? sweepProgress(t) : t*t*t*(10 + t*(6*t - 15));
    }

    private double tangentWeight(long sample) {
        if (sample <= start) return 0;
        double elapsed = sample - start - openingLead;
        double lead = openingLead == 0 ? 0 : 1 - openingProgress(sample);
        if (elapsed <= 0 || elapsed >= tangentLength) return lead;
        double t = elapsed / tangentLength, left = 1 - t;
        return lead + elapsed * left*left*left * (1 + 3*t);
    }

    public float yawAt(long sample) {
        if (!openingReturn) {
            long yawSample = sample;
            if (pitchCrestTime > 0 && sample > start && sample < start + length) {
                // Keep the first steering step. Bring the row into view before
                // pitch drops, then meet the original pose and speed at contact.
                double t = (sample - start) / (double)length;
                double u = Math.max(0, (3*t - 1) / 2);
                double bend = u*(1-u);
                yawSample += Math.round(2.58 * length * bend*bend);
            }
            double progress = progress(yawSample);
            float value = yaw(progress);
            if (carriedYawRate == 0 || sample <= start) return value;
            double elapsed = sample - start;
            if (reversalSpan > 0) {
                // Brake the outgoing sweep once. The inward stroke picks up the
                // resulting heading and arrives at the original block face.
                double u = Math.min(1, elapsed / reversalSpan);
                double offset = carriedYawRate * reversalSpan * (u - u*u*u * (1 - .5*u));
                return value + (float)(offset * (1 - progress));
            }
            double t = Math.min(1, elapsed / (SAMPLES_PER_TICK * .4));
            double left = 1 - t;
            return value + (float)(carriedYawRate * elapsed * left*left*left * (1 + 3*t));
        }
        return yaw(openingProgress(sample)) + (float)(entryYawRate * tangentWeight(sample));
    }

    /** Sight above a repeated opening flat, keeping a continuous pitch velocity through the sight. */
    public void passThroughPitch(double fraction, float sight) {
        pitchCrestTime = fraction;
        pitchCrest = sight;
    }

    public float pitchAt(long sample) {
        if (pitchCrestTime > 0) {
            double t = Math.max(0, Math.min(1, (sample - start) / (double)length));
            double front = pitchCrest - pitch, back = pitch + pitchDistance - pitchCrest;
            double a = front / pitchCrestTime, b = back / (1 - pitchCrestTime);
            double tangent = a*b > 0 ? 2*a*b / (a+b) : 0;
            if (t <= pitchCrestTime)
                return pitch + (float)smoothSegment(t / pitchCrestTime, front, 0, tangent * pitchCrestTime);
            return pitchCrest + (float)smoothSegment((t - pitchCrestTime) / (1 - pitchCrestTime),
                    back, tangent * (1 - pitchCrestTime), 0);
        }
        if (!openingReturn) return pitch(progress(sample));
        double t = Math.max(0, Math.min(1, (sample - start) / (double)length));
        double arch = 4 * t * (1 - t);
        return pitch(openingProgress(sample)) + (float)(entryPitchRate * tangentWeight(sample) + openingPitchArc * arch * arch);
    }

    private double rhythm;

    public void setRhythm(double amount) {
        rhythm = Math.max(-.10, Math.min(.10, amount));
    }

    // Preserve the first two derivatives at contact. Split at the rebound impulse
    // so the heading at the jump is also independent of this timing adjustment.
    private double strokeTime(double t) {
        if (rhythm == 0 || t <= 0 || t >= 1) return t;
        double u = reboundStroke ? (t < .5 ? 2 * t : 2 * t - 1) : t;
        double arc = 4 * u * (1 - u);
        return t + rhythm * arc * arc * arc * (reboundStroke ? .5 : 1);
    }

    private double openingPitchArc;
    public void setOpeningPitchArc(double degrees) { openingPitchArc = degrees; }

    public void clear() { length = 0; }
    public void useEvenSpeed() { useEvenSpeed(0.22); }
    public void useEvenSpeed(double rampFraction) {
        sweepSpeed = false;
        this.rampFraction = rampFraction;
        evenSpeed = true;
    }
    /** Integrate a single rise and fall in angular velocity, with the peak at this fraction of the turn. */
    public void useSweepSpeed(double peak) {
        peakTime = Math.max(.1, Math.min(.9, peak));
        sweepSpeed = true;
        evenSpeed = false;
    }

    /** Keep a short Center sweep moving at a comparable speed through its middle. */
    public void usePlacementStroke(double mix, boolean centered) {
        useReferenceStroke(true, mix);
        if (centered) {
            // A shorter sweep has less distance to cover in the same three ticks.
            // A rounder ramp uses that time at the ends, preserving the contact and the heading.
            double shortfall = Math.max(0, 1 - Math.abs(yawDistance) / 176.0);
            placementRamp += Math.min(.13, shortfall * (1 - placementRamp));
        }
    }

    /** Blend two observed sweeps once, then interpolate monotonically at render time. */
    public void useReferenceStroke(boolean toBlocks, double mix) {
        useReferenceStroke(toBlocks, mix, true);
    }

    public void useReferenceStroke(boolean toBlocks, double mix, boolean evenEntry) {
        double[][] family = toBlocks ? TO_BLOCKS : TO_FORWARD;
        mix = Math.max(0, Math.min(2, mix));
        // A three-tick turn needs appreciable travel on both outer samples.
        // Keep the sampled sweep's variation and round both ends of the cruise.
        placementCruise = toBlocks ? (evenEntry ? .80 : .68) : 0;
        placementRamp = .075 + .015 * mix;
        int first = Math.min(1, (int)mix);
        for (int i = 0; i < family[first].length; i++) {
            double position = family[first][i] + (mix - first) * (family[first + 1][i] - family[first][i]);
            if (toBlocks && evenEntry) {
                position = .55 * position + .45 * i / (family[first].length - 1);
            }
            controls[i + 2] = position;
        }
        // Repeated endpoints give this single Bézier zero velocity and acceleration
        // at rest. Ordered control points preserve the measured sweep direction.
        controls[0] = controls[1] = 0;
        controls[11] = controls[12] = 1;
        sampledStroke = true;
    }

    public void carryYawRate(double degreesPerSample) { carriedYawRate = degreesPerSample; }
    public void roundReversal(double rate, double remainingYaw) {
        if (rate * remainingYaw <= 0 || rate * yawDistance >= 0) return;
        carriedYawRate = rate;
        reversalSpan = Math.min(SAMPLES_PER_TICK, 2 * remainingYaw / rate);
    }
    public void setTimeBias(double bias) { timeBias = bias; }

    /** Continue an existing turn in the same direction, preserving its starting angular speed. */
    public void continueReferenceStroke(double degreesPerSample) {
        continueReferenceStroke(degreesPerSample, 0);
    }

    public void continueReferenceStroke(double degreesPerSample, double degreesPerSampleSquared) {
        if (!sampledStroke || yawDistance == 0) return;
        int degree = controls.length - 1;
        double tangent = Math.max(0, Math.min(1, degreesPerSample * length / yawDistance));
        double acceleration = Math.max(0, Math.min(2, degreesPerSampleSquared * length * length / yawDistance));
        controls[1] = tangent / degree;
        double step = controls[1] + acceleration / (degree * (degree - 1));
        controls[2] = controls[1] + step;
        // Preserve the arriving speed until the rising reference curve overtakes it.
        for (int i = 3; i < controls.length; i++) {
            controls[i] = Math.max(controls[i], controls[i-1] + (i <= degree / 2 ? step : 0));
        }
    }
    /** A grounded sprint rebound needs a forward component at the next physics sample. */
    public void useReboundStroke(double atJump) {
        useReboundStroke(atJump, 0);
    }

    public void useReboundStroke(double atJump, double incomingRate) {
        useReboundStroke(atJump, incomingRate, 1);
    }

    public void useReboundStroke(double atJump, double incomingRate, double strokeMix) {
        useReboundStroke(atJump, incomingRate, 0, strokeMix);
    }

    public void useReboundStroke(double atJump, double incomingRate, double incomingAcceleration, double strokeMix) {
        useReboundStroke(atJump, incomingRate, incomingAcceleration, strokeMix, false);
    }

    public void useReboundStroke(double atJump, double incomingRate, double incomingAcceleration, double strokeMix, boolean flowing) {
        jumpFraction = atJump;
        sourceSlope = Math.min((flowing ? 1 : .5) * atJump, Math.max(0, incomingRate * .5));
        // The impulse is halfway through this path. Convert the derivatives
        // to that half's local time and keep the ramp monotone.
        sourceAcceleration = Math.min(atJump, Math.max(0, incomingAcceleration * .25));
        accelerationSpan = .30 + .065 * strokeMix;
        brakingSpan = .22 - .030 * strokeMix;
        if (flowing) {
            // Carry the last placement's angular velocity into the turn, then
            // brake over a longer part of the approach to the jump heading.
            accelerationSpan *= .55;
            brakingSpan *= 1.35;
        }
        reboundStroke = true;
    }

    // Integral of a smooth velocity ramp, followed by a cruise and a smooth brake.
    // The area fixes the heading at the sprint impulse regardless of the stroke timing.
    private double beforeImpulse(double t, double endSpeed) {
        // Integrate the initial acceleration as well as the incoming speed,
        // then subtract its area so the takeoff heading is still exact.
        double curvatureArea = sourceAcceleration * accelerationSpan * accelerationSpan / 12;
        double peak = (jumpFraction - curvatureArea - .5 * (accelerationSpan * sourceSlope + brakingSpan * endSpeed))
                / (1 - .5 * (accelerationSpan + brakingSpan));
        if (t < accelerationSpan) {
            double u = t / accelerationSpan;
            return sourceSlope * t + (peak - sourceSlope) * accelerationSpan * u*u*u * (1 - .5*u)
                    + curvatureArea * u*u * (6 - 8*u + 3*u*u);
        }
        if (t > 1 - brakingSpan) {
            double u = (1 - t) / brakingSpan;
            return jumpFraction - endSpeed * (1 - t) - (peak - endSpeed) * brakingSpan * u*u*u * (1 - .5*u);
        }
        return peak * t - .5 * accelerationSpan * (peak - sourceSlope) + curvatureArea;
    }

    private static double smoothSegment(double t, double distance, double v0, double v1) {
        double u = 1 - t;
        return distance*t*t*t*(10 + t*(6*t - 15))
                + v0*t*u*u*u*(1+3*t) - v1*u*t*t*t*(1+3*u);
    }

    private double strokePosition(double t) {
        if (t <= 0 || t >= 1) return t;
        System.arraycopy(controls, 0, work, 0, controls.length);
        for (int n = work.length - 1; n > 0; n--)
            for (int i = 0; i < n; i++) work[i] += (work[i+1] - work[i]) * t;
        return work[0];
    }

    private double sweepProgress(double t) {
        if (t <= 0 || t >= 1) return t;
        if (t <= peakTime) return t - peakTime / Math.PI * Math.sin(Math.PI * t / peakTime);
        double tail = 1 - peakTime;
        return t + tail / Math.PI * Math.sin(Math.PI * (t - peakTime) / tail);
    }

    public void carryForwardIntoEntry() {
        forwardBias = .85;
    }
    public boolean active() { return length != 0; }
    public boolean finished(long sample) { return sample >= start + length; }

    /** Limit an already unwrapped signed sweep so a spectator can infer its direction from the endpoints. */
    public static float boundedHeading(float from, float to) {
        return from + Math.max(-MAX_SAMPLED_SWEEP, Math.min(MAX_SAMPLED_SWEEP, to - from));
    }
    public float yaw(double progress) { return yaw + (float) (yawDistance * progress); }

    /** Round the end of the opening turn into the existing downward stroke. */
    public float openingCornerPitch(long sample, float base, double radius, double entryRate) {
        if (radius <= 0 || Math.abs(yawDistance) < 5 * radius || sample < start || sample >= start + length) return base;
        if (entryRate <= 0) return base;
        // Blend by elapsed time. Using the last few degrees of yaw compressed this
        // bend into one frame on a fast turn. The correction starts at rest and
        // arrives at the raised sight with the downward stroke's angular velocity.
        double span = Math.min(Math.min(1.6 * SAMPLES_PER_TICK, .45 * length), 8 * radius / entryRate);
        double remaining = start + length - sample;
        if (remaining >= span) return base;
        double t = 1 - remaining / span;
        return (float)(base - entryRate * remaining * t*t*t);
    }
    public float pitch(double progress) { return pitch + (float) (pitchDistance * (progress + pitchBow * progress * (1 - progress))); }

    public double progress(long sample) {
        double t = Math.max(0, Math.min(1, (sample - start) / (double) length));
        t = strokeTime(t);
        if (reboundStroke) {
            double tail = 1 - jumpFraction, atImpulse = 2.1 * tail;
            return t <= .5 ? beforeImpulse(2*t, atImpulse)
                    : jumpFraction + smoothSegment(2*t - 1, tail, atImpulse, 0);
        }
        if (sampledStroke) {
            t -= timeBias * t * (1 - t);
            double reference = strokePosition(t);
            return placementCruise == 0 ? reference
                    : reference + placementCruise * (rampedTravel(t, placementRamp) - reference);
        }
        if (sweepSpeed) return sweepProgress(t);
        if (evenSpeed) {
            t -= forwardBias * t * (1 - t);
            return rampedTravel(t, rampFraction);
        }
        // Integral of a piecewise-linear speed envelope. Peak to quarter speed takes 8% of the sweep.
        final double peak = peakTime, brakeEnd = peak + 0.08, finalBrake = 0.91;
        final double rampArea = (1 + entrySpeed) * peak / 2, brakeArea = (brakeEnd - peak) * 0.625;
        final double coastArea = (finalBrake - brakeEnd) * 0.25;
        final double total = rampArea + brakeArea + coastArea + (1 - finalBrake) * 0.125;
        if (t <= peak) return (entrySpeed * t + (1 - entrySpeed) * t * t / (2 * peak)) / total;
        if (t <= brakeEnd) {
            double dt = t - peak;
            return (rampArea + dt - 0.375 * dt * dt / (brakeEnd - peak)) / total;
        }
        if (t <= finalBrake) return (rampArea + brakeArea + 0.25 * (t - brakeEnd)) / total;
        double left = 1 - t;
        return 1 - 0.125 * left * left / ((1 - finalBrake) * total);
    }

    private static double rampedTravel(double t, double ramp) {
        double area = 1 - ramp;
        double edge = Math.min(t, 1 - t);
        if (edge < ramp) {
            double distance = (edge - ramp / Math.PI * Math.sin(Math.PI * edge / ramp)) / (2 * area);
            return t < .5 ? distance : 1 - distance;
        }
        return (t - ramp / 2) / area;
    }
}
