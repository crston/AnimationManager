package com.gmail.bobason01.runtime;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.gmail.bobason01.api.PackedClip;
import com.gmail.bobason01.pack.BakedClip;
import com.gmail.bobason01.pack.ModelPack;
import com.gmail.bobason01.pack.PackService;
import com.gmail.bobason01.skin.SkinCache;
import com.gmail.bobason01.util.AnimRef;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.UUID;

public final class AnimEngine implements Listener {

    private final AnimationManagerPlugin plugin;
    private final PackService packs;
    private final SkinCache skins;
    private final HashMap<UUID, AnimSession> byId = new HashMap<>();
    private AnimSession[] sessions = new AnimSession[8];
    private int sessionCount;
    private Repeat[] repeats = new Repeat[4];
    private int repeatCount;
    private BukkitTask ticker;
    private double viewDistSq = 48 * 48;
    private double defaultSpeed = 1.0D;
    private boolean hideBase = true;
    private final HashMap<String, String> aliases = new HashMap<>();
    private final HashMap<String, Long> failLogAt = new HashMap<>();

    public AnimEngine(AnimationManagerPlugin plugin, PackService packs, SkinCache skins) {
        this.plugin = plugin;
        this.packs = packs;
        this.skins = skins;
    }

    public void start() {
        reloadFromConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void reloadFromConfig() {
        var cfg = plugin.getConfig();
        this.defaultSpeed = cfg.getDouble("defaults.speed", 1.0D);
        this.hideBase = cfg.getBoolean("defaults.hide-base", true);
        double dist = Math.max(8.0D, cfg.getDouble("performance.view-distance", 48.0D));
        this.viewDistSq = dist * dist;
        aliases.clear();
        failLogAt.clear();
        var section = cfg.getConfigurationSection("aliases");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                String value = section.getString(key);
                if (value != null && !value.isBlank()) {
                    aliases.put(key.toLowerCase(Locale.ROOT), value.intern());
                }
            }
        }
    }

    public double defaultSpeed() {
        return defaultSpeed;
    }

    public boolean hideBase() {
        return hideBase;
    }

    public void shutdown() {
        HandlerList.unregisterAll(this);
        if (ticker != null) {
            ticker.cancel();
            ticker = null;
        }
        repeatCount = 0;
        Arrays.fill(repeats, null);
        for (int i = 0; i < sessionCount; i++) {
            sessions[i].destroy();
            sessions[i] = null;
        }
        sessionCount = 0;
        byId.clear();
        failLogAt.clear();
    }

    public boolean play(@NotNull Entity entity, @NotNull AnimRef ref) {
        return play(entity, ref, defaultSpeed, hideBase, 0, false);
    }

    public boolean play(@NotNull Entity entity, @NotNull AnimRef ref, double speed, boolean hide) {
        return play(entity, ref, speed, hide, 0, false);
    }

    public boolean play(@NotNull Entity entity, @NotNull AnimRef ref, double speed, boolean hide, int periodTicks) {
        return play(entity, ref, speed, hide, periodTicks, false);
    }

    public boolean playRepeating(@NotNull Entity entity, @NotNull AnimRef ref) {
        return play(entity, ref, defaultSpeed, hideBase, 0, true);
    }

    public @Nullable PackedClip packedClip(@NotNull AnimRef ref) {
        Resolved resolved = resolve(ref);
        if (resolved == null) {
            return null;
        }
        BakedClip clip = resolved.clip;
        String[] limbs = new String[clip.boneCount];
        for (int i = 0; i < clip.boneCount; i++) {
            LimbType limb = clip.limbOf[i];
            limbs[i] = limb == null ? null : limb.name();
        }
        byte loop = switch (clip.loop) {
            case ONCE -> PackedClip.LOOP_ONCE;
            case HOLD -> PackedClip.LOOP_HOLD;
            case LOOP -> PackedClip.LOOP_LOOP;
        };
        return new PackedClip(
                resolved.modelId,
                clip.name,
                clip.ticks,
                clip.boneCount,
                loop,
                clip.pos,
                clip.rot,
                clip.hidden,
                limbs
        );
    }

    private @Nullable Resolved resolve(@NotNull AnimRef ref) {
        String anim = aliases.getOrDefault(ref.animation(), ref.animation());
        String preferred = ref.model();
        if ((preferred == null || preferred.isBlank()) && !anim.isBlank() && packs.getModel(anim) != null) {
            preferred = anim;
            anim = "";
        }
        if ((preferred == null || preferred.isBlank()) && anim.isBlank()) {
            return null;
        }
        String modelId = packs.resolveModelForAnimation(preferred, anim.isBlank() ? preferred : anim);
        if (modelId == null) {
            return null;
        }
        ModelPack pack = packs.getModel(modelId);
        if (pack == null) {
            return null;
        }
        BakedClip clip = anim.isBlank() ? pack.defaultClip() : pack.clip(anim);
        if (clip == null || clip.boneCount <= 0) {
            return null;
        }
        return new Resolved(pack.id, clip);
    }

    public boolean play(@NotNull Entity entity, @NotNull AnimRef ref, double speed, boolean hide, int periodTicks, boolean loop) {
        // Every warnFail() below is now tagged with the entity's own uuid, both in the
        // rate-limit key and in the printed message. Previously all of these shared
        // untagged keys ("empty", "bones:"+modelId, etc.), so a failure on one mob could
        // silently suppress the identical failure on a totally different mob for the
        // next 30s - making a log line impossible to attribute to a specific entity
        // when more than one mob on the server was failing the same way.
        String who = entity.getType() + "/" + entity.getUniqueId();
        String anim = aliases.getOrDefault(ref.animation(), ref.animation());
        String preferred = ref.model();
        if ((preferred == null || preferred.isBlank()) && !anim.isBlank() && packs.getModel(anim) != null) {
            preferred = anim;
            anim = "";
        }
        if ((preferred == null || preferred.isBlank()) && anim.isBlank()) {
            warnFail("empty:" + entity.getUniqueId(), "Play failed: missing model/animation (entity=" + who + ", raw ref='" + ref.display() + "')");
            return false;
        }
        String modelId = packs.resolveModelForAnimation(preferred, anim.isBlank() ? preferred : anim);
        if (modelId == null) {
            warnFail("nomodel:" + ref.display() + ":" + entity.getUniqueId(), "Play failed: no model for '" + ref.display() + "' (entity=" + who + ")");
            return false;
        }
        ModelPack pack = packs.getModel(modelId);
        if (pack == null) {
            warnFail("missing:" + modelId + ":" + entity.getUniqueId(), "Play failed: model '" + modelId + "' not loaded (entity=" + who + ")");
            return false;
        }
        BakedClip clip = anim.isBlank() ? pack.defaultClip() : pack.clip(anim);
        if (clip == null) {
            warnFail(modelId + ":" + anim + ":" + entity.getUniqueId(), "Play failed: animation '" + anim + "' not in model '" + modelId + "'. Have: " + pack.clipNames() + " (entity=" + who + ")");
            return false;
        }
        if (clip.boneCount <= 0) {
            warnFail("bones:" + modelId + ":" + entity.getUniqueId(), "Play failed: '" + modelId + "' has no bones in the outliner (entity=" + who + ")");
            return false;
        }
        stopSession(entity.getUniqueId());
        skins.resolve(
                entity,
                skin -> startSession(entity, pack.id, clip, speed, hide, loop, skin),
                skin -> {
                    AnimSession session = byId.get(entity.getUniqueId());
                    if (session != null) {
                        session.refreshSkin(skin, skins.fallback());
                    }
                }
        );
        if (periodTicks > 0) {
            startRepeat(entity, ref, speed, hide, periodTicks);
        }
        return true;
    }

    private void startSession(
            Entity entity,
            String modelId,
            BakedClip clip,
            double speed,
            boolean hide,
            boolean loop,
            SkinCache.SkinSet skin
    ) {
        if (!aliveForAnim(entity)) {
            warnFail("entity:" + entity.getUniqueId(), "Play failed: entity not usable (" + entity.getType() + " " + entity.getName() + " " + entity.getUniqueId() + ")");
            return;
        }
        stopSession(entity.getUniqueId());
        HideController hidden = HideController.apply(entity, hide);
        AnimSession session = new AnimSession(entity, modelId, clip.name, clip, speed, hidden, loop);
        int spawned = session.spawn(skin, skins.fallback());
        if (spawned <= 0) {
            session.destroy();
            warnFail("spawn:" + modelId + "." + clip.name + ":" + entity.getUniqueId(), "Play failed: spawned 0 displays for " + modelId + "." + clip.name + " (entity=" + entity.getType() + "/" + entity.getUniqueId() + ")");
            return;
        }
        addSession(session);
    }

    public boolean stop(@NotNull Entity entity) {
        cancelRepeat(entity.getUniqueId());
        return stopSession(entity.getUniqueId());
    }

    private boolean stopSession(UUID id) {
        AnimSession session = byId.remove(id);
        if (session == null) {
            return false;
        }
        for (int i = 0; i < sessionCount; i++) {
            if (sessions[i] == session) {
                sessions[i] = sessions[--sessionCount];
                sessions[sessionCount] = null;
                break;
            }
        }
        session.destroy();
        return true;
    }

    private void addSession(AnimSession session) {
        if (sessionCount == sessions.length) {
            sessions = Arrays.copyOf(sessions, sessions.length << 1);
        }
        sessions[sessionCount++] = session;
        byId.put(session.entity.getUniqueId(), session);
    }

    private void startRepeat(Entity entity, AnimRef ref, double speed, boolean hide, int periodTicks) {
        UUID id = entity.getUniqueId();
        cancelRepeat(id);
        if (repeatCount == repeats.length) {
            repeats = Arrays.copyOf(repeats, repeats.length << 1);
        }
        repeats[repeatCount++] = new Repeat(id, ref, speed, hide, Math.max(1, periodTicks));
    }

    private void cancelRepeat(UUID id) {
        for (int i = 0; i < repeatCount; i++) {
            if (repeats[i].id.equals(id)) {
                repeats[i] = repeats[--repeatCount];
                repeats[repeatCount] = null;
                return;
            }
        }
    }

    public boolean isPlaying(@NotNull Entity entity) {
        return byId.containsKey(entity.getUniqueId());
    }

    public @Nullable String playingModel(@NotNull Entity entity) {
        AnimSession session = byId.get(entity.getUniqueId());
        return session == null ? null : session.modelId;
    }

    public @Nullable String playingClip(@NotNull Entity entity) {
        AnimSession session = byId.get(entity.getUniqueId());
        return session == null ? null : session.clipName;
    }

    public int playingTicks(@NotNull Entity entity) {
        AnimSession session = byId.get(entity.getUniqueId());
        return session == null ? 0 : session.clip.ticks;
    }

    public int playingBones(@NotNull Entity entity) {
        AnimSession session = byId.get(entity.getUniqueId());
        return session == null ? 0 : session.spawned;
    }

    private void tick() {
        for (int i = 0; i < sessionCount; ) {
            AnimSession session = sessions[i];
            if (session.tick()) {
                i++;
                continue;
            }
            byId.remove(session.entity.getUniqueId());
            session.destroy();
            sessions[i] = sessions[--sessionCount];
            sessions[sessionCount] = null;
        }
        for (int i = 0; i < repeatCount; ) {
            Repeat repeat = repeats[i];
            if (--repeat.cooldown > 0) {
                i++;
                continue;
            }
            repeat.cooldown = repeat.period;
            Entity current = Bukkit.getEntity(repeat.id);
            if (current == null || !aliveForAnim(current)) {
                repeats[i] = repeats[--repeatCount];
                repeats[repeatCount] = null;
                continue;
            }
            play(current, repeat.ref, repeat.speed, repeat.hide, 0);
            i++;
        }
    }

    private static boolean isLimb(Entity entity) {
        return entity.getScoreboardTags().contains(BoneDisplay.TAG);
    }

    private static boolean aliveForAnim(Entity entity) {
        if (!entity.isValid()) {
            return false;
        }
        if (entity instanceof Player) {
            return true;
        }
        return !(entity instanceof LivingEntity living) || !living.isDead();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (isLimb(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (isLimb(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteractAt(PlayerInteractAtEntityEvent event) {
        if (isLimb(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stop(event.getPlayer());
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        if (isLimb(event.getEntity())) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            return;
        }
        stop(event.getEntity());
    }

    @EventHandler
    public void onRemove(EntityRemoveEvent event) {
        UUID id = event.getEntity().getUniqueId();
        if (byId.containsKey(id)) {
            stop(event.getEntity());
        }
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        stop(event.getPlayer());
    }

    private void warnFail(String key, String message) {
        long now = System.currentTimeMillis();
        Long last = failLogAt.get(key);
        if (last != null && now - last < 30_000L) {
            return;
        }
        if (failLogAt.size() > 64) {
            failLogAt.clear();
        }
        failLogAt.put(key, now);
        plugin.getLogger().warning(message);
    }

    private record Resolved(String modelId, BakedClip clip) {}

    private static final class Repeat {
        final UUID id;
        final AnimRef ref;
        final double speed;
        final boolean hide;
        final int period;
        int cooldown;

        Repeat(UUID id, AnimRef ref, double speed, boolean hide, int period) {
            this.id = id;
            this.ref = ref;
            this.speed = speed;
            this.hide = hide;
            this.period = period;
            this.cooldown = period;
        }
    }
}
