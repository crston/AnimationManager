package com.gmail.bobason01.meg;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Immutable state play request. null modelId means "all models on the entity".
 */
public final class StateRequest {

    private final @Nullable String modelId;
    private final @NotNull String state;
    private final double lerpIn;
    private final double lerpOut;
    private final double speed;
    private final boolean force;

    private StateRequest(
            @Nullable String modelId,
            @NotNull String state,
            double lerpIn,
            double lerpOut,
            double speed,
            boolean force
    ) {
        this.modelId = modelId;
        this.state = state;
        this.lerpIn = lerpIn;
        this.lerpOut = lerpOut;
        this.speed = speed;
        this.force = force;
    }

    public static StateRequest of(@Nullable String modelId, @NotNull String state) {
        return new StateRequest(modelId, state, Double.NaN, Double.NaN, Double.NaN, true);
    }

    public static StateRequest of(
            @Nullable String modelId,
            @NotNull String state,
            double lerpIn,
            double lerpOut,
            double speed,
            boolean force
    ) {
        return new StateRequest(modelId, state, lerpIn, lerpOut, speed, force);
    }

    public StateRequest withDefaults(double dLerpIn, double dLerpOut, double dSpeed, boolean dForce) {
        boolean useDefaultForce = Double.isNaN(lerpIn) && Double.isNaN(lerpOut) && Double.isNaN(speed);
        return new StateRequest(
                modelId,
                state,
                Double.isNaN(lerpIn) ? dLerpIn : lerpIn,
                Double.isNaN(lerpOut) ? dLerpOut : lerpOut,
                Double.isNaN(speed) ? dSpeed : speed,
                useDefaultForce ? dForce : force
        );
    }

    public @Nullable String modelId() {
        return modelId;
    }

    public @NotNull String state() {
        return state;
    }

    public double lerpIn() {
        return lerpIn;
    }

    public double lerpOut() {
        return lerpOut;
    }

    public double speed() {
        return speed;
    }

    public boolean force() {
        return force;
    }
}
