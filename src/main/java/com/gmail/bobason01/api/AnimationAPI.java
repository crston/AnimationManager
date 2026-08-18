package com.gmail.bobason01.api;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.gmail.bobason01.runtime.AnimEngine;
import com.gmail.bobason01.util.AnimRef;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.NotNull;

public final class AnimationAPI {

    private AnimationAPI() {
    }

    private static AnimEngine engine() {
        AnimationManagerPlugin plugin = AnimationManagerPlugin.get();
        if (plugin == null) {
            throw new IllegalStateException("AnimationManager is not enabled");
        }
        return plugin.getAnimEngine();
    }

    public static boolean play(@NotNull Entity entity, @NotNull String modelDotAnim) {
        return engine().play(entity, AnimRef.parse(modelDotAnim));
    }

    public static boolean play(@NotNull Entity entity, @NotNull String model, @NotNull String animation) {
        return engine().play(entity, AnimRef.of(model, animation));
    }

    public static boolean repeat(@NotNull Entity entity, @NotNull String modelDotAnim) {
        return engine().playRepeating(entity, AnimRef.parse(modelDotAnim));
    }

    public static boolean repeat(@NotNull Entity entity, @NotNull String model, @NotNull String animation) {
        return engine().playRepeating(entity, AnimRef.of(model, animation));
    }

    public static boolean stop(@NotNull Entity entity) {
        return engine().stop(entity);
    }

    public static boolean isPlaying(@NotNull Entity entity) {
        return engine().isPlaying(entity);
    }
}
