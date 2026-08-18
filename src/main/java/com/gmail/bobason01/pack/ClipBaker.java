package com.gmail.bobason01.pack;

import com.gmail.bobason01.math.Offset;
import com.gmail.bobason01.math.Quat;
import com.gmail.bobason01.math.TMath;
import com.gmail.bobason01.runtime.LimbType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class ClipBaker {

    enum Interp {
        LINEAR,
        SMOOTH,
        STEP
    }

    static final class Channel {
        final TreeMap<Double, Frame> frames = new TreeMap<>();
    }

    static final class Frame {
        final double x, y, z;
        final Interp interp;

        Frame(double x, double y, double z, Interp interp) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.interp = interp;
        }
    }

    static final class RawClip {
        String name;
        double length;
        BakedClip.LoopMode loop = BakedClip.LoopMode.ONCE;
        final Map<String, BoneTracks> tracks = new java.util.HashMap<>();
    }

    static final class BoneTracks {
        final Channel pos = new Channel();
        final Channel rot = new Channel();
        final Channel scale = new Channel();
    }

    private static final double[] TMP_A = new double[3];
    private static final double[] TMP_B = new double[3];
    private static final double[] TMP_REL = new double[3];
    private static final double[] TMP_EULER = new double[3];
    private static final Quat Q_BONE = new Quat();
    private static final Quat Q_FRAME = new Quat();
    private static final Quat Q_PARENT = new Quat();
    private static final Quat Q_OUT = new Quat();

    private ClipBaker() {
    }

    static BakedClip bake(List<BoneDef> roots, RawClip raw, int fps) {
        raw.length = Math.max(raw.length, maxKeyframe(raw));
        if (raw.length <= 0.0D) {
            raw.length = 1.0D;
        }
        List<BoneDef> all = flatten(roots);
        int ticks = Math.max(1, (int) Math.ceil(raw.length * fps));
        int boneCount = all.size();
        String[] names = new String[boneCount];
        LimbType[] limbs = new LimbType[boneCount];
        float[][] pos = new float[boneCount][];
        float[][] rot = new float[boneCount][];
        float[][] scale = new float[boneCount][];
        java.util.IdentityHashMap<BoneDef, Integer> index = new java.util.IdentityHashMap<>();
        int len = ticks * 3;
        for (int b = 0; b < boneCount; b++) {
            BoneDef bone = all.get(b);
            index.put(bone, b);
            names[b] = bone.name;
            limbs[b] = bone.limb;
            pos[b] = new float[len];
            rot[b] = new float[len];
            scale[b] = new float[len];
            for (int i = 0; i < ticks; i++) {
                scale[b][i * 3] = 1f;
                scale[b][i * 3 + 1] = 1f;
                scale[b][i * 3 + 2] = 1f;
            }
        }
        Pose[] poses = new Pose[boneCount];
        for (int t = 0; t < ticks; t++) {
            double time = Math.min(raw.length, t / (double) fps);
            for (BoneDef root : roots) {
                sampleBone(root, raw, time, 0, 0, 0, 0, 0, 0, true, index, poses);
            }
            for (int b = 0; b < boneCount; b++) {
                Pose pose = poses[b];
                if (pose == null) {
                    continue;
                }
                int i = t * 3;
                pos[b][i] = (float) pose.x;
                pos[b][i + 1] = (float) pose.y;
                pos[b][i + 2] = (float) pose.z;
                rot[b][i] = (float) pose.rx;
                rot[b][i + 1] = (float) pose.ry;
                rot[b][i + 2] = (float) pose.rz;
                scale[b][i] = (float) pose.sx;
                scale[b][i + 1] = (float) pose.sy;
                scale[b][i + 2] = (float) pose.sz;
            }
        }
        return BakedClip.pack(raw.name, raw.loop, ticks, names, limbs, pos, rot, scale);
    }

    private static double maxKeyframe(RawClip raw) {
        double max = 0.0D;
        for (BoneTracks tracks : raw.tracks.values()) {
            if (!tracks.pos.frames.isEmpty()) {
                max = Math.max(max, tracks.pos.frames.lastKey());
            }
            if (!tracks.rot.frames.isEmpty()) {
                max = Math.max(max, tracks.rot.frames.lastKey());
            }
            if (!tracks.scale.frames.isEmpty()) {
                max = Math.max(max, tracks.scale.frames.lastKey());
            }
        }
        return max;
    }

    private static BoneTracks tracksOf(RawClip raw, String name) {
        BoneTracks direct = raw.tracks.get(name);
        if (direct != null) {
            return direct;
        }
        for (var e : raw.tracks.entrySet()) {
            if (e.getKey().equalsIgnoreCase(name)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static void sampleBone(
            BoneDef bone,
            RawClip raw,
            double time,
            double pX, double pY, double pZ,
            double pRx, double pRy, double pRz,
            boolean root,
            java.util.IdentityHashMap<BoneDef, Integer> index,
            Pose[] out
    ) {
        BoneTracks tracks = tracksOf(raw, bone.name);
        sample(tracks == null ? null : tracks.pos, time, 0, 0, 0, TMP_A);
        sample(tracks == null ? null : tracks.rot, time, 0, 0, 0, TMP_B);
        double fSx = 1, fSy = 1, fSz = 1;
        if (tracks != null && !tracks.scale.frames.isEmpty()) {
            sample(tracks.scale, time, 1, 1, 1, TMP_EULER);
            fSx = TMP_EULER[0];
            fSy = TMP_EULER[1];
            fSz = TMP_EULER[2];
        }

        double fx = TMP_A[0] + bone.originX;
        double fy = TMP_A[1] + bone.originY;
        double fz = TMP_A[2] + bone.originZ;
        Offset.relative(fx, fy, fz, pRx, pRy, pRz, TMP_REL);
        fx = TMP_REL[0];
        fy = TMP_REL[1];
        fz = TMP_REL[2];

        Quat.fromEuler(bone.rotX, bone.rotY, bone.rotZ, Q_BONE);
        Quat.fromEuler(TMP_B[0], TMP_B[1], TMP_B[2], Q_FRAME);
        Quat.mul(Q_BONE, Q_FRAME, Q_OUT);
        Q_OUT.toEuler(TMP_EULER);
        double fRx = TMP_EULER[0];
        double fRy = TMP_EULER[1];
        double fRz = TMP_EULER[2];

        if (root) {
            fx += LimbType.BASE_X;
            fy += LimbType.BASE_Y;
            fz += LimbType.BASE_Z;
        }

        double wx = pX + fx;
        double wy = pY + fy;
        double wz = pZ + fz;

        Quat.fromEuler(pRx, pRy, pRz, Q_PARENT);
        Quat.fromEuler(fRx, fRy, fRz, Q_FRAME);
        Quat.mul(Q_FRAME, Q_PARENT, Q_OUT);
        Q_OUT.toEuler(TMP_EULER);
        double wRx = TMP_EULER[0];
        double wRy = TMP_EULER[1];
        double wRz = TMP_EULER[2];

        Integer boneIndex = index.get(bone);
        if (boneIndex != null) {
            Pose pose = out[boneIndex];
            if (pose == null) {
                pose = new Pose();
                out[boneIndex] = pose;
            }
            pose.x = wx;
            pose.y = wy;
            pose.z = wz;
            pose.rx = wRx;
            pose.ry = wRy;
            pose.rz = wRz;
            pose.sx = fSx;
            pose.sy = fSy;
            pose.sz = fSz;
        }

        for (BoneDef child : bone.children) {
            sampleBone(child, raw, time, wx, wy, wz, wRx, wRy, wRz, false, index, out);
        }
    }

    private static void sample(Channel channel, double time, double dx, double dy, double dz, double[] out) {
        if (channel == null || channel.frames.isEmpty()) {
            out[0] = dx;
            out[1] = dy;
            out[2] = dz;
            return;
        }
        Map.Entry<Double, Frame> exact = channel.frames.floorEntry(time);
        if (exact != null && exact.getKey() == time) {
            Frame f = exact.getValue();
            out[0] = f.x;
            out[1] = f.y;
            out[2] = f.z;
            return;
        }
        Double high = channel.frames.higherKey(time);
        Double low = channel.frames.lowerKey(time);
        if (high == null) {
            high = channel.frames.lastKey();
        }
        if (low == null) {
            low = channel.frames.firstKey();
        }
        if (high.equals(low)) {
            Frame f = channel.frames.get(low);
            out[0] = f.x;
            out[1] = f.y;
            out[2] = f.z;
            return;
        }
        double t = (time - low) / (high - low);
        Frame last = channel.frames.get(low);
        Frame next = channel.frames.get(high);
        Interp type = last.interp == Interp.STEP ? Interp.STEP
                : (last.interp == Interp.SMOOTH || next.interp == Interp.SMOOTH ? Interp.SMOOTH : Interp.LINEAR);
        if (type == Interp.STEP) {
            out[0] = last.x;
            out[1] = last.y;
            out[2] = last.z;
            return;
        }
        if (type == Interp.SMOOTH) {
            Double n2 = channel.frames.higherKey(high);
            Double p2 = channel.frames.lowerKey(low);
            if (n2 == null) {
                n2 = high;
            }
            if (p2 == null) {
                p2 = low;
            }
            Frame a = channel.frames.get(p2);
            Frame d = channel.frames.get(n2);
            catmull(a, last, next, d, t, out);
            return;
        }
        out[0] = TMath.lerp(last.x, next.x, t);
        out[1] = TMath.lerp(last.y, next.y, t);
        out[2] = TMath.lerp(last.z, next.z, t);
    }

    private static void catmull(Frame a, Frame b, Frame c, Frame d, double t, double[] out) {
        double t0 = 0, t1 = 1, t2 = 2, t3 = 3;
        t = (t2 - t1) * t + t1;
        double a1x = TMath.lerp(a.x, b.x, (t1 - t) / (t1 - t0), (t - t0) / (t1 - t0));
        double a1y = TMath.lerp(a.y, b.y, (t1 - t) / (t1 - t0), (t - t0) / (t1 - t0));
        double a1z = TMath.lerp(a.z, b.z, (t1 - t) / (t1 - t0), (t - t0) / (t1 - t0));
        double a2x = TMath.lerp(b.x, c.x, (t2 - t) / (t2 - t1), (t - t1) / (t2 - t1));
        double a2y = TMath.lerp(b.y, c.y, (t2 - t) / (t2 - t1), (t - t1) / (t2 - t1));
        double a2z = TMath.lerp(b.z, c.z, (t2 - t) / (t2 - t1), (t - t1) / (t2 - t1));
        double a3x = TMath.lerp(c.x, d.x, (t3 - t) / (t3 - t2), (t - t2) / (t3 - t2));
        double a3y = TMath.lerp(c.y, d.y, (t3 - t) / (t3 - t2), (t - t2) / (t3 - t2));
        double a3z = TMath.lerp(c.z, d.z, (t3 - t) / (t3 - t2), (t - t2) / (t3 - t2));
        double b1x = TMath.lerp(a1x, a2x, (t2 - t) / (t2 - t0), (t - t0) / (t2 - t0));
        double b1y = TMath.lerp(a1y, a2y, (t2 - t) / (t2 - t0), (t - t0) / (t2 - t0));
        double b1z = TMath.lerp(a1z, a2z, (t2 - t) / (t2 - t0), (t - t0) / (t2 - t0));
        double b2x = TMath.lerp(a2x, a3x, (t3 - t) / (t3 - t1), (t - t1) / (t3 - t1));
        double b2y = TMath.lerp(a2y, a3y, (t3 - t) / (t3 - t1), (t - t1) / (t3 - t1));
        double b2z = TMath.lerp(a2z, a3z, (t3 - t) / (t3 - t1), (t - t1) / (t3 - t1));
        out[0] = TMath.lerp(b1x, b2x, (t2 - t) / (t2 - t1), (t - t1) / (t2 - t1));
        out[1] = TMath.lerp(b1y, b2y, (t2 - t) / (t2 - t1), (t - t1) / (t2 - t1));
        out[2] = TMath.lerp(b1z, b2z, (t2 - t) / (t2 - t1), (t - t1) / (t2 - t1));
    }

    static Interp interp(String raw) {
        if (raw == null) {
            return Interp.LINEAR;
        }
        return switch (raw.toLowerCase()) {
            case "catmullrom", "smooth", "bezier" -> Interp.SMOOTH;
            case "step" -> Interp.STEP;
            default -> Interp.LINEAR;
        };
    }

    private static final class Pose {
        double x, y, z, rx, ry, rz, sx = 1, sy = 1, sz = 1;
    }

    static List<BoneDef> flatten(List<BoneDef> roots) {
        List<BoneDef> all = new ArrayList<>();
        for (BoneDef root : roots) {
            walk(root, all);
        }
        return all;
    }

    private static void walk(BoneDef bone, List<BoneDef> all) {
        all.add(bone);
        for (BoneDef child : bone.children) {
            walk(child, all);
        }
    }
}
