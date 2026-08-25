package com.gmail.bobason01.mythic;

import com.gmail.bobason01.AnimationManagerPlugin;
import io.lumine.mythic.api.adapters.AbstractEntity;
import io.lumine.mythic.api.config.MythicConfig;
import io.lumine.mythic.api.config.MythicLineConfig;
import io.lumine.mythic.api.skills.INoTargetSkill;
import io.lumine.mythic.api.skills.Skill;
import io.lumine.mythic.api.skills.SkillMetadata;
import io.lumine.mythic.api.skills.SkillResult;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.bukkit.events.MythicMechanicLoadEvent;
import io.lumine.mythic.bukkit.events.MythicMobSpawnEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Mythic mechanic {@code am{m=samus.hello}} plus a spawn fallback that reads the mob YAML
 * when Mythic never actually executes the custom mechanic.
 */
public final class MythicBridge implements Listener {

    private static final String[] SKILL_KEYS = {"Skills", "skills", "Skills2"};

    private final AnimationManagerPlugin plugin;
    private boolean registered;
    private @Nullable BukkitTask syncTask;
    private @Nullable BukkitTask timerPollTask;
    private final Map<UUID, Map<String, Long>> lastTimerFire = new HashMap<>();

    public MythicBridge(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        if (registered) {
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        registered = true;
        Plugin mythic = Bukkit.getPluginManager().getPlugin("MythicMobs");
        if (mythic != null && mythic.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, this::reloadMythic, 1L);
        }
        // Independent of whether Mythic ever actually dispatches our am{}/amanim{}
        // custom mechanic through MythicMechanicLoadEvent (on this server it simply
        // never does for "~onTimer:N" lines - see pollTimerLines() javadoc below),
        // this repeating poll drives every "~onTimer:N" am{} line itself by re-reading
        // each active mob's raw config and firing on that line's own declared period.
        // It never touches spawn-only or combat-triggered lines - those still go
        // through onMobSpawn/syncRunning/AmMechanic exactly as before.
        timerPollTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pollTimerLines, 20L, 20L);
    }

    public void unregister() {
        if (!registered) {
            return;
        }
        HandlerList.unregisterAll(this);
        registered = false;
        if (syncTask != null) {
            syncTask.cancel();
            syncTask = null;
        }
        if (timerPollTask != null) {
            timerPollTask.cancel();
            timerPollTask = null;
        }
        lastTimerFire.clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMechanicLoad(MythicMechanicLoadEvent event) {
        String name = event.getMechanicName();
        if (!isAmMechanic(name)) {
            return;
        }
        event.register(new AmMechanic(event.getConfig()));
        scheduleSync();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobSpawn(MythicMobSpawnEvent event) {
        Entity entity = event.getEntity();
        if (entity == null) {
            return;
        }
        List<AmSkillLine> lines = findAmLines(event.getMobType().getConfig());
        if (lines.isEmpty()) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!entity.isValid()) {
                return;
            }
            for (AmSkillLine line : lines) {
                if (!line.spawnTrigger || line.remove) {
                    continue;
                }
                play(entity, line);
            }
        }, 10L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onServerCommand(ServerCommandEvent event) {
        if (isMythicReloadCommand(event.getCommand())) {
            scheduleSync();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (isMythicReloadCommand(event.getMessage())) {
            scheduleSync();
        }
    }

    public void scheduleSync() {
        if (syncTask != null) {
            syncTask.cancel();
        }
        syncTask = Bukkit.getScheduler().runTaskLater(plugin, this::syncRunning, 40L);
    }

    /**
     * Re-reads live Mythic YAML. Mobs with {@code am{}} keep/start playing; mobs without it stop.
     */
    public void syncRunning() {
        var engine = plugin.getAnimEngine();
        if (engine == null) {
            return;
        }
        try {
            var actives = MythicBukkit.inst().getMobManager().getActiveMobs();
            for (var active : actives) {
                Entity entity = active.getEntity() == null ? null : active.getEntity().getBukkitEntity();
                if (entity == null || !entity.isValid()) {
                    continue;
                }
                List<AmSkillLine> lines = findAmLines(active.getType().getConfig());
                boolean played = false;
                for (AmSkillLine line : lines) {
                    if (!line.spawnTrigger || line.remove) {
                        continue;
                    }
                    play(entity, line);
                    played = true;
                }
                if (!played && lines.stream().noneMatch(line -> !line.remove)) {
                    engine.stop(entity);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Root-cause workaround: on this server, Mythic never actually invokes our
     * registered am{}/amanim{}/amstate{} mechanic through AmMechanic.cast() for
     * "~onTimer:N" lines. This was confirmed with a diagnostic MythicMechanicLoadEvent
     * log that fires for ANY mechanic name starting with "am" - it never once appeared
     * across a full server restart, even though dozens of OTHER unrecognized custom
     * mechanics from unrelated mobs/skills were visibly attempted (and failed) by
     * Mythic's own parser in that exact same reload pass. Whatever the reason on
     * Mythic's side, an "am{...} ~onTimer:N" line cannot be made to depend on Mythic
     * ever calling our mechanic - so this poll drives it entirely ourselves: every 20
     * ticks it re-reads each active mob's raw Skills config (same parser as
     * syncRunning/onMobSpawn) and, for every am{} line that carries a period, fires it
     * on its own declared cadence, tracked per (entity, clip) pair, with zero
     * dependency on MythicMechanicLoadEvent/AmMechanic ever firing at all. Spawn-only
     * and combat-triggered lines are untouched (AmSkillLine.spawnTrigger is false for
     * period lines specifically so onMobSpawn/syncRunning never double-handle them).
     */
    private void pollTimerLines() {
        var engine = plugin.getAnimEngine();
        if (engine == null) {
            return;
        }
        long now = System.currentTimeMillis();
        try {
            var actives = MythicBukkit.inst().getMobManager().getActiveMobs();
            Set<UUID> seen = new HashSet<>();
            for (var active : actives) {
                Entity entity = active.getEntity() == null ? null : active.getEntity().getBukkitEntity();
                if (entity == null || !entity.isValid()) {
                    continue;
                }
                List<AmSkillLine> lines = findAmLines(active.getType().getConfig());
                if (lines.isEmpty()) {
                    continue;
                }
                UUID id = entity.getUniqueId();
                seen.add(id);
                for (AmSkillLine line : lines) {
                    if (line.remove || line.period <= 0) {
                        continue;
                    }
                    Map<String, Long> perEntity = lastTimerFire.computeIfAbsent(id, k -> new HashMap<>());
                    String key = line.ref.display();
                    long last = perEntity.getOrDefault(key, 0L);
                    long intervalMs = line.period * 50L;
                    if (now - last < intervalMs) {
                        continue;
                    }
                    perEntity.put(key, now);
                    play(entity, line);
                }
            }
            if (lastTimerFire.size() > 4096) {
                lastTimerFire.keySet().retainAll(seen);
            }
        } catch (Throwable ignored) {
        }
    }

    private List<AmSkillLine> findAmLines(MythicConfig root) {
        List<AmSkillLine> found = new ArrayList<>();
        collect(root, new HashSet<>(), found, 0);
        return found;
    }

    private void collect(MythicConfig config, Set<String> visited, List<AmSkillLine> out, int depth) {
        if (config == null || depth > 6) {
            return;
        }
        for (String key : SKILL_KEYS) {
            List<String> list = config.getStringList(key);
            if (list == null) {
                continue;
            }
            for (String raw : list) {
                AmSkillLine parsed = AmSkillLine.parse(raw);
                if (parsed != null) {
                    out.add(parsed);
                }
                String meta = AmSkillLine.metaSkillName(raw);
                if (meta == null || !visited.add(meta.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                try {
                    var skill = MythicBukkit.inst().getSkillManager().getSkill(meta);
                    skill.map(Skill::getConfig).ifPresent(child -> collect(child, visited, out, depth + 1));
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void play(Entity entity, AmSkillLine line) {
        var engine = plugin.getAnimEngine();
        if (engine == null) {
            return;
        }
        double speed = Double.isNaN(line.speed) ? engine.defaultSpeed() : line.speed;
        engine.play(entity, line.ref, speed, line.hide, line.period);
    }

    private void reloadMythic() {
        Plugin mythic = Bukkit.getPluginManager().getPlugin("MythicMobs");
        if (mythic == null || !mythic.isEnabled()) {
            return;
        }
        try {
            Object inst = MythicBukkit.inst();
            inst.getClass().getMethod("reload").invoke(inst);
        } catch (Throwable ignored) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "mythicmobs reload");
        }
    }

    private static boolean isMythicReloadCommand(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String command = raw.trim();
        if (command.startsWith("/")) {
            command = command.substring(1);
        }
        String lower = command.toLowerCase(Locale.ROOT);
        return lower.startsWith("mythicmobs reload")
                || lower.startsWith("mythic reload")
                || lower.startsWith("mm reload");
    }

    private static boolean isAmMechanic(String name) {
        return "am".equalsIgnoreCase(name)
                || "amanim".equalsIgnoreCase(name)
                || "amstate".equalsIgnoreCase(name)
                || "am_state".equalsIgnoreCase(name);
    }

    private final class AmMechanic implements INoTargetSkill {

        private final AmSkillLine line;

        private AmMechanic(MythicLineConfig config) {
            String raw = config.getLine();
            AmSkillLine parsed = AmSkillLine.parse(raw);
            this.line = parsed != null ? parsed : AmSkillLine.parse("am{" + raw + "}");
        }

        @Override
        public SkillResult cast(SkillMetadata data) {
            Entity bukkit = entityOf(data);
            if (bukkit == null || line == null) {
                // Previously silent - if Mythic never resolves a target entity here (or
                // our own regex failed to parse the line into an AmSkillLine), nothing
                // downstream ever runs and no other log explains why the animation
                // "just doesn't play". Log it once so that failure mode is visible too.
                plugin.getLogger().warning("[AnimationManager] am{} skill cast could not resolve "
                        + (line == null ? "its config line (regex did not match m=/s=/a=)" : "a target entity ('" + line.ref.display() + "')"));
                return SkillResult.INVALID_TARGET;
            }
            if (Bukkit.isPrimaryThread()) {
                apply(bukkit);
            } else {
                Bukkit.getScheduler().runTask(plugin, () -> apply(bukkit));
            }
            return SkillResult.SUCCESS;
        }

        private void apply(Entity bukkit) {
            if (!bukkit.isValid()) {
                return;
            }
            if (line.remove) {
                var engine = plugin.getAnimEngine();
                if (engine != null) {
                    engine.stop(bukkit);
                }
                return;
            }
            play(bukkit, line);
        }

        private @Nullable Entity entityOf(SkillMetadata data) {
            Collection<AbstractEntity> targets = data.getEntityTargets();
            if (targets != null) {
                for (AbstractEntity target : targets) {
                    Entity bukkit = target == null ? null : target.getBukkitEntity();
                    if (bukkit != null) {
                        return bukkit;
                    }
                }
            }
            if (data.getCaster() == null || data.getCaster().getEntity() == null) {
                return null;
            }
            return data.getCaster().getEntity().getBukkitEntity();
        }
    }
}
