package com.gmail.bobason01.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Compact animation reference. {@code samus.hello} → model {@code samus}, clip {@code hello}.
 */
public final class AnimRef {

    private final @Nullable String model;
    private final @NotNull String animation;

    private AnimRef(@Nullable String model, @NotNull String animation) {
        this.model = internOrNull(model);
        this.animation = animation.toLowerCase(Locale.ROOT).intern();
    }

    public static @NotNull AnimRef parse(@NotNull String raw) {
        String token = raw.trim();
        int colon = token.indexOf(':');
        if (colon > 0 && colon < token.length() - 1) {
            return new AnimRef(token.substring(0, colon), token.substring(colon + 1));
        }
        int dot = token.indexOf('.');
        if (dot > 0 && dot < token.length() - 1) {
            return new AnimRef(token.substring(0, dot), token.substring(dot + 1));
        }
        return new AnimRef(null, token);
    }

    public static @NotNull AnimRef of(@Nullable String model, @NotNull String animation) {
        return new AnimRef(model, animation);
    }

    public @Nullable String model() {
        return model;
    }

    public @NotNull String animation() {
        return animation;
    }

    public @NotNull String display() {
        return model == null ? animation : model + '.' + animation;
    }

    private static @Nullable String internOrNull(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.intern();
    }
}
