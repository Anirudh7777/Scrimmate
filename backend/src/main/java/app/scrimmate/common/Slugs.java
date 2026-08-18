package app.scrimmate.common;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Slug normalisation — the first line of defence against catalog fragmentation.
 *
 * <p>"Foot Ball", "FOOTBALL", "  football  " and "Fóotball" must all collapse
 * to the same slug, so an exact-match lookup catches them before we ever reach
 * the fuzzy check or bother an admin.
 */
public final class Slugs {

    private Slugs() {}

    public static String slugify(String input) {
        if (input == null) {
            return "";
        }
        // Decompose accents (é -> e + combining acute) then strip the marks,
        // so "fútbol" and "futbol" normalise identically.
        String normalized = Normalizer.normalize(input.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");

        return normalized.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")   // any run of non-alphanumerics -> single hyphen
                .replaceAll("^-+|-+$", "");       // trim leading/trailing hyphens
    }

    /** Human-facing display name: trimmed, collapsed whitespace, title-cased. */
    public static String cleanDisplayName(String input) {
        if (input == null) {
            return "";
        }
        String collapsed = input.trim().replaceAll("\\s+", " ");
        if (collapsed.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(collapsed.length());
        boolean capitalizeNext = true;
        for (char c : collapsed.toCharArray()) {
            if (capitalizeNext && Character.isLetter(c)) {
                sb.append(Character.toUpperCase(c));
                capitalizeNext = false;
            } else {
                sb.append(Character.toLowerCase(c));
            }
            if (c == ' ' || c == '-' || c == '/') {
                capitalizeNext = true;
            }
        }
        return sb.toString();
    }
}
