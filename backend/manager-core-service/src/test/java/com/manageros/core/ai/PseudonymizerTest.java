package com.manageros.core.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.manageros.core.team.TeamMember;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PseudonymizerTest {

    private static TeamMember member(String first, String last, String display) {
        TeamMember m = new TeamMember(UUID.randomUUID());
        m.setFirstName(first);
        m.setLastName(last);
        m.setDisplayName(display);
        m.setRole(TeamMember.Role.SOFTWARE_DEVELOPER);
        return m;
    }

    private final TeamMember ahmet = member("Ahmet", "Yılmaz", null);
    private final TeamMember ayse1 = member("Ayşe", "Demir", null);
    private final TeamMember ayse2 = member("Ayşe", "Kaya", null);
    private final TeamMember ali = member("Ali", "Can", "Alican");
    private final Pseudonymizer p = new Pseudonymizer(List.of(ahmet, ayse1, ayse2, ali));

    @Test
    void replacesFullAndUniqueFirstNamesWithAliases() {
        String out = p.pseudonymize("Ahmet Yılmaz sunumu yaptı, ahmet'e teşekkür ettim.");
        assertThat(out).doesNotContainIgnoringCase("ahmet").doesNotContain("Yılmaz");
        assertThat(out).contains("EMPLOYEE_A");
    }

    @Test
    void fullNameDisambiguatesSharedFirstName() {
        String out = p.pseudonymize("Ayşe Kaya raporu bitirdi.");
        assertThat(out).contains(p.aliasOf(ayse2.getId())).doesNotContain("AMBIGUOUS");
    }

    @Test
    void sharedFirstNameBecomesAmbiguousToken() {
        String out = p.pseudonymize("Ayşe'nin sunumu güzeldi.");
        assertThat(out).contains("AMBIGUOUS_PERSON_1").doesNotContain("Ayşe");
        assertThat(p.ambiguousCandidates("AMBIGUOUS_PERSON_1")).containsExactlyInAnyOrder(ayse1.getId(), ayse2.getId());
    }

    @Test
    void doesNotReplaceInsideOtherWords() {
        assertThat(p.pseudonymize("Alinan karar netti.")).isEqualTo("Alinan karar netti.");
    }

    @Test
    void reidentifyIsTokenExact() {
        String aliasA = p.aliasOf(ahmet.getId());
        assertThat(p.reidentify("[" + aliasA + "] ve EMPLOYEE_ZZ")).isEqualTo("Ahmet Yılmaz ve EMPLOYEE_ZZ");
        assertThat(p.memberFor(aliasA)).isEqualTo(ahmet.getId());
        assertThat(p.memberFor("EMPLOYEE_ZZ")).isNull();
    }

    @Test
    void roundTripRestoresDisplayName() {
        String out = p.reidentify(p.pseudonymize("Alican toplantıya katıldı."));
        assertThat(out).contains(ali.preferredName());
    }

    @Test
    void aliasesBeyondTwentySixUseTwoLetters() {
        List<TeamMember> many = new java.util.ArrayList<>();
        for (int i = 0; i < 30; i++) {
            many.add(member("Kisi" + i, "Soyad" + i, null));
        }
        Pseudonymizer big = new Pseudonymizer(many);
        assertThat(big.aliases().keySet()).doesNotHaveDuplicates().hasSize(30);
        assertThat(big.reidentify(big.pseudonymize("Kisi27 geldi."))).isEqualTo(many.get(27).preferredName() + " geldi.");
    }
}
