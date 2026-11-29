package com.gathin.tvhome;

import android.content.res.Resources;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * A festive skin set by a theme's config.json: {@code festival} (or {@code seasonal_skin}), {@code festival_until},
 * {@code greeting} and {@code accent_color}. While it is active the pills get festive icons (a diya for the
 * network, a bell for Inputs, a marigold for Settings; for {@code halloween} a jack-o'-lantern, a bat and a
 * ghost), the greeting is replaced and the focus glow takes the accent colour. It switches itself off after
 * {@code festival_until}, so nobody has to remember to undo it.
 */
final class Festival {

    static final Festival NONE = new Festival("", null, "", 0);

    /** The Christmas skin (tvhome fork): only the accent and, from Christmas Eve, the greeting; no icons swapped. */
    static final String CHRISTMAS = "christmas";

    /** Christmas red, its accent when the theme names no colour. */
    static final int CHRISTMAS_RED = 0xFFE5534B;

    /** Warm diya gold, the accent when a theme names a festival but no colour. */
    static final int DEFAULT_ACCENT = 0xFFFFB23C;

    /** The festival with its own skin (jack-o'-lantern, bat, ghost, bats on the first Home) instead of the diya's. */
    static final String HALLOWEEN = "halloween";

    /** Pumpkin orange, Halloween's accent when the theme names no colour. */
    static final int PUMPKIN = 0xFFFF7A1A;

    /** Lower-case festival name, or "" for none. */
    final String name;
    /** Last day the skin shows, inclusive; null for no end date. */
    final LocalDate until;
    /** Text that replaces the time-of-day greeting; "" uses the festival's own default. */
    final String greeting;
    /** Focus glow colour as 0xAARRGGBB, or 0 for {@link #DEFAULT_ACCENT}. */
    final int accent;
    /** First day the skin shows, inclusive; null for straight away. Set only by {@link #auto}. */
    LocalDate from;
    /** Chosen by the date (auto_seasons) rather than named by the theme. */
    boolean auto;

    private Festival(String name, LocalDate until, String greeting, int accent) {
        this.name = name;
        this.until = until;
        this.greeting = greeting;
        this.accent = accent;
    }

    /**
     * Builds the skin from raw config values. Anything malformed turns the skin off rather than leaving a
     * festival on the screen forever: an unreadable end date or an empty name gives {@link #NONE}.
     */
    static Festival parse(String name, String until, String greeting, String accent) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (n.isEmpty() || n.length() > 40) return NONE;
        LocalDate end = null;
        if (until != null && !until.trim().isEmpty()) {
            try {
                end = LocalDate.parse(until.trim());
            } catch (DateTimeParseException e) {
                return NONE;
            }
        }
        String g = greeting == null ? "" : Cards.cleanLabel(greeting, "");
        return new Festival(n, end, g, parseColor(accent));
    }

    /** Whether the skin shows today. */
    boolean active(LocalDate today) {
        return !name.isEmpty() && (from == null || !today.isBefore(from)) && (until == null || !today.isAfter(until));
    }

    /**
     * tvhome fork (theme key auto_seasons): the season showing today or coming next, so the skin switches itself on
     * and off around the dates. Halloween from 20 to 31 October, Christmas from 1 to 26 December.
     */
    static Festival auto(LocalDate today) {
        int y = today.getYear();
        LocalDate[][] windows = {
                {LocalDate.of(y, 10, 20), LocalDate.of(y, 10, 31)},
                {LocalDate.of(y, 12, 1), LocalDate.of(y, 12, 26)},
                {LocalDate.of(y + 1, 10, 20), LocalDate.of(y + 1, 10, 31)},
        };
        String[] names = {HALLOWEEN, CHRISTMAS, HALLOWEEN};
        for (int i = 0; i < windows.length; i++) {
            if (today.isAfter(windows[i][1])) continue;
            Festival f = new Festival(names[i], windows[i][1], "", 0);
            f.from = windows[i][0];
            f.auto = true;
            return f;
        }
        return NONE;
    }

    boolean isChristmas() {
        return CHRISTMAS.equals(name);
    }

    /** The greeting to show while active, or "" to keep the normal time-of-day greeting. */
    String greetingText(Resources res) {
        return greetingText(res, LocalDate.now());
    }

    String greetingText(Resources res, LocalDate today) {
        if (!greeting.isEmpty()) return greeting;
        // A season chosen by the date keeps the time-of-day greeting until the day itself.
        if (auto && isHalloween() && today.getDayOfMonth() != 31) return "";
        if (isChristmas()) {
            return today.getMonthValue() == 12 && today.getDayOfMonth() >= 24 || !auto
                    ? res.getString(R.string.festival_christmas_greeting) : "";
        }
        switch (name) {
            case "dussehra":
                return res.getString(R.string.festival_dussehra_greeting);
            case "diwali":
                return res.getString(R.string.festival_diwali_greeting);
            case HALLOWEEN:
                return res.getString(R.string.festival_halloween_greeting);
            default:
                return "";
        }
    }

    int accentColor() {
        if (accent != 0) return accent;
        return isHalloween() ? PUMPKIN : isChristmas() ? CHRISTMAS_RED : DEFAULT_ACCENT;
    }

    /** Whether this is the Halloween skin rather than the diya, bell and marigold. */
    boolean isHalloween() {
        return HALLOWEEN.equals(name);
    }

    /** {@code #RRGGBB} to an opaque colour, anything else to 0. */
    static int parseColor(String s) {
        if (s == null) return 0;
        String t = s.trim();
        if (!t.matches("#[0-9A-Fa-f]{6}")) return 0;
        return 0xFF000000 | Integer.parseInt(t.substring(1), 16);
    }
}
