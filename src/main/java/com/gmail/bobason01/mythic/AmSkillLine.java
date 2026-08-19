package com.gmail.bobason01.mythic;

import com.gmail.bobason01.util.AnimRef;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AmSkillLine {

    private static final Pattern MECHANIC = Pattern.compile(
            "(?i)\\b(am|amanim|amstate|am_state)\\s*(?:\\{([^}]*)})?"
    );
    private static final Pattern TIMER = Pattern.compile("(?i)~onTimer:(\\d+)");
    private static final Pattern SKILL_NAME = Pattern.compile("(?i)\\bskill\\s*\\{([^}]*)}");

    final AnimRef ref;
    final double speed;
    final boolean hide;
    final boolean remove;
    final int period;
    final boolean spawnTrigger;

    private AmSkillLine(AnimRef ref, double speed, boolean hide, boolean remove, int period, boolean spawnTrigger) {
        this.ref = ref;
        this.speed = speed;
        this.hide = hide;
        this.remove = remove;
        this.period = period;
        this.spawnTrigger = spawnTrigger;
    }

    static @Nullable AmSkillLine parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Matcher matcher = MECHANIC.matcher(raw);
        if (!matcher.find()) {
            return null;
        }
        String body = matcher.group(2) == null ? "" : matcher.group(2);
        String model = "";
        String anim = "";
        double speed = Double.NaN;
        boolean hide = true;
        boolean remove = false;
        int period = 0;
        for (String part : body.split("[;,]")) {
            String token = part.trim();
            if (token.isEmpty()) {
                continue;
            }
            int eq = token.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = token.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String value = token.substring(eq + 1).trim();
            switch (key) {
                case "m", "model", "mid", "modelid" -> model = value;
                case "s", "state", "a", "animation", "anim" -> anim = value;
                case "speed", "sp" -> speed = parseDouble(value, Double.NaN);
                case "hide", "h", "hidebase" -> hide = value.isBlank() || Boolean.parseBoolean(value);
                case "remove", "r", "stop" -> remove = Boolean.parseBoolean(value);
                case "period", "p", "repeat" -> period = (int) parseDouble(value, 0);
                default -> {
                }
            }
        }
        AnimRef ref;
        if (!model.isBlank() && anim.isBlank()) {
            ref = AnimRef.of(model, "");
        } else if (anim.isBlank()) {
            ref = AnimRef.parse(model);
        } else {
            ref = AnimRef.of(blankToNull(model), anim);
        }
        Matcher timer = TIMER.matcher(raw);
        if (period <= 0 && timer.find()) {
            period = Integer.parseInt(timer.group(1));
        }
        boolean spawnTrigger = !hasCombatTrigger(raw);
        return new AmSkillLine(ref, speed, hide, remove, period, spawnTrigger);
    }

    static @Nullable String metaSkillName(String raw) {
        Matcher matcher = SKILL_NAME.matcher(raw == null ? "" : raw);
        if (!matcher.find()) {
            return null;
        }
        String body = matcher.group(1);
        for (String part : body.split("[;,]")) {
            String token = part.trim();
            int eq = token.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = token.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String value = token.substring(eq + 1).trim();
            if (key.equals("s") || key.equals("skill") || key.equals("name") || key.equals("n")) {
                return value;
            }
        }
        return null;
    }

    private static boolean hasCombatTrigger(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        return lower.contains("~ondamaged")
                || lower.contains("~onattack")
                || lower.contains("~oncombat")
                || lower.contains("~ondeath")
                || lower.contains("~onkill")
                || lower.contains("~oninteract")
                || lower.contains("~onsignal")
                || lower.contains("~onentercombat")
                || lower.contains("~onplayerattack");
    }

    private static double parseDouble(String raw, double fallback) {
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static @Nullable String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
