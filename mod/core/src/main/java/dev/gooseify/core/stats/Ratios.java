package dev.gooseify.core.stats;

final class Ratios {
    private Ratios() {}

    static double of(int over, int under) {
        return under != 0 ? (double) over / under : over;
    }
}
