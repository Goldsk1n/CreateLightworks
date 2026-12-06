package com.goldskinmc.lightworks.beam;

/**
 * Turning a Pan-Tilt Head toward a point it follows: the pan and tilt that point a light at it, in the mount frame
 * {@link Aim} uses, and steps toward them no larger than the head may turn in a tick.
 */
public final class Follow {
    private Follow() {
    }

    /**
     * {yaw, elevation} in degrees that point along {@code (dx, dy, dz)} from a mount facing {@code (fx, fy, fz)}. Yaw in
     * (-180, 180]; elevation 0 (along the mount) to 90 (straight out of it). A point behind the mount's plane, which
     * the head cannot reach, gives elevation 0 toward it. Null for a zero direction.
     */
    public static double[] angles(int fx, int fy, int fz, double dx, double dy, double dz) {
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-9) {
            return null;
        }
        dx /= length;
        dy /= length;
        dz /= length;
        double along = dx * fx + dy * fy + dz * fz;
        double[] r = Aim.reference(fy);
        double[] s = Aim.side(fx, fy, fz);
        double onR = dx * r[0] + dy * r[1] + dz * r[2];
        double onS = dx * s[0] + dy * s[1] + dz * s[2];
        double elevation = Math.toDegrees(Math.asin(Math.max(0, Math.min(1, along))));
        double yaw = Math.abs(onR) < 1e-9 && Math.abs(onS) < 1e-9 ? 0 : Math.toDegrees(Math.atan2(onS, onR));
        return new double[] {yaw, elevation};
    }

    /** Signed degrees to turn from {@code yaw} to {@code target} the short way round, no more than {@code maxStep}. */
    public static double panStep(double yaw, double target, double maxStep) {
        double delta = wrap(target - yaw);
        return Math.max(-maxStep, Math.min(maxStep, delta));
    }

    /** {@code tilt} moved toward {@code target} by no more than {@code maxStep}. */
    public static double tiltStep(double tilt, double target, double maxStep) {
        return tilt + Math.max(-maxStep, Math.min(maxStep, target - tilt));
    }

    /** {@code degrees} wrapped into [-180, 180). */
    public static double wrap(double degrees) {
        double d = degrees % 360;
        if (d >= 180) {
            d -= 360;
        } else if (d < -180) {
            d += 360;
        }
        return d;
    }
}
