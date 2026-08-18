package com.gmail.bobason01.math;

public final class Offset {

    private Offset() {
    }

    public static void relative(double ox, double oy, double oz, double pitch, double yaw, double roll, double[] out) {
        double x = ox;
        double y = oy;
        double z = oz;
        // pitch
        double sin = Math.sin(pitch);
        double cos = Math.cos(pitch);
        double ny = y * cos - z * sin;
        double nz = y * sin + z * cos;
        y = ny;
        z = nz;
        // yaw
        sin = Math.sin(yaw);
        cos = Math.cos(yaw);
        double nx = x * cos - z * sin;
        nz = x * sin + z * cos;
        x = nx;
        z = nz;
        // roll
        sin = Math.sin(roll);
        cos = Math.cos(roll);
        nx = x * cos + y * sin;
        ny = -x * sin + y * cos;
        out[0] = nx;
        out[1] = ny;
        out[2] = nz;
    }

    public static void rotateYaw(float x, float y, float z, float sin, float cos, double[] out) {
        out[0] = x * cos - z * sin;
        out[1] = y;
        out[2] = x * sin + z * cos;
    }
}
