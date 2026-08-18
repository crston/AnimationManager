package com.gmail.bobason01.api;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.gmail.bobason01.meg.ModelEngineService;
import com.gmail.bobason01.meg.StateRequest;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Public facade for other plugins.
 * Prefer this over touching ModelEngine directly when you want deduped, configured state plays.
 */
public final class AnimationAPI {

    private AnimationAPI() {
    }

    private static ModelEngineService service() {
        AnimationManagerPlugin plugin = AnimationManagerPlugin.get();
        if (plugin == null) {
            throw new IllegalStateException("AnimationManager is not enabled");
        }
        return plugin.getModelEngineService();
    }

    public static boolean attach(@NotNull Entity entity, @NotNull String modelId, boolean hideBase) {
        return service().attachModel(entity, modelId, hideBase);
    }

    public static boolean setState(@NotNull Entity entity, @Nullable String modelId, @NotNull String state) {
        return service().playState(entity, StateRequest.of(modelId, state));
    }

    public static boolean setState(@NotNull Entity entity, @NotNull StateRequest request) {
        return service().playState(entity, request);
    }

    public static boolean stopState(@NotNull Entity entity, @Nullable String modelId, @NotNull String state) {
        return service().stopState(entity, modelId, state, false);
    }

    public static boolean forceStopState(@NotNull Entity entity, @Nullable String modelId, @NotNull String state) {
        return service().stopState(entity, modelId, state, true);
    }

    public static boolean clearStates(@NotNull Entity entity, @Nullable String modelId) {
        return service().clearStates(entity, modelId);
    }

    public static boolean hasModel(@NotNull Entity entity, @Nullable String modelId) {
        return service().hasModel(entity, modelId);
    }
}
