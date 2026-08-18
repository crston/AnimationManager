package com.gmail.bobason01.mythic;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.gmail.bobason01.meg.StateRequest;
import io.lumine.mythic.api.adapters.AbstractEntity;
import io.lumine.mythic.api.config.MythicLineConfig;
import io.lumine.mythic.api.skills.ITargetedEntitySkill;
import io.lumine.mythic.api.skills.SkillMetadata;
import io.lumine.mythic.api.skills.SkillResult;
import io.lumine.mythic.bukkit.events.MythicMechanicLoadEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;

/**
 * Registers Mythic mechanic {@code amstate} that routes into AnimationManager → ModelEngine.
 * Native MEG {@code state} mechanic continues to work independently.
 *
 * <pre>
 * Skills:
 * - amstate{m=my_model;s=attack;li=0.1;lo=0.1;sp=1;f=true} @self ~onAttack
 * - state{mid=my_model;s=attack;li=3;lo=3} @self ~onAttack
 * </pre>
 */
public final class MythicBridge implements Listener {

    private final AnimationManagerPlugin plugin;
    private boolean registered;

    public MythicBridge(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        if (registered) {
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        registered = true;
    }

    public void unregister() {
        if (!registered) {
            return;
        }
        HandlerList.unregisterAll(this);
        registered = false;
    }

    @EventHandler
    public void onMechanicLoad(MythicMechanicLoadEvent event) {
        String name = event.getMechanicName();
        if (!"amstate".equalsIgnoreCase(name) && !"am_state".equalsIgnoreCase(name)) {
            return;
        }
        event.register(new AmStateMechanic(event.getConfig()));
    }

    private final class AmStateMechanic implements ITargetedEntitySkill {

        private final String modelId;
        private final String state;
        private final double lerpIn;
        private final double lerpOut;
        private final double speed;
        private final boolean force;
        private final boolean remove;

        private AmStateMechanic(MythicLineConfig config) {
            this.modelId = blankToNull(config.getString(new String[]{"modelid", "mid", "m", "model"}, ""));
            this.state = config.getString(new String[]{"state", "s", "animation", "a"}, "idle");
            this.lerpIn = config.getDouble(new String[]{"lerpin", "li"}, Double.NaN);
            this.lerpOut = config.getDouble(new String[]{"lerpout", "lo"}, Double.NaN);
            this.speed = config.getDouble(new String[]{"speed", "sp"}, Double.NaN);
            this.force = config.getBoolean(new String[]{"force", "f"}, true);
            this.remove = config.getBoolean(new String[]{"remove", "r"}, false);
        }

        @Override
        public SkillResult castAtEntity(SkillMetadata data, AbstractEntity target) {
            Entity bukkit = target.getBukkitEntity();
            if (bukkit == null) {
                return SkillResult.INVALID_TARGET;
            }

            var service = plugin.getModelEngineService();
            if (remove) {
                boolean ok = service.stopState(bukkit, modelId, state, force);
                return ok ? SkillResult.SUCCESS : SkillResult.CONDITION_FAILED;
            }

            StateRequest request = StateRequest.of(modelId, state, lerpIn, lerpOut, speed, force);
            boolean ok = service.playState(bukkit, request);
            return ok ? SkillResult.SUCCESS : SkillResult.CONDITION_FAILED;
        }

        private static String blankToNull(String value) {
            if (value == null || value.isBlank()) {
                return null;
            }
            return value;
        }
    }
}
