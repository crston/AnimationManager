package com.gmail.bobason01.math;

public final class Quat {

    public double x;
    public double y;
    public double z;
    public double w;

    public Quat() {
        this.w = 1.0D;
    }

    public Quat(double x, double y, double z, double w) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.w = w;
    }

    public void set(double x, double y, double z, double w) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.w = w;
    }

    public void set(Quat other) {
        this.x = other.x;
        this.y = other.y;
        this.z = other.z;
        this.w = other.w;
    }

    public static void fromEuler(double x, double y, double z, Quat out) {
        double cX = Math.cos(x * 0.5D);
        double cY = Math.cos(y * -0.5D);
        double cZ = Math.cos(z * 0.5D);
        double sX = Math.sin(x * 0.5D);
        double sY = Math.sin(y * -0.5D);
        double sZ = Math.sin(z * 0.5D);
        out.set(
                sX * cY * cZ + cX * sY * sZ,
                cX * sY * cZ - sX * cY * sZ,
                cX * cY * sZ + sX * sY * cZ,
                cX * cY * cZ - sX * sY * sZ
        );
    }

    public static void mul(Quat a, Quat b, Quat out) {
        double aX = a.x, aY = a.y, aZ = a.z, aW = a.w;
        double bX = b.x, bY = b.y, bZ = b.z, bW = b.w;
        out.set(
                aW * bX + aX * bW + aY * bZ - aZ * bY,
                aW * bY - aX * bZ + aY * bW + aZ * bX,
                aW * bZ + aX * bY - aY * bX + aZ * bW,
                aW * bW - aX * bX - aY * bY - aZ * bZ
        );
    }

    public void toEuler(double[] xyz) {
        double x2 = this.x + this.x;
        double y2 = this.y + this.y;
        double z2 = this.z + this.z;
        double xx = this.x * x2;
        double xy = this.x * y2;
        double xz = this.x * z2;
        double yy = this.y * y2;
        double yz = this.y * z2;
        double zz = this.z * z2;
        double wx = this.w * x2;
        double wy = this.w * y2;
        double wz = this.w * z2;
        double m11 = 1.0D - (yy + zz);
        double m12 = xy - wz;
        double m13 = xz + wy;
        double m22 = 1.0D - (xx + zz);
        double m23 = yz - wx;
        double m32 = yz + wx;
        double m33 = 1.0D - (xx + yy);
        double ey = Math.asin(TMath.clamp(m13, -1.0D, 1.0D));
        double ex;
        double ez;
        if (Math.abs(m13) < 0.9999999D) {
            ex = Math.atan2(-m23, m33);
            ez = Math.atan2(-m12, m11);
        } else {
            ex = Math.atan2(m32, m22);
            ez = 0.0D;
        }
        xyz[0] = ex;
        xyz[1] = -ey;
        xyz[2] = ez;
    }
}
