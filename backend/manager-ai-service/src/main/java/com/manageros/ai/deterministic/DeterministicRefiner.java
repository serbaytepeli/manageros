package com.manageros.ai.deterministic;

import com.manageros.ai.error.AiServiceException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * Rule-based Communication Coach. It performs conservative, explainable edits (filler removal, wording
 * substitutions, restructuring). Translation needs a language model and is refused rather than faked.
 */
public final class DeterministicRefiner {

    private static final List<String> FILLERS = List.of("aslında", "gerçekten", "bence", "yani", "açıkçası", "şey",
            "really", "actually", "basically", "just", "honestly", "kind of", "sort of", "very");

    private static final Map<String, String> PROFESSIONAL_TR = new LinkedHashMap<>();
    private static final Map<String, String> PROFESSIONAL_EN = new LinkedHashMap<>();
    private static final Map<String, String> CONSTRUCTIVE_TR = new LinkedHashMap<>();
    private static final Map<String, String> CONSTRUCTIVE_EN = new LinkedHashMap<>();
    private static final List<String> EXAGGERATIONS = List.of("asla", "her zaman", "hep", "hiçbir zaman", "inanılmaz",
            "kesinlikle", "son derece", "always", "never", "extremely", "incredibly", "absolutely", "totally");
    private static final List<String> DEFENSIVE = List.of("benim suçum değil", "ben yapmadım", "bana söylenmedi",
            "ama ben", "not my fault", "nobody told me", "to be fair", "i was not informed", "it wasn't me");

    static {
        PROFESSIONAL_TR.put("berbat", "beklentinin belirgin şekilde altında");
        PROFESSIONAL_TR.put("çok kötü", "beklentinin altında");
        PROFESSIONAL_TR.put("kötü", "geliştirilmesi gereken");
        PROFESSIONAL_TR.put("saçma", "yeniden değerlendirilmesi gereken");
        PROFESSIONAL_TR.put("rezalet", "kabul edilebilir seviyenin altında");
        PROFESSIONAL_TR.put("kafası karışık", "netlik ihtiyacı olan");
        PROFESSIONAL_TR.put("hallettik", "tamamladık");
        PROFESSIONAL_TR.put("halletti", "tamamladı");
        PROFESSIONAL_EN.put("awful", "significantly below expectations");
        PROFESSIONAL_EN.put("terrible", "significantly below expectations");
        PROFESSIONAL_EN.put("bad", "below expectations");
        PROFESSIONAL_EN.put("stupid", "worth reconsidering");
        PROFESSIONAL_EN.put("guys", "team");
        PROFESSIONAL_EN.put("stuff", "items");
        PROFESSIONAL_EN.put("gonna", "going to");
        PROFESSIONAL_EN.put("wanna", "want to");
        CONSTRUCTIVE_TR.put("başarısız oldu", "hedefe henüz ulaşamadı");
        CONSTRUCTIVE_TR.put("başarısız", "geliştirilmesi gereken");
        CONSTRUCTIVE_TR.put("yapmadı", "henüz tamamlamadı");
        CONSTRUCTIVE_TR.put("beceremedi", "zorlandı");
        CONSTRUCTIVE_TR.put("yanlış yaptı", "farklı bir yaklaşım gerektiren bir sonuç üretti");
        CONSTRUCTIVE_EN.put("failed", "has not yet reached the goal");
        CONSTRUCTIVE_EN.put("didn't do", "has not yet completed");
        CONSTRUCTIVE_EN.put("did not do", "has not yet completed");
        CONSTRUCTIVE_EN.put("couldn't", "found it difficult to");
        CONSTRUCTIVE_EN.put("wrong", "in need of a different approach");
    }

    private DeterministicRefiner() {
    }

