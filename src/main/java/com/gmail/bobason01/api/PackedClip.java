package com.gmail.bobason01.api;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shared pose buffers from a baked pack clip. Callers must not mutate the arrays.
 */
public final class PackedClip {

    public static final byte LOOP_ONCE = 0;
    public static final byte LOOP_HOLD = 1;
    public static final byte LOOP_LOOP = 2;

    public final @NotNull String modelId;
    public final @NotNull String clipName;
    public final int ticks;
    public final int boneCount;
    public final byte loop;
    public final float[] pos;
    public final float[] rot;
    public final boolean[] hidden;
    /** {@code LimbType.name()} or {@code null} per bone. */
    public final @Nullable String[] limbKeys;

    public PackedClip(
            @NotNull String modelId,
            @NotNull String clipName,
            int ticks,
            int boneCount,
            byte loop,
            float[] pos,
            float[] rot,
            boolean[] hidden,
            @Nullable String[] limbKeys
    ) {
        this.modelId = modelId;
        this.clipName = clipName;
        this.ticks = ticks;
        this.boneCount = boneCount;
        this.loop = loop;
        this.pos = pos;
        this.rot = rot;
        this.hidden = hidden;
        this.limbKeys = limbKeys;
    }

    public boolean loopForever() {
        return loop == LOOP_LOOP;
    }

    public boolean finished(int tick) {
        return loop == LOOP_ONCE && tick >= ticks;
    }

    public int wrapTick(int tick) {
        if (tick < 0) {
            return 0;
        }
        if (tick < ticks) {
            return tick;
        }
        return loop == LOOP_LOOP ? tick % ticks : ticks - 1;
    }
}
