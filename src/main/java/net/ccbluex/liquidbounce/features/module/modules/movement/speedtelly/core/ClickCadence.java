package net.ccbluex.liquidbounce.features.module.modules.movement.speedtelly.core;

import java.util.concurrent.ThreadLocalRandom;

/** Planned contacts are shared by the input dispatcher and the flat-stroke predictor. */
public final class ClickCadence {
    private static final int[] RATES = {36, 38, 39};
    private final double[] contacts = new double[32];
    private int head;
    private double spacing;

    public ClickCadence copy() {
        ClickCadence result = new ClickCadence();
        System.arraycopy(contacts, 0, result.contacts, 0, contacts.length);
        result.head = head;
        result.spacing = spacing;
        return result;
    }

    public void start(long sample) {
        start(sample, 0);
    }

    public void start(long sample, int contactsPerTick) {
        spacing = contactsPerTick == 0 ? 0 : TurnPath.SAMPLES_PER_TICK / (double)contactsPerTick;
        head = 0;
        contacts[0] = sample;
        for (int i = 1; i < contacts.length; i++) contacts[i] = contacts[i-1] + interval();
    }

    private double interval() {
        if (spacing > 0) return spacing;
        return 8000.0 / RATES[ThreadLocalRandom.current().nextInt(RATES.length)];
    }

    public long contact(int index) { return (long) Math.ceil(contacts[(head + index) % contacts.length]); }
    public long nextContact() { return contact(0); }

    /** Keep all planned click intervals when moving the opening stroke later. */
    public void shift(long samples) {
        for (int i = 0; i < contacts.length; i++) contacts[i] += samples;
    }

    public void consume() {
        int tail = (head + contacts.length - 1) % contacts.length;
        contacts[head] = contacts[tail] + interval();
        head = (head + 1) % contacts.length;
    }

    public int contactsThrough(long sample) {
        int count = 0;
        while (nextContact() <= sample) { consume(); count++; }
        return count;
    }
}
