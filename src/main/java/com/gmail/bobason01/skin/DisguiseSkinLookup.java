package com.gmail.bobason01.skin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Collection;
import java.util.UUID;

/**
 * Reads the visible player skin from LibsDisguises without a compile-time dependency.
 */
final class DisguiseSkinLookup {

    private static boolean checked;
    private static boolean available;
    private static java.lang.reflect.Method getDisguise;

    private DisguiseSkinLookup() {
    }

    static void reset() {
        checked = false;
        available = false;
        getDisguise = null;
    }

    static @Nullable Hit find(Entity entity) {
        if (checked && !available) {
            return null;
        }
        Plugin ld = Bukkit.getPluginManager().getPlugin("LibsDisguises");
        if (ld == null || !ld.isEnabled()) {
            checked = true;
            available = false;
            return null;
        }
        checked = true;
        available = true;
        try {
            if (getDisguise == null) {
                Class<?> api = Class.forName("me.libraryaddict.disguise.DisguiseAPI");
                getDisguise = api.getMethod("getDisguise", Entity.class);
            }
            Object disguise = getDisguise.invoke(null, entity);
            if (disguise == null) {
                return null;
            }
            Object playerFlag = invoke(disguise, "isPlayerDisguise");
            if (playerFlag instanceof Boolean enabled && !enabled) {
                return null;
            }
            Hit profile = fromUserProfile(invoke(disguise, "getUserProfile"));
            if (profile != null) {
                return profile;
            }
            Hit skin = fromToken((String) invoke(disguise, "getSkin"), ld);
            if (skin != null) {
                return skin;
            }
            String name = (String) invoke(disguise, "getName");
            if (isPlayerName(name)) {
                return Hit.remote("ld-name:" + name, "https://minotar.net/skin/" + name, false);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static @Nullable Hit fromUserProfile(Object profile) {
        if (profile == null) {
            return null;
        }
        try {
            Object props = firstNonNull(
                    invoke(profile, "getTextureProperties"),
                    invoke(profile, "getTextures"),
                    invoke(profile, "textureProperties")
            );
            if (props instanceof Collection<?> list) {
                for (Object property : list) {
                    String name = stringOf(property, "getName", "name");
                    if (name != null && !"textures".equalsIgnoreCase(name)) {
                        continue;
                    }
                    String value = stringOf(property, "getValue", "value");
                    Hit decoded = decodeTextures(value);
                    if (decoded != null) {
                        return decoded;
                    }
                }
            }
            String name = stringOf(profile, "getName", "getProfileName", "name");
            if (isPlayerName(name)) {
                return Hit.remote("ld-profile:" + name, "https://minotar.net/skin/" + name, false);
            }
            Object uuidObj = firstNonNull(invoke(profile, "getUUID"), invoke(profile, "getId"), invoke(profile, "uuid"));
            if (uuidObj instanceof UUID uuid) {
                String raw = uuid.toString().replace("-", "");
                return Hit.remote("ld-uuid:" + raw, "https://crafatar.com/skins/" + raw, false);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static @Nullable Hit fromToken(String token, Plugin ld) {
        if (token == null || token.isBlank()) {
            return null;
        }
        if (token.startsWith("http://") || token.startsWith("https://")) {
            return Hit.remote("ld-url:" + token, token, false);
        }
        Path skins = ld.getDataFolder().toPath().resolve("Skins");
        String[] names = {token, token + ".png", token + ".PNG"};
        for (String name : names) {
            Path file = skins.resolve(name);
            if (Files.isRegularFile(file)) {
                return Hit.file("ld-file:" + file.toAbsolutePath(), file, false);
            }
        }
        if (isPlayerName(token)) {
            return Hit.remote("ld-skin:" + token, "https://minotar.net/skin/" + token, false);
        }
        return null;
    }

    private static @Nullable Hit decodeTextures(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonObject textures = root.getAsJsonObject("textures");
            if (textures == null || !textures.has("SKIN")) {
                return null;
            }
            JsonObject skin = textures.getAsJsonObject("SKIN");
            String url = skin.get("url").getAsString();
            boolean slim = false;
            if (skin.has("metadata")) {
                JsonObject meta = skin.getAsJsonObject("metadata");
                slim = meta.has("model") && "slim".equalsIgnoreCase(meta.get("model").getAsString());
            }
            return Hit.remote("ld-tex:" + url, url, slim);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isPlayerName(String name) {
        return name != null && !name.isBlank() && name.length() <= 16 && name.indexOf('§') < 0 && name.indexOf('&') < 0;
    }

    private static @Nullable Object invoke(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static @Nullable String stringOf(Object target, String... methods) {
        for (String method : methods) {
            Object value = invoke(target, method);
            if (value instanceof String text && !text.isBlank()) {
                return text;
            }
        }
        return null;
    }

    private static @Nullable Object firstNonNull(Object... values) {
        for (Object value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    record Hit(String key, @Nullable String url, @Nullable Path file, boolean slim) {
        static Hit remote(String key, String url, boolean slim) {
            return new Hit(key, url, null, slim);
        }

        static Hit file(String key, Path file, boolean slim) {
            return new Hit(key, null, file, slim);
        }
    }
}
