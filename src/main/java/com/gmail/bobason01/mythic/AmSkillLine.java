package com.gmail.bobason01.mythic;

import com.gmail.bobason01.util.AnimRef;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AmSkillLine {

    // \b is required on BOTH sides of the alternation, not just before it. Without a
    // trailing \b, "am" alone happily matches as a prefix of any longer word that
    // starts right after a delimiter - e.g. "damage{amount=5}" or
    // "potion{type=x;amplifier=1}" both have "am" starting a boundary-preceded word
    // ("amount", "amplifier"), which are extremely common MythicMobs mechanic keys
    // completely unrelated to this plugin. That silently produced a bogus, fully
    // empty AmSkillLine (model="" animation="") for any mob using them, which then
    // got treated as a spawn-trigger and replayed by MythicBridge's poll fallback on
    // every Mythic reload - "Play failed: missing model/animation" for a random
    // unrelated entity. Regex alternation backtracks fine with the trailing \b in
    // place (e.g. "amanim{...}" still resolves to the full "amanim" alternative once
    // the bare "am" alternative fails the boundary check), so this only removes the
    // false positives, it does not break any real mechanic name.
    private static final Pattern MECHANIC = Pattern.compile(
            "(?i)\\b(am|amanim|amstate|am_state)\\b\\s*\\{([^}]*)}"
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
        // When only "m=" is given (no separate "s="/"a="), its value may itself be a
        // combined "model.anim" string (e.g. m=samus_emotes.hello) - that MUST go
        // through AnimRef.parse() so the dot gets split into model+animation. Treating
        // it as a literal model id with an empty animation (the old behavior here)
        // silently produced an AnimRef that could never match a real clip, which is
        // why "am{m=samus_emotes.hello}" lines never played anything.
        AnimRef ref = anim.isBlank() ? AnimRef.parse(model) : AnimRef.of(blankToNull(model), anim);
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

    /**
     * True when the line already has an explicit Mythic trigger that Mythic itself
     * reliably dispatches through {@code AmMechanic.cast()} - so the spawn-time
     * fallback in MythicBridge (which re-plays "am{}" lines on a slow poll to cover
     * mobs where Mythic never executes the custom mechanic at all) must NOT also
     * treat it as a spawn trigger. Without "~ontimer" here, a line like
     * "am{m=x.hello} ~onTimer:160" got replayed every ~2s by the poll fallback on
     * top of Mythic's own 160-tick timer, fighting each other and constantly
     * restarting the animation instead of letting it repeat on its configured cadence.
     */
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
                || lower.contains("~onplayerattack")
                || lower.contains("~ontimer");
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
