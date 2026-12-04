package com.manageros.core.ai;

import com.manageros.core.team.TeamMember;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces team member names with temporary aliases before text leaves the core service, and restores them
 * only inside the authorised response context. This is pseudonymisation, not anonymisation: free text may
 * still contain indirectly identifying details.
 *
 * <p>Turkish suffixes ("Ahmet'e", "Mehmet'in") are handled by matching the name followed by an apostrophe
 * suffix. A first name shared by several team members is replaced by an ambiguity token so the AI cannot
 * guess, and the core asks the manager to choose.</p>
 */
public class Pseudonymizer {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");

    private final Map<String, UUID> aliasToMember = new LinkedHashMap<>();
    private final Map<UUID, String> memberToAlias = new HashMap<>();
    private final Map<String, List<UUID>> ambiguityTokens = new LinkedHashMap<>();
    private final Map<UUID, TeamMember> members = new HashMap<>();
    private final List<NamePattern> patterns = new ArrayList<>();

    private record NamePattern(Pattern pattern, String replacementKey, boolean ambiguous, int length) {
    }

    public Pseudonymizer(List<TeamMember> team) {
        int index = 0;
        for (TeamMember m : team) {
            String alias = "EMPLOYEE_" + toLetters(index++);
            aliasToMember.put(alias, m.getId());
            memberToAlias.put(m.getId(), alias);
            members.put(m.getId(), m);
        }
        // Full names and display names identify exactly one member.
        Map<String, List<UUID>> firstNames = new HashMap<>();
        for (TeamMember m : team) {
            addPattern(m.getFirstName() + " " + m.getLastName(), memberToAlias.get(m.getId()), false);
            if (m.getDisplayName() != null && !m.getDisplayName().isBlank()) {
                addPattern(m.getDisplayName(), memberToAlias.get(m.getId()), false);
            }
            firstNames.computeIfAbsent(normalize(m.getFirstName()), k -> new ArrayList<>()).add(m.getId());
        }
        int ambiguityIndex = 0;
        for (TeamMember m : team) {
            List<UUID> sameFirst = firstNames.get(normalize(m.getFirstName()));
            if (sameFirst.size() == 1) {
                addPattern(m.getFirstName(), memberToAlias.get(m.getId()), false);
            } else if (sameFirst.get(0).equals(m.getId())) {
                String token = "AMBIGUOUS_PERSON_" + (++ambiguityIndex);
                ambiguityTokens.put(token, List.copyOf(sameFirst));
                addPattern(m.getFirstName(), token, true);
            }
        }
        patterns.sort(Comparator.comparingInt(NamePattern::length).reversed());
    }

    private void addPattern(String name, String replacement, boolean ambiguous) {
        String trimmed = name.trim();
        if (trimmed.length() < 2) {
            return;
        }
        // Word boundary that understands Turkish letters, optional apostrophe suffix (Ahmet'e, Ayşe'nin).
        String regex = "(?<![\\p{L}\\p{N}])" + Pattern.quote(trimmed) + "(?:['’][\\p{L}]+)?(?![\\p{L}\\p{N}])";
        patterns.add(new NamePattern(Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
                replacement, ambiguous, trimmed.length()));
    }

    public String pseudonymize(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String result = text;
        for (NamePattern p : patterns) {
            Matcher matcher = p.pattern().matcher(result);
            result = matcher.replaceAll(Matcher.quoteReplacement("[" + p.replacementKey() + "]"));
        }
        return result;
    }

    private static final Pattern TOKEN = Pattern.compile("\\[?\\b((?:EMPLOYEE_[A-Z]+)|(?:AMBIGUOUS_PERSON_\\d+))\\b\\]?");

    /** Restores real names for display inside the manager's own authorised context. */
    public String reidentify(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = TOKEN.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String token = matcher.group(1);
            String replacement = matcher.group(0);
            UUID member = aliasToMember.get(token);
            if (member != null) {
                replacement = members.get(member).preferredName();
            } else if (ambiguityTokens.containsKey(token)) {
                replacement = members.get(ambiguityTokens.get(token).get(0)).getFirstName();
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    public String aliasOf(UUID memberId) {
        return memberToAlias.get(memberId);
    }

    public UUID memberFor(String alias) {
        if (alias == null) {
            return null;
        }
        return aliasToMember.get(alias.replace("[", "").replace("]", "").trim());
    }

    public List<UUID> ambiguousCandidates(String token) {
        if (token == null) {
            return List.of();
        }
        return ambiguityTokens.getOrDefault(token.replace("[", "").replace("]", "").trim(), List.of());
    }

    public Map<String, UUID> aliases() {
        return aliasToMember;
    }

    private static String toLetters(int index) {
        StringBuilder sb = new StringBuilder();
        int i = index;
        do {
            sb.insert(0, (char) ('A' + i % 26));
            i = i / 26 - 1;
        } while (i >= 0);
        return sb.toString();
    }

    private static String normalize(String s) {
        return Normalizer.normalize(s.trim().toLowerCase(TR), Normalizer.Form.NFC);
    }
}
