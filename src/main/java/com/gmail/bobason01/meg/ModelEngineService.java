package com.gmail.bobason01.meg;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.animation.handler.AnimationHandler;
import com.ticxo.modelengine.api.animation.property.IAnimationProperty;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hot-path ModelEngine bridge: attach models and play/stop states with minimal allocations.
 */
public final class ModelEngineService {

    private final AnimationManagerPlugin plugin;

    private double defaultLerpIn = 0.1D;
    private double defaultLerpOut = 0.1D;
    private double defaultSpeed = 1.0D;
    private boolean defaultForce = true;
    private boolean dedupeSameState = true;
    private long cacheTtlMs = 30_000L;

    private final Map<String, String> aliases = new HashMap<>();
    /** entityUuid -> modelId -> last applied state */
    private final ConcurrentHashMap<UUID, ConcurrentHashMap<String, String>> lastStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> lastTouchMs = new ConcurrentHashMap<>();

    public ModelEngineService(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
    }

    public void reloadFromConfig() {
        var cfg = plugin.getConfig();
        ConfigurationSection defaults = cfg.getConfigurationSection("defaults");
        if (defaults != null) {
            defaultLerpIn = defaults.getDouble("lerp-in", 0.1D);
            defaultLerpOut = defaults.getDouble("lerp-out", 0.1D);
            defaultSpeed = defaults.getDouble("speed", 1.0D);
            defaultForce = defaults.getBoolean("force", true);
        }
        ConfigurationSection perf = cfg.getConfigurationSection("performance");
        if (perf != null) {
            dedupeSameState = perf.getBoolean("dedupe-same-state", true);
            cacheTtlMs = Math.max(5_000L, perf.getLong("cache-ttl-ms", 30_000L));
        }
        aliases.clear();
        ConfigurationSection aliasSec = cfg.getConfigurationSection("aliases");
        if (aliasSec != null) {
            for (String key : aliasSec.getKeys(false)) {
                String value = aliasSec.getString(key);
                if (value != null && !value.isBlank()) {
                    aliases.put(key.toLowerCase(Locale.ROOT), value);
                }
            }
        }
    }

    public void shutdown() {
        lastStates.clear();
        lastTouchMs.clear();
        aliases.clear();
    }

