package dev.gooseify.client.module.pvp;

/** Minecraft's field of view change, split into its causes so each can be turned down. */
final class FovMath {
    private static final double SPRINT = 1.3;

    private FovMath() {
    }

    /**
     * @param speed     the movement speed attribute, which sprinting multiplies by 1.3
     * @param walkSpeed the ability it's compared with
     * @param pull      how far a bow is drawn, 0 to 1, already eased
     * @param keep      how much of each change to keep, 0 to 1: sprinting, speed, bow, flying
     */
    static float modifier(boolean flying, boolean sprinting, double speed, float walkSpeed, float pull,
                          float keepSprint, float keepSpeed, float keepBow, float keepFlying) {
        double potion = widening(sprinting ? speed / SPRINT : speed, walkSpeed);
        double sprint = sprinting ? widening(speed, walkSpeed) / potion : 1;
        double fov = part(flying ? 1.1 : 1, keepFlying) * part(potion, keepSpeed) * part(sprint, keepSprint);
        if (walkSpeed == 0 || !Double.isFinite(fov)) fov = 1;
        return (float) (fov * part(1 - pull * 0.15, keepBow));
    }

    private static double widening(double speed, float walkSpeed) {
        return (speed / walkSpeed + 1) / 2;
    }

    private static double part(double change, float keep) {
        return 1 + (change - 1) * keep;
    }
}
