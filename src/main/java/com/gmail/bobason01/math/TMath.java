package com.gmail.bobason01.math;

public final class TMath {

    private static final float[] SIN = new float[65536];
    private static final float DEG_TO_INDEX = 65536.0f / 360.0f;

    static {
        for (int i = 0; i < 65536; i++) {
            SIN[i] = (float) Math.sin(i * Math.PI * 2.0D / 65536.0D);
        }
    }

    private TMath() {
    }

    public static double clamp(double value, double min, double max) {
        return Math.min(Math.max(value, min), max);
    }

    public static double lerp(double a, double b, double t) {
        return (1.0D - t) * a + t * b;
    }

    public static double lerp(double a, double b, double aT, double bT) {
        return aT * a + bT * b;
    }

    public static float sinDeg(float degrees) {
        return SIN[(int) (degrees * DEG_TO_INDEX) & 65535];
    }

    public static float cosDeg(float degrees) {
        return SIN[(int) ((degrees + 90.0f) * DEG_TO_INDEX) & 65535];
    }

    public static double fastInvSqrt(double value) {
        double half = 0.5D * value;
        long bits = Double.doubleToRawLongBits(value);
        bits = 6910469410427058090L - (bits >> 1);
        value = Double.longBitsToDouble(bits);
        return value * (1.5D - half * value * value);
    }
}