    public void sweepCache(long nowMs) {
        if (cacheTtlMs <= 0L) {
            return;
        }
        Iterator<Map.Entry<UUID, Long>> it = lastTouchMs.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> e = it.next();
            if (nowMs - e.getValue() > cacheTtlMs) {
                it.remove();
                lastStates.remove(e.getKey());
            }
        }
    }

    public @NotNull String resolveState(@NotNull String state) {
        String mapped = aliases.get(state.toLowerCase(Locale.ROOT));
        return mapped != null ? mapped : state;
    }

    public boolean attachModel(@NotNull Entity entity, @NotNull String modelId, boolean hideBase) {
        if (ModelEngineAPI.getBlueprint(modelId) == null) {
            plugin.getLogger().warning("Unknown ModelEngine blueprint: " + modelId);
            return false;
        }
        ModeledEntity modeled = ModelEngineAPI.getOrCreateModeledEntity(entity);
        ActiveModel active = ModelEngineAPI.createActiveModel(modelId);
        if (active == null) {
            return false;
        }
        modeled.addModel(active, true);
        modeled.setBaseEntityVisible(!hideBase);
        touch(entity.getUniqueId());
        return true;
    }

    public boolean hasModel(@NotNull Entity entity, @Nullable String modelId) {
        ModeledEntity modeled = ModelEngineAPI.getModeledEntity(entity);
        if (modeled == null || modeled.isDestroyed()) {
            return false;
        }
        if (modelId == null || modelId.isBlank()) {
            return !modeled.getModels().isEmpty();
        }
        return modeled.getModel(modelId).isPresent();
    }

    public boolean playState(@NotNull Entity entity, @NotNull StateRequest raw) {
        StateRequest request = raw.withDefaults(defaultLerpIn, defaultLerpOut, defaultSpeed, defaultForce);
        String state = resolveState(request.state());
        ModeledEntity modeled = ModelEngineAPI.getModeledEntity(entity);
        if (modeled == null || modeled.isDestroyed()) {
            return false;
        }

        UUID uuid = entity.getUniqueId();
        touch(uuid);

        boolean any = false;
        if (request.modelId() == null || request.modelId().isBlank()) {
            for (Map.Entry<String, ActiveModel> entry : modeled.getModels().entrySet()) {
                any |= playOnModel(uuid, entry.getKey(), entry.getValue(), state, request);
            }
            return any;
        }

        Optional<ActiveModel> model = modeled.getModel(request.modelId());
        return model.filter(activeModel -> playOnModel(uuid, request.modelId(), activeModel, state, request)).isPresent();
    }

    /**
     * Ensure model is attached (optional), then play animation/state.
     */
    public boolean playOrAttach(
            @NotNull Entity entity,
            @NotNull String modelId,
            @NotNull String animation,
            boolean autoAttach,
            boolean hideBase
    ) {
        if (!hasModel(entity, modelId)) {
            if (!autoAttach) {
                return false;
            }
            if (!attachModel(entity, modelId, hideBase)) {
                return false;
            }
        }
        return playState(entity, StateRequest.of(modelId, animation));
    }

    private boolean playOnModel(
            UUID entityId,
            String modelId,
            ActiveModel activeModel,
            String state,
            StateRequest request
    ) {
        if (activeModel == null || activeModel.isDestroyed()) {
            return false;
        }
        if (dedupeSameState && !request.force()) {
            ConcurrentHashMap<String, String> byModel = lastStates.get(entityId);
            if (byModel != null && state.equals(byModel.get(modelId))) {
                AnimationHandler handler = activeModel.getAnimationHandler();
                if (handler != null && handler.isPlayingAnimation(state)) {
                    return true;
                }
            }
        }

        AnimationHandler handler = resolveHandler(activeModel);
        if (handler == null) {
            return false;
        }

        IAnimationProperty played = handler.playAnimation(
                state,
                request.lerpIn(),
                request.lerpOut(),
                request.speed(),
                request.force()
        );
        if (played != null) {
            lastStates
                    .computeIfAbsent(entityId, id -> new ConcurrentHashMap<>())
                    .put(modelId, state);
            return true;
        }
        return false;
    }

    public boolean stopState(@NotNull Entity entity, @Nullable String modelId, @NotNull String state, boolean force) {
        String resolved = resolveState(state);
        ModeledEntity modeled = ModelEngineAPI.getModeledEntity(entity);
        if (modeled == null || modeled.isDestroyed()) {
            return false;
        }
        UUID uuid = entity.getUniqueId();
        touch(uuid);

        boolean any = false;
        if (modelId == null || modelId.isBlank()) {
            for (Map.Entry<String, ActiveModel> entry : modeled.getModels().entrySet()) {
                any |= stopOnModel(uuid, entry.getKey(), entry.getValue(), resolved, force);
            }
            return any;
        }
        Optional<ActiveModel> model = modeled.getModel(modelId);
        return model.filter(activeModel -> stopOnModel(uuid, modelId, activeModel, resolved, force)).isPresent();
    }

    private boolean stopOnModel(UUID entityId, String modelId, ActiveModel activeModel, String state, boolean force) {
        AnimationHandler handler = resolveHandler(activeModel);
        if (handler == null) {
            return false;
        }
        if (force) {
            handler.forceStopAnimation(state);
        } else {
            handler.stopAnimation(state);
        }
        ConcurrentHashMap<String, String> byModel = lastStates.get(entityId);
        if (byModel != null && state.equals(byModel.get(modelId))) {
            byModel.remove(modelId, state);
        }
        return true;
    }

    public boolean clearStates(@NotNull Entity entity, @Nullable String modelId) {
        ModeledEntity modeled = ModelEngineAPI.getModeledEntity(entity);
        if (modeled == null || modeled.isDestroyed()) {
            return false;
        }
        UUID uuid = entity.getUniqueId();
        touch(uuid);

        boolean any = false;
        if (modelId == null || modelId.isBlank()) {
            for (Map.Entry<String, ActiveModel> entry : modeled.getModels().entrySet()) {
                AnimationHandler handler = resolveHandler(entry.getValue());
                if (handler != null) {
                    handler.forceStopAllAnimations();
                    any = true;
                }
            }
            lastStates.remove(uuid);
            return any;
        }

        Optional<ActiveModel> model = modeled.getModel(modelId);
        if (model.isEmpty()) {
            return false;
        }
        AnimationHandler handler = resolveHandler(model.get());
        if (handler == null) {
            return false;
        }
        handler.forceStopAllAnimations();
        ConcurrentHashMap<String, String> byModel = lastStates.get(uuid);
        if (byModel != null) {
            byModel.remove(modelId);
        }
        return true;
    }

    public @NotNull Map<String, String> snapshotLastStates(@NotNull Entity entity) {
        ConcurrentHashMap<String, String> map = lastStates.get(entity.getUniqueId());
        if (map == null || map.isEmpty()) {
            return Collections.emptyMap();
        }
        return Map.copyOf(map);
    }

    public @Nullable ModeledEntity getModeledEntity(@NotNull Entity entity) {
        return ModelEngineAPI.getModeledEntity(entity);
    }

    private void touch(UUID uuid) {
        lastTouchMs.put(uuid, System.currentTimeMillis());
    }

    private static @Nullable AnimationHandler resolveHandler(@NotNull ActiveModel activeModel) {
        try {
            AnimationHandler stateMachine = ModelEngineAPI.getAPI().getStateMachineHandler(activeModel);
            if (stateMachine != null) {
                return stateMachine;
            }
        } catch (Throwable ignored) {
            // Fall back to the model-owned handler.
        }
        return activeModel.getAnimationHandler();
    }
}
