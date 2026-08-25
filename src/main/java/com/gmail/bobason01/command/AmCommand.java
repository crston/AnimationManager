package com.gmail.bobason01.command;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.gmail.bobason01.pack.PackService;
import com.gmail.bobason01.runtime.AnimEngine;
import com.gmail.bobason01.util.AnimRef;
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
            "play", "repeat", "other", "target", "list", "stop", "clear", "info", "reload"
    );

    private final AnimationManagerPlugin plugin;

    public AmCommand(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            sender.sendMessage("§e/am <play|repeat|other|target|list|stop|clear|info|reload>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        PackService pack = plugin.getPackService();
        AnimEngine engine = plugin.getAnimEngine();
        return switch (sub) {
            case "reload" -> {
                if (!sender.hasPermission("animationmanager.admin")) {
                    sender.sendMessage("§cNo permission.");
                    yield true;
                }
                plugin.reloadPlugin();
                sender.sendMessage("§aReloaded. Pack models: §f" + pack.listModelIds().size());
                yield true;
            }
            case "list" -> {
                Map<String, Set<String>> models = pack.snapshot();
                if (models.isEmpty()) {
                    sender.sendMessage("§cPack empty. Put .bbmodel in:");
                    sender.sendMessage("§7" + pack.getPackDir());
                    yield true;
                }
                sender.sendMessage("§6Pack models (§f" + models.size() + "§6):");
                models.forEach((id, anims) -> sender.sendMessage(" §e" + id + " §8→ §f" + String.join(", ", anims)));
                yield true;
            }
            case "play" -> {
                if (args.length < 2) {
                    sender.sendMessage("§e/am play [player] <model.anim|anim>");
                    yield true;
                }
                Entity target;
                AnimRef ref;
                if (args.length >= 3) {
                    Entity named = resolveEntity(sender, args[1]);
                    if (named != null) {
                        target = named;
                        ref = AnimRef.parse(args[2]);
                    } else if (sender instanceof Player player) {
                        target = player;
                        ref = AnimRef.parse(args[1]);
                    } else {
                        sender.sendMessage("§cPlayer not found: " + args[1]);
                        yield true;
                    }
                } else if (sender instanceof Player player) {
                    target = player;
                    ref = AnimRef.parse(args[1]);
                } else {
                    sender.sendMessage("§cConsole: /am play <player> <model.anim>");
                    yield true;
                }
                yield play(target, ref, false);
            }
            case "repeat" -> {
                if (args.length < 2) {
                    sender.sendMessage("§e/am repeat [player] <model.anim|anim>");
                    yield true;
                }
                Entity target;
                AnimRef ref;
                if (args.length >= 3) {
                    Entity named = resolveEntity(sender, args[1]);
                    if (named != null) {
                        target = named;
                        ref = AnimRef.parse(args[2]);
                    } else if (sender instanceof Player player) {
                        target = player;
                        ref = AnimRef.parse(args[1]);
                    } else {
                        sender.sendMessage("§cPlayer not found: " + args[1]);
                        yield true;
                    }
                } else if (sender instanceof Player player) {
                    target = player;
                    ref = AnimRef.parse(args[1]);
                } else {
                    sender.sendMessage("§cConsole: /am repeat <player> <model.anim>");
                    yield true;
                }
                yield play(target, ref, true);
            }
            case "other" -> {
                if (args.length < 3) {
                    sender.sendMessage("§e/am other <player> <model.anim|anim>");
                    yield true;
                }
                Entity target = resolveEntity(sender, args[1]);
                if (target == null) {
                    sender.sendMessage("§cPlayer not found.");
                    yield true;
                }
                yield play(target, AnimRef.parse(args[2]), false);
            }
            case "target" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cPlayers only.");
                    yield true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§e/am target <model.anim|anim>");
                    yield true;
                }
                Entity looked = lookEntity(player, pack.getLookRange());
                if (looked == null) {
                    sender.sendMessage("§cNo entity in front (range " + pack.getLookRange() + ").");
                    yield true;
                }
                yield play(looked, AnimRef.parse(args[1]), false);
            }
            case "stop", "clear" -> {
                Entity target = args.length >= 2 ? resolveEntity(sender, args[1]) : (sender instanceof Entity e ? e : null);
                if (target == null) {
                    sender.sendMessage("§cEntity not found.");
                    yield true;
                }
                engine.stop(target);
                yield true;
            }
            case "info" -> {
                Entity target = args.length >= 2 ? resolveEntity(sender, args[1]) : (sender instanceof Entity e ? e : null);
                if (target == null) {
                    sender.sendMessage("§cEntity not found.");
                    yield true;
                }
                if (!engine.isPlaying(target)) {
                    sender.sendMessage("§7No animation on §f" + describe(target));
                    yield true;
                }
                sender.sendMessage("§6Playing §f" + engine.playingModel(target) + "." + engine.playingClip(target)
                        + " §7on §f" + describe(target)
                        + " §8(본 " + engine.playingBones(target)
                        + ", " + String.format("%.1f", engine.playingTicks(target) / 20.0) + "초)");
                yield true;
            }
            default -> {
                sender.sendMessage("§e/am <play|repeat|other|target|list|stop|clear|info|reload>");
                yield true;
            }
        };
    }

    private boolean play(Entity target, AnimRef ref, boolean repeat) {
        if (repeat) {
            plugin.getAnimEngine().playRepeating(target, ref);
        } else {
            plugin.getAnimEngine().play(target, ref);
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
            if (sub.equals("play") || sub.equals("repeat") || sub.equals("target")) {
                // Only "model.anim" suggestions - a bare "hello" (from
                // pack.listAnimations(null)) doesn't say which .bbmodel it comes from,
                // and is exactly the ambiguous form that ended up copy-pasted into
                // MythicMobs configs as "am{m=hello}" with no model qualifier.
                List<String> hints = new ArrayList<>();
                for (String id : pack.listModelIds()) {
                    for (String anim : pack.listAnimations(id)) {
                        hints.add(id + "." + anim);
                    }
                }
                if (sub.equals("play") || sub.equals("repeat")) {
                    for (Player player : Bukkit.getOnlinePlayers()) {
                        hints.add(player.getName());
                    }
                }
                return StringUtil.copyPartialMatches(args[1], hints, new ArrayList<>());
            }
            if (sub.equals("other") || sub.equals("stop") || sub.equals("clear") || sub.equals("info")) {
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
            if (sub.equals("play") || sub.equals("repeat") || sub.equals("other")) {
                List<String> hints = new ArrayList<>();
                for (String id : pack.listModelIds()) {
                    for (String anim : pack.listAnimations(id)) {
                        hints.add(id + "." + anim);
                    }
                }
                return StringUtil.copyPartialMatches(args[2], hints, new ArrayList<>());
            }
        }
        return Collections.emptyList();
    }

    private static @Nullable Entity lookEntity(Player player, double range) {
        RayTraceResult hit = player.getWorld().rayTraceEntities(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                range,
                1.0D,
                entity -> entity != player
                        && entity instanceof LivingEntity
                        && !entity.getScoreboardTags().contains("am_limb")
                        && !entity.getScoreboardTags().contains("am_name")
        );
        return hit == null ? null : hit.getHitEntity();
    }

    private static String describe(Entity entity) {
        String name = entity instanceof Player player ? player.getName() : entity.getName();
        return name + " §8(" + entity.getType() + ")";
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
            return Bukkit.getEntity(UUID.fromString(token));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
