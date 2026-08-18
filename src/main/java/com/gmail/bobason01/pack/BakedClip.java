package com.gmail.bobason01.pack;

import com.gmail.bobason01.runtime.LimbType;

/**
 * Pre-sampled pose relative to the model origin (yaw and world position applied at tick time).
 * Frame-major layout: {@code (frame * boneCount + bone) * 3 + (x|y|z)}.
 * Player-rig clips keep only named limbs after bake.
 */
public final class BakedClip {

    public enum LoopMode {
        ONCE,
        HOLD,
        LOOP
    }

    public final String name;
    public final LoopMode loop;
    public final int ticks;
    public final int boneCount;
    public final String[] boneNames;
    public final LimbType[] limbOf;
    public final float[] pos;
    public final float[] rot;
    public final float[] scale;
    public final boolean[] hidden;

    public BakedClip(String name, LoopMode loop, int ticks, int boneCount) {
        this.name = name;
        this.loop = loop;
        this.ticks = Math.max(1, ticks);
        this.boneCount = boneCount;
        this.boneNames = new String[boneCount];
        this.limbOf = new LimbType[boneCount];
        int poseLen = boneCount * this.ticks * 3;
        this.pos = new float[poseLen];
        this.rot = new float[poseLen];
        this.scale = new float[poseLen];
        this.hidden = new boolean[boneCount * this.ticks];
    }

    static BakedClip pack(
            String name,
            LoopMode loop,
            int ticks,
            String[] srcNames,
            LimbType[] srcLimbs,
            float[][] srcPos,
            float[][] srcRot,
            float[][] srcScale
    ) {
        int srcCount = srcNames.length;
        boolean playerRig = false;
        int dstCount = 0;
        for (int i = 0; i < srcCount; i++) {
            if (srcLimbs[i] != null) {
                playerRig = true;
                dstCount++;
            }
        }
        if (!playerRig) {
            dstCount = srcCount;
        }
        int[] map = new int[dstCount];
        if (playerRig) {
            int n = 0;
            for (int i = 0; i < srcCount; i++) {
                if (srcLimbs[i] != null) {
                    map[n++] = i;
                }
            }
        } else {
            for (int i = 0; i < srcCount; i++) {
                map[i] = i;
            }
        }
        BakedClip clip = new BakedClip(name, loop, ticks, dstCount);
        int packedTicks = clip.ticks;
        for (int b = 0; b < dstCount; b++) {
            int src = map[b];
            clip.boneNames[b] = srcNames[src];
            clip.limbOf[b] = srcLimbs[src];
            float[] p = srcPos[src];
            float[] r = srcRot[src];
            float[] s = srcScale[src];
            for (int t = 0; t < packedTicks; t++) {
                int si = t * 3;
                int di = (t * dstCount + b) * 3;
                clip.pos[di] = p[si];
                clip.pos[di + 1] = p[si + 1];
                clip.pos[di + 2] = p[si + 2];
                clip.rot[di] = r[si];
                clip.rot[di + 1] = r[si + 1];
                clip.rot[di + 2] = r[si + 2];
                float sx = s[si];
                float sy = s[si + 1];
                float sz = s[si + 2];
                clip.scale[di] = sx;
                clip.scale[di + 1] = sy;
                clip.scale[di + 2] = sz;
                clip.hidden[t * dstCount + b] = sx < 0.05f && sy < 0.05f && sz < 0.05f;
            }
        }
        return clip;
    }

    public int wrapTick(int tick) {
        if (tick < 0) {
            return 0;
        }
        if (tick < ticks) {
            return tick;
        }
        return switch (loop) {
            case LOOP -> tick % ticks;
            case HOLD, ONCE -> ticks - 1;
        };
    }

    public boolean finished(int tick) {
        return loop == LoopMode.ONCE && tick >= ticks;
    }
}
