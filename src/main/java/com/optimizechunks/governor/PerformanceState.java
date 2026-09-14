package com.optimizechunks.governor;

public enum PerformanceState {
    NORMAL,
    PRESSURE,
    CRITICAL,
    EMERGENCY;

    public boolean isMoreSevereThan(PerformanceState other) {
        return this.ordinal() > other.ordinal();
    }
}
