package com.manageros.ai.deterministic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Builds a short imperative task title from a Turkish delegation sentence, e.g.
 * "[EMPLOYEE_A] ithalat işlemleriyle ilgili cumaya kadar bitirmesi gereken bir görev verdim" →
 * "İthalat işlemlerini tamamla". It only rearranges words that are already in the sentence; when the sentence
 * does not follow a recognised pattern the cleaned sentence itself is used.
 */
public final class TaskTitle {

    private static final Locale TR = Locale.forLanguageTag("tr");
    private static final Pattern PERSON = Pattern.compile("\\[?\\b(?:EMPLOYEE_[A-Z]{1,3}|AMBIGUOUS_PERSON_\\d+)\\b]?(?:['’]\\p{L}+)?");
    /** Trailing words that carry no task content ("... gereken bir görev verdim", "... için süre verdim"). */
    private static final Set<String> FILLER = Set.of("gerekiyor", "gerek", "gerekli", "gereken", "lazim", "verdim",
            "verdik", "istedim", "istiyorum", "soyledim", "rica", "ettim", "gorev", "gorevi", "bir", "icin", "sure",
            "zaman", "olarak", "kadar", "bana", "lutfen", "gunu", "gunune", "gun", "de", "da", "ki", "is", "isi");
    /** Assignment verbs that say a task exists but not what it is. */
    private static final Set<String> ASSIGNMENT_WORDS = Set.of("olustur", "olusturun", "olusturdum", "ata", "atadim",
            "ver", "verin", "ac", "actim", "tanimla", "tanimladim", "gorevlendirdim", "yeni", "gorevini", "gorevler");
    private static final Set<String> DROP_ANYWHERE = Set.of("kadar", "gunu", "gunune", "lutfen", "bana");
    /** Verb stems that read better as a different imperative in a title. */
    private static final java.util.Map<String, String> STEM_ALIASES = java.util.Map.of("bitir", "tamamla");
    private static final String[] NOMINAL_VERB_SUFFIXES = {"masini", "mesini", "masi", "mesi", "mali", "meli"};
    private static final Set<String> IMPERATIVE_3P = Set.of("sin", "sun");
    /** Instrumental after a vowel ("işlemleri-yle"); the possessive vowel before it stays. */
    private static final String[] INSTRUMENTAL = {"yla", "yle"};

