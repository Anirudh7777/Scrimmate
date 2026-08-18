package app.scrimmate;

import app.scrimmate.common.Slugs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Layer 1 of the dedup funnel. If slugification is wrong, every downstream
 * defence is doing extra work for no reason.
 */
class SlugsTest {

    @ParameterizedTest
    @CsvSource({
            "Football,               football",
            "'  Football  ',         football",
            "FOOTBALL,               football",
            "Foot Ball,              foot-ball",
            "Foot  Ball,             foot-ball",
            "foot-ball,              foot-ball",
            "Fútbol,                 futbol",
            "Ultimate Frisbee,       ultimate-frisbee",
            "5-a-side,               5-a-side",
            "'Table  Tennis!!',      table-tennis",
            "'--Football--',         football",
            "Beach Volleyball,       beach-volleyball",
    })
    @DisplayName("collapses spacing, case and accents to one canonical slug")
    void slugify(String input, String expected) {
        assertThat(Slugs.slugify(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "football,        Football",
            "'foot ball',     Foot Ball",
            "'  ULTIMATE  ',  Ultimate",
            "'table tennis',  Table Tennis",
    })
    @DisplayName("cleans display names without mangling them")
    void cleanDisplayName(String input, String expected) {
        assertThat(Slugs.cleanDisplayName(input)).isEqualTo(expected);
    }

    @org.junit.jupiter.api.Test
    @DisplayName("handles null and empty input without throwing")
    void handlesEmpty() {
        assertThat(Slugs.slugify(null)).isEmpty();
        assertThat(Slugs.slugify("")).isEmpty();
        assertThat(Slugs.slugify("!!!")).isEmpty();
        assertThat(Slugs.cleanDisplayName(null)).isEmpty();
    }

    @org.junit.jupiter.api.Test
    @DisplayName("the variants that motivated this all collapse together")
    void knownVariantsCollapse() {
        String canonical = Slugs.slugify("Football");
        assertThat(Slugs.slugify("FOOTBALL")).isEqualTo(canonical);
        assertThat(Slugs.slugify("football ")).isEqualTo(canonical);
        assertThat(Slugs.slugify(" Football")).isEqualTo(canonical);
        // "Foot Ball" does NOT collapse here — that's what pg_trgm is for.
        assertThat(Slugs.slugify("Foot Ball")).isNotEqualTo(canonical);
    }
}