    public static String refine(String text, String instruction, String lang) {
        boolean en = "en".equals(lang);
        List<String> sentences = Text.sentences(text);
        return switch (instruction) {
            case "MORE_CONCISE" -> join(sentences.stream().map(DeterministicRefiner::removeFillers)
                    .limit(Math.max(1, (sentences.size() * 2 + 2) / 3)).toList());
            case "MORE_PROFESSIONAL" -> join(sentences.stream().map(s -> replaceAll(removeFillers(s), en ? PROFESSIONAL_EN : PROFESSIONAL_TR)).toList());
            case "MORE_CONSTRUCTIVE" -> join(sentences.stream().map(s -> replaceAll(s, en ? CONSTRUCTIVE_EN : CONSTRUCTIVE_TR)).toList());
            case "REMOVE_DEFENSIVE" -> join(sentences.stream().filter(s -> !Text.hasAny(Text.fold(s), DEFENSIVE)).toList());
            case "REMOVE_EXAGGERATION" -> join(sentences.stream().map(DeterministicRefiner::removeExaggeration).toList());
            case "PRESENTATION_BULLETS" -> Text.bullets(sentences.stream().map(s -> Text.capitalize(removeFillers(s)).replaceAll("[.]$", "")).toList());
            case "VERBAL_UPDATE" -> join(sentences.stream().map(DeterministicRefiner::removeFillers).limit(3).toList());
            case "EXECUTIVE_ORIENTED", "EMPHASIZE_BUSINESS_VALUE" -> join(prioritise(sentences, List.of("gelir", "maliyet",
                    "müşteri", "risk", "etki", "süre", "%", "revenue", "cost", "customer", "impact", "time", "value", "değer")));
            case "EMPHASIZE_TEAM_CONTRIBUTION" -> join(prioritise(sentences, List.of("ekip", "takım", "birlikte", "team", "together", "we ")));
            case "CLARIFY_MANAGER_CONTRIBUTION" -> join(prioritise(sentences, List.of("ben ", "benim", "yönettim", "koordine",
                    "i ", "my ", "led", "coordinated")));
            case "IMPROVE_CLARITY" -> join(sentences.stream().flatMap(s -> splitLong(s).stream()).map(DeterministicRefiner::removeFillers).toList());
            case "SUGGEST_ALTERNATIVES" -> (en ? "Option 1 (concise): " : "Seçenek 1 (kısa): ")
                    + refine(text, "MORE_CONCISE", lang) + "\n\n" + (en ? "Option 2 (professional): " : "Seçenek 2 (profesyonel): ")
                    + refine(text, "MORE_PROFESSIONAL", lang) + "\n\n" + (en ? "Option 3 (constructive): " : "Seçenek 3 (yapıcı): ")
                    + refine(text, "MORE_CONSTRUCTIVE", lang);
            case "TRANSLATE_TR_EN", "TRANSLATE_EN_TR" -> throw new AiServiceException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "capability-unavailable", "Translation requires a configured language-model provider");
            default -> throw new AiServiceException(HttpStatus.BAD_REQUEST, "unsupported-instruction", "Unsupported refine instruction");
        };
    }

    private static List<String> prioritise(List<String> sentences, List<String> keywords) {
        List<String> sorted = new ArrayList<>(sentences);
        sorted.sort(Comparator.comparingInt(s -> Text.hasAny(Text.fold(s), keywords) ? 0 : 1));
        return sorted;
    }

    private static List<String> splitLong(String s) {
        if (s.length() < 140) {
            return List.of(s);
        }
        List<String> parts = new ArrayList<>();
        for (String p : s.split(",\\s+(?=(ve|ama|fakat|ancak|and|but|however)\\b)")) {
            parts.add(Text.capitalize(p.strip()));
        }
        return parts;
    }

    private static String removeFillers(String s) {
        String out = s;
        for (String f : FILLERS) {
            out = out.replaceAll("(?iu)(^|\\s)" + java.util.regex.Pattern.quote(f) + "(?=[\\s,.]|$),?", "$1");
        }
        return Text.capitalize(out.replaceAll("\\s{2,}", " ").strip());
    }

    private static String removeExaggeration(String s) {
        String out = s;
        for (String e : EXAGGERATIONS) {
            out = out.replaceAll("(?iu)(^|\\s)" + java.util.regex.Pattern.quote(e) + "(?=[\\s,.]|$)", "$1");
        }
        return Text.capitalize(out.replaceAll("\\s{2,}", " ").strip());
    }

    private static String replaceAll(String s, Map<String, String> map) {
        String out = s;
        for (Map.Entry<String, String> e : map.entrySet()) {
            out = out.replaceAll("(?iu)(?<![\\p{L}])" + java.util.regex.Pattern.quote(e.getKey()) + "(?![\\p{L}])", e.getValue());
        }
        return out;
    }

    private static String join(List<String> sentences) {
        StringBuilder sb = new StringBuilder();
        for (String s : sentences) {
            if (s.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Text.ensurePeriod(Text.capitalize(s)));
        }
        return sb.toString();
    }
}
