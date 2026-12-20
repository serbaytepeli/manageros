package com.manageros.ai.deterministic;

import com.manageros.ai.api.Contracts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds the open follow-up a note refers to ("Lisans yenileme onayı tamamlandı") by comparing word stems.
 * Turkish words carry suffixes, so words are compared by their first five letters ("işlemleri" ≈ "işlemlerini").
 * The result is either one clear match, several candidates for the manager to choose from, or nothing.
 */
public final class FollowUpMatcher {

    public record Match(String key, List<String> candidates) {

        public boolean found() {
            return key != null;
        }

        public boolean ambiguous() {
            return key == null && candidates.size() > 1;
        }
    }

    private static final Pattern PERSON = Pattern.compile("\\[?\\b(?:EMPLOYEE_[A-Z]{1,3}|AMBIGUOUS_PERSON_\\d+)\\b]?");
    private static final int STEM = 5;
    /** Words that describe the operation rather than the task ("görevini pazartesiye ötele", "tamamlandı"). */
    private static final Set<String> IGNORED = Set.of("gorev", "takip", "konus", "tamam", "bitti", "bitir", "halle",
            "kapan", "kapat", "cozul", "yapil", "otele", "erte", "ertel", "kaydi", "uzat", "sonra", "kadar", "bugun",
            "yarin", "bunu", "icin", "olan", "ile", "ilgi", "done", "compl", "finis", "close", "postp", "resch", "push",
            "move", "task", "the", "and", "has", "been", "was", "pazar", "sali", "carsa", "perse", "cuma", "cumar", "hafta",
            "gunu");

    private FollowUpMatcher() {
    }

    public static Match match(String sentence, String employeeAlias, List<Contracts.FollowUpRef> refs) {
        Set<String> words = stems(PERSON.matcher(sentence).replaceAll(" "));
        record Scored(String key, double score) {
        }
        List<Scored> scored = new ArrayList<>();
        for (Contracts.FollowUpRef ref : refs) {
            if (employeeAlias != null && ref.employeeAlias() != null && !employeeAlias.equals(ref.employeeAlias())) {
                continue; // "Ahmet'in ... görevi" never matches someone else's follow-up
            }
            Set<String> target = stems(PERSON.matcher(ref.title() == null ? "" : ref.title()).replaceAll(" "));
            if (target.isEmpty()) {
                continue;
            }
            long common = target.stream().filter(words::contains).count();
            if (common == 0) {
                continue;
            }
            double score = (double) common / target.size();
            if (score < 0.5 && common < 2) {
                continue;
            }
            if (employeeAlias != null && employeeAlias.equals(ref.employeeAlias())) {
                score += 0.3;
            }
            scored.add(new Scored(ref.key(), score));
        }
        if (scored.isEmpty()) {
            return new Match(null, List.of());
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        if (scored.size() == 1 || scored.get(0).score() - scored.get(1).score() >= 0.15) {
            return new Match(scored.get(0).key(), List.of());
        }
        double best = scored.get(0).score();
        return new Match(null, scored.stream().filter(s -> best - s.score() < 0.15).limit(3).map(Scored::key).toList());
    }

    static Set<String> stems(String text) {
        Set<String> out = new LinkedHashSet<>();
        for (String w : Text.fold(text).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() < 3) {
                continue;
            }
            String stem = w.length() > STEM ? w.substring(0, STEM) : w;
            if (!IGNORED.contains(stem) && !IGNORED.contains(w)) {
                out.add(stem);
            }
        }
        return out;
    }
}
