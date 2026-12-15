package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

public final class DoubleSetting {
    private final String name;
    private final double min;
    private final double max;
    private final double step;
    private double value;

    public DoubleSetting(String name, double value, double min, double max, double step) {
        this.name = name;
        this.value = value;
        this.min = min;
        this.max = max;
        this.step = step;
    }

    public String getName() { return name; }
    public double getValue() { return value; }
    public void setValue(double v) { this.value = v; }
    public double getMin() { return min; }
    public double getMax() { return max; }
    public double getStep() { return step; }
}
