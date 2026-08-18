package com.gmail.bobason01.command;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.gmail.bobason01.meg.ModelEngineService;
import com.gmail.bobason01.meg.StateRequest;
import com.gmail.bobason01.pack.PackService;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.StringUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AmCommand implements CommandExecutor, TabCompleter {

    private static final List<String> ROOT = List.of(
            "play", "target", "list", "attach", "state", "stop", "clear", "info", "reload"
    );

    private final AnimationManagerPlugin plugin;

    public AmCommand(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            sender.sendMessage("§e/am <play|target|list|attach|state|stop|clear|info|reload>");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        ModelEngineService service = plugin.getModelEngineService();
        PackService pack = plugin.getPackService();

        return switch (sub) {
            case "reload" -> {
                if (!sender.hasPermission("animationmanager.admin")) {
                    sender.sendMessage("§cNo permission.");
                    yield true;
                }
                plugin.reloadPlugin();
                sender.sendMessage("§aReloaded. Pack models: §f" + pack.listModelIds().size()
                        + " §7(" + pack.getPackDir() + ")");
                yield true;
            }
            case "list" -> {
                Map<String, Set<String>> models = pack.getPackModels();
                if (models.isEmpty()) {
                    sender.sendMessage("§cPack empty or not imported. Put .bbmodel in:");
                    sender.sendMessage("§7" + pack.getPackDir());
                    sender.sendMessage("§7Then /am reload (ModelEngine must import blueprints).");
                    yield true;
                }
                sender.sendMessage("§6Pack models (§f" + models.size() + "§6):");
                models.forEach((id, anims) -> {
                    sender.sendMessage(" §e" + id + " §8→ §f" + (anims.isEmpty() ? "(no anims / not in MEG yet)" : String.join(", ", anims)));
                });
                yield true;
            }
            case "play" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cPlayers only.");
                    yield true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§e/am play <animation> [modelId]");
                    yield true;
                }
                yield playOn(sender, player, args[1], args.length >= 3 ? args[2] : null, true);
            }
            case "target" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cPlayers only.");
                    yield true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§e/am target <animation> [modelId]");
                    yield true;
                }
                Entity looked = lookEntity(player, pack.getLookRange());
                if (looked == null) {
                    sender.sendMessage("§cNo entity in front (range " + pack.getLookRange() + ").");
                    yield true;
                }
                yield playOn(sender, looked, args[1], args.length >= 3 ? args[2] : null, false);
            }
            case "attach" -> {
                if (args.length < 3) {
                    sender.sendMessage("§e/am attach <player|uuid|@s> <modelId> [hideBase=true]");
                    yield true;
                }
                Entity target = resolveEntity(sender, args[1]);
                if (target == null) {
                    sender.sendMessage("§cEntity not found.");
                    yield true;
                }
                boolean hide = args.length < 4 || Boolean.parseBoolean(args[3]);
                boolean ok = service.attachModel(target, args[2], hide);
                sender.sendMessage(ok ? "§aAttached model §f" + args[2] : "§cAttach failed (not in ModelEngine registry).");
                yield true;
            }
            case "state" -> {
                if (args.length < 3) {
                    sender.sendMessage("§e/am state <player|uuid|@s> <state> [modelId]");
                    yield true;
                }
                Entity target = resolveEntity(sender, args[1]);
                if (target == null) {
                    sender.sendMessage("§cEntity not found.");
                    yield true;
                }
                String modelId = args.length >= 4 ? args[3] : null;
                boolean ok = service.playState(target, StateRequest.of(modelId, args[2]));
                sender.sendMessage(ok ? "§aPlaying state §f" + args[2] : "§cFailed (no MEG model / unknown state).");
                yield true;
            }
            case "stop" -> {
                if (args.length < 3) {
                    sender.sendMessage("§e/am stop <player|uuid|@s> <state> [modelId] [force=false]");
                    yield true;
                }
                Entity target = resolveEntity(sender, args[1]);
                if (target == null) {
                    sender.sendMessage("§cEntity not found.");
                    yield true;
                }
                String modelId = args.length >= 4 ? nullIfBlank(args[3]) : null;
                boolean force = args.length >= 5 && Boolean.parseBoolean(args[4]);
                boolean ok = service.stopState(target, modelId, args[2], force);
                sender.sendMessage(ok ? "§aStopped §f" + args[2] : "§cStop failed.");
                yield true;
            }
            case "clear" -> {
                if (args.length < 2) {
                    sender.sendMessage("§e/am clear <player|uuid|@s> [modelId]");
                    yield true;
                }
                Entity target = resolveEntity(sender, args[1]);
                if (target == null) {
                    sender.sendMessage("§cEntity not found.");
                    yield true;
                }
                String modelId = args.length >= 3 ? args[2] : null;
                boolean ok = service.clearStates(target, modelId);
                sender.sendMessage(ok ? "§aCleared." : "§cClear failed.");
                yield true;
            }
            case "info" -> {
                if (args.length < 2) {
                    sender.sendMessage("§e/am info <player|uuid|@s>");
                    yield true;
                }
                Entity target = resolveEntity(sender, args[1]);
                if (target == null) {
                    sender.sendMessage("§cEntity not found.");
                    yield true;
                }
                ModeledEntity modeled = service.getModeledEntity(target);
                if (modeled == null) {
                    sender.sendMessage("§7No ModeledEntity. Pack dir: §f" + pack.getPackDir());
                    yield true;
                }
                sender.sendMessage("§6Models on §f" + describe(target) + "§6:");
                for (Map.Entry<String, ActiveModel> e : modeled.getModels().entrySet()) {
                    sender.sendMessage(" §8- §f" + e.getKey());
                }
                Map<String, String> last = service.snapshotLastStates(target);
                if (!last.isEmpty()) {
                    sender.sendMessage("§6Last states:");
                    last.forEach((m, s) -> sender.sendMessage(" §8- §f" + m + " §7-> §a" + s));
                }
                yield true;
            }
            default -> {
                sender.sendMessage("§e/am <play|target|list|attach|state|stop|clear|info|reload>");
                yield true;
            }
        };
    }

    private boolean playOn(
            CommandSender sender,
            Entity target,
            String animationArg,
            @Nullable String modelArg,
            boolean hideBaseForPlayer
    ) {
        PackService pack = plugin.getPackService();
        ModelEngineService service = plugin.getModelEngineService();

        String modelId = pack.resolveModelForAnimation(modelArg, animationArg);
        if (modelId == null) {
            sender.sendMessage("§cCannot resolve model for animation §f" + animationArg);
            sender.sendMessage("§7Put .bbmodel in §f" + pack.getPackDir() + " §7then §e/am reload");
            sender.sendMessage("§7Or pass model id: §e/am play " + animationArg + " <modelId>");
            return true;
        }

        String animation = pack.resolveAnimationName(modelId, animationArg);
        if (animation == null) {
            animation = animationArg;
        }

        boolean hideBase = hideBaseForPlayer && target instanceof Player;
        boolean ok = service.playOrAttach(target, modelId, animation, pack.isAutoAttach(), hideBase);
        if (ok) {
            sender.sendMessage("§aPlay §f" + animation + " §7on §f" + describe(target) + " §8(model §f" + modelId + "§8)");
        } else {
            sender.sendMessage("§cPlay failed. ModelEngine blueprint §f" + modelId
                    + " §cmust exist. Check §e/am list §cand ModelEngine import.");
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        PackService pack = plugin.getPackService();
        if (args.length == 1) {
            return StringUtil.copyPartialMatches(args[0], ROOT, new ArrayList<>());
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("play") || sub.equals("target")) {
                return StringUtil.copyPartialMatches(args[1], pack.listAnimations(null), new ArrayList<>());
            }
            if (!sub.equals("reload") && !sub.equals("list")) {
                List<String> names = new ArrayList<>();
                names.add("@s");
                for (Player player : Bukkit.getOnlinePlayers()) {
                    names.add(player.getName());
                }
                return StringUtil.copyPartialMatches(args[1], names, new ArrayList<>());
            }
        }
        if (args.length == 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("play") || sub.equals("target") || sub.equals("attach")) {
                return StringUtil.copyPartialMatches(args[2], pack.listModelIds(), new ArrayList<>());
            }
            if (sub.equals("state") || sub.equals("stop")) {
                return StringUtil.copyPartialMatches(args[2], pack.listAnimations(null), new ArrayList<>());
            }
        }
        return Collections.emptyList();
    }

    private static @Nullable Entity lookEntity(Player player, double range) {
        RayTraceResult hit = player.getWorld().rayTraceEntities(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                range,
                0.35D,
                entity -> entity != player && entity instanceof LivingEntity
        );
        return hit == null ? null : hit.getHitEntity();
    }

    private static @Nullable String nullIfBlank(@Nullable String value) {
        if (value == null || value.isBlank() || value.equalsIgnoreCase("all") || value.equals("-")) {
            return null;
        }
        return value;
    }

    private static @Nullable Entity resolveEntity(CommandSender sender, String token) {
        if (token.equalsIgnoreCase("@s") || token.equalsIgnoreCase("self")) {
            return sender instanceof Entity entity ? entity : null;
        }
        Player player = Bukkit.getPlayerExact(token);
        if (player != null) {
            return player;
        }
        try {
            UUID uuid = UUID.fromString(token);
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) {
                return entity;
            }
        } catch (IllegalArgumentException ignored) {
        }
        if (sender instanceof Player playerSender) {
            for (Entity nearby : playerSender.getNearbyEntities(8, 8, 8)) {
                if (nearby instanceof LivingEntity living && living.getUniqueId().toString().startsWith(token)) {
                    return living;
                }
            }
        }
        return null;
    }

    private static String describe(Entity entity) {
        if (entity instanceof Player player) {
            return player.getName();
        }
        return entity.getType().name() + " (" + entity.getUniqueId() + ")";
    }
}