    /** A trailing clause that only states urgency (", konu çok acil ve kritik"); the priority carries it. */
    private static final Pattern PRIORITY_CLAUSE = Pattern.compile(
            "(?:[,;]\\s*(?:(?:bu\\s+)?(?:konu|iş|is|durum|mesele)\\s+)?|\\s(?:bu\\s+)?(?:konu|iş|is|durum|mesele)\\s+)"
                    + "(?:[çc]ok\\s+)?(?:acil|kritik|[öo]nemli)"
                    + "(?:\\s*(?:ve|,)\\s*(?:[çc]ok\\s+)?(?:acil|kritik|[öo]nemli))*(?:\\s+bir\\s+(?:konu|iş|is))?\\s*[.!]*\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** "son gün olarak", "son tarih", "teslim tarihi": they introduce the due date, which is removed separately. */
    private static final Pattern DEADLINE_PHRASE = Pattern.compile(
            "\\b(?:son\\s+(?:g[üu]n\\p{L}*|tarih\\p{L}*)|teslim\\s+tarih\\p{L}*)(?:\\s+olarak)?\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Words that say a task was handed over ("görev verdim", "atadım"). */
    private static final Set<String> HANDOVER = Set.of("gorev", "gorevi", "gorevini", "ata", "atadim", "atadik",
            "verdim", "verdik", "gorevlendirdim", "olustur", "olusturdum");
    /** Nominal forms of "etmek" in light verbs ("teslim etsin", "kontrol etmesi"). */
    private static final Set<String> ET_FORMS = Set.of("etsin", "etsinler", "etmesi", "etmesini", "etmeli", "etmeliler",
            "etmeleri", "etmelerini");
    /** "benim için", "bizim için": who benefits, not part of the task. */
    private static final Pattern FOR_ME = Pattern.compile("\\b(?:benim|bizim)\\s+i[çc]in\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private TaskTitle() {
    }

    /**
     * @param text   the sentence (pseudonymised)
     * @param ranges [start, end) ranges to remove first (due date and reminder expressions)
     */
    public static String from(String text, List<int[]> ranges) {
        String cleaned = remove(text, ranges);
        cleaned = PRIORITY_CLAUSE.matcher(cleaned).replaceFirst("");
        cleaned = DEADLINE_PHRASE.matcher(cleaned).replaceAll(" ");
        cleaned = dropTrailingDeadlineClauses(cleaned);
        cleaned = FOR_ME.matcher(cleaned).replaceAll(" ");
        cleaned = PERSON.matcher(cleaned).replaceAll(" ");
        cleaned = cleaned.replaceAll("[\"“”.,;:!?()]+", " ").replaceAll("\\s+", " ").strip();
        List<String> words = new ArrayList<>();
        for (String w : cleaned.split(" ")) {
            if (!w.isBlank() && !DROP_ANYWHERE.contains(Text.fold(w))) {
                words.add(w);
            }
        }
        String title = imperative(words);
        if (title == null) {
            title = topic(words);
            boolean handedOver = words.stream().anyMatch(w -> HANDOVER.contains(Text.fold(w)));
            if (!title.isBlank() && handedOver) {
                // "ithalat işlemleriyle ilgili bir görev verdim" → "İthalat işlemlerini tamamla": a task was handed
                // over and only its subject was named, so the title says to complete that subject.
                title = withObjectCase(title) + " tamamla";
            }
        }
        return Text.capitalize(title.strip());
    }

    private static String imperative(List<String> words) {
        int i = words.size() - 1;
        while (i >= 0 && FILLER.contains(Text.fold(words.get(i)))) {
            i--;
        }
        if (i <= 0) {
            return null;
        }
        boolean taskNoun = words.subList(i + 1, words.size()).stream()
                .anyMatch(w -> Set.of("gorev", "gorevi", "gorevini", "isi").contains(Text.fold(w)));
        String verb = words.get(i);
        String foldedVerb = Text.fold(verb);
        String stem = stem(verb);
        if (stem == null && taskNoun && foldedVerb.length() >= 5 && (foldedVerb.endsWith("ma") || foldedVerb.endsWith("me"))) {
            // "bitirme görevi", "hazırlama görevi" → "bitir", "hazırla"
            stem = verb.substring(0, verb.length() - 2);
        }
        int objectEnd = i;
        if (ET_FORMS.contains(foldedVerb) && i >= 2) {
            // Light verb: "raporu teslim etsin" → "Raporu teslim et".
            stem = words.get(i - 1) + " et";
            objectEnd = i - 1;
        }
        if (stem == null) {
            return null;
        }
        List<String> object = new ArrayList<>(words.subList(0, objectEnd));
        while (!object.isEmpty() && FILLER.contains(Text.fold(object.get(object.size() - 1)))) {
            object.remove(object.size() - 1);
        }
        object = objectPhrase(object);
        if (object.isEmpty()) {
            return null;
        }
        String folded = Text.fold(stem);
        String finalStem = STEM_ALIASES.getOrDefault(folded, stem.toLowerCase(TR));
        return String.join(" ", object) + " " + finalStem;
    }

    /**
     * Without a recognisable task verb, keeps only the topic: "ithalat işlemleriyle ilgili görev verdim" →
     * "ithalat işlemleri". A bare assignment ("bir görev oluştur") has no topic and yields "" so the manager is
     * asked for a title instead of getting an invented one.
     */
    private static String topic(List<String> words) {
        List<String> out = new ArrayList<>(words);
        while (!out.isEmpty()) {
            String last = Text.fold(out.get(out.size() - 1));
            if (FILLER.contains(last) || ASSIGNMENT_WORDS.contains(last)) {
                out.remove(out.size() - 1);
            } else {
                break;
            }
        }
        if (!out.isEmpty() && Set.of("ilgili", "hakkinda").contains(Text.fold(out.get(out.size() - 1)))) {
            out.remove(out.size() - 1);
            if (!out.isEmpty() && Text.fold(out.get(out.size() - 1)).equals("ile")) {
                out.remove(out.size() - 1);
            } else if (!out.isEmpty()) {
                String w = out.get(out.size() - 1);
                String fw = Text.fold(w);
                for (String suffix : INSTRUMENTAL) {
                    if (fw.endsWith(suffix) && fw.length() - suffix.length() >= 2) {
                        out.set(out.size() - 1, w.substring(0, w.length() - suffix.length()));
                        break;
                    }
                }
            }
        }
        while (!out.isEmpty() && FILLER.contains(Text.fold(out.get(0)))) {
            out.remove(0);
        }
        return String.join(" ", out);
    }

    /** Returns the verb stem of a nominalised or 3rd-person imperative verb, or null if it is not one. */
    static String stem(String word) {
        String f = Text.fold(word);
        for (String suffix : NOMINAL_VERB_SUFFIXES) {
            if (f.endsWith(suffix) && f.length() - suffix.length() >= 2) {
                return word.substring(0, word.length() - suffix.length());
            }
        }
        if (f.length() >= 6 && IMPERATIVE_3P.contains(f.substring(f.length() - 3))) {
            return word.substring(0, word.length() - 3);
        }
        return null;
    }

    /**
     * "... hazırlama görevi verdim, (cuma) günü bitirsin" → "... hazırlama görevi verdim": a trailing clause that
     * only restates the deadline must not supply the title's verb.
     */
    private static String dropTrailingDeadlineClauses(String text) {
        String out = text;
        while (true) {
            int comma = Math.max(out.lastIndexOf(','), out.lastIndexOf(';'));
            if (comma <= 0) {
                return out;
            }
            String tail = out.substring(comma + 1);
            String head = out.substring(0, comma);
            if (head.isBlank() || !(tail.isBlank() || CaptureContext.onlyRefersBack(Text.fold(tail)))) {
                return out;
            }
            out = head;
        }
    }

    /** Puts the last word of a topic in the accusative unless it already is ("raporunu", "analizini"). */
    private static String withObjectCase(String topic) {
        int space = topic.lastIndexOf(' ');
        String last = topic.substring(space + 1);
        String f = Text.fold(last);
        boolean accusative = f.length() >= 4 && f.matches(".*[ny][iu]$");
        return accusative ? topic : topic.substring(0, space + 1) + accusative(last);
    }

    /** "ithalat işlemleriyle ilgili" → "ithalat işlemlerini". */
    private static List<String> objectPhrase(List<String> words) {
        List<String> out = new ArrayList<>(words);
        if (out.isEmpty()) {
            return out;
        }
        String last = Text.fold(out.get(out.size() - 1));
        if (!last.equals("ilgili") && !last.equals("hakkinda")) {
            return out;
        }
        out.remove(out.size() - 1);
        if (!out.isEmpty() && Text.fold(out.get(out.size() - 1)).equals("ile")) {
            out.remove(out.size() - 1);
        } else if (!out.isEmpty()) {
            String w = out.get(out.size() - 1);
            String fw = Text.fold(w);
            for (String suffix : INSTRUMENTAL) {
                if (fw.endsWith(suffix) && fw.length() - suffix.length() >= 2) {
                    w = w.substring(0, w.length() - suffix.length());
                    break;
                }
            }
            out.set(out.size() - 1, w);
        }
        if (!out.isEmpty()) {
            out.set(out.size() - 1, accusative(out.get(out.size() - 1)));
        }
        return out;
    }

    /** Adds the Turkish accusative case with vowel harmony ("işlemleri" → "işlemlerini", "analiz" → "analizi"). */
    static String accusative(String word) {
        String lower = word.toLowerCase(TR);
        char vowel = harmony(lower);
        char lastChar = lower.charAt(lower.length() - 1);
        boolean endsWithVowel = "aeıioöuü".indexOf(lastChar) >= 0;
        if (!endsWithVowel) {
            return word + vowel;
        }
        // A final high vowel is almost always the 3rd-person possessive here ("işlemleri", "analizi") → "-ni".
        boolean possessive = "ıiuü".indexOf(lastChar) >= 0;
        return word + (possessive ? "n" : "y") + vowel;
    }

    private static char harmony(String lower) {
        for (int i = lower.length() - 1; i >= 0; i--) {
            switch (lower.charAt(i)) {
                case 'a', 'ı':
                    return 'ı';
                case 'e', 'i':
                    return 'i';
                case 'o', 'u':
                    return 'u';
                case 'ö', 'ü':
                    return 'ü';
                default:
                    break;
            }
        }
        return 'i';
    }

    private static String remove(String text, List<int[]> ranges) {
        StringBuilder sb = new StringBuilder(text);
        List<int[]> sorted = new ArrayList<>(ranges.stream().filter(r -> r != null && r[0] >= 0 && r[1] <= text.length() && r[0] < r[1]).toList());
        sorted.sort((a, b) -> Integer.compare(b[0], a[0]));
        int lastStart = Integer.MAX_VALUE;
        for (int[] r : sorted) {
            int end = Math.min(r[1], lastStart);
            if (r[0] < end) {
                sb.replace(r[0], end, " ");
                lastStart = r[0];
            }
        }
        return sb.toString();
    }
}
