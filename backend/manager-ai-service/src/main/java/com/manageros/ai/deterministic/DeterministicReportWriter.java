package com.manageros.ai.deterministic;

import tools.jackson.databind.JsonNode;
import com.manageros.ai.api.Contracts;
import com.manageros.ai.provider.ReportBlueprints;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Template-based report drafts built only from the supplied context. Every statement about a person or event
 * cites its source reference (e.g. [O1]); nothing is inferred beyond the evidence and no ratings are produced.
 */
public final class DeterministicReportWriter {

    private static final Pattern REF = Pattern.compile("\\[([OMFGAS]\\d{1,4})]");

    private final String lang;
    private final JsonNode ctx;
    private final String variant;
    private final String tone;

    private DeterministicReportWriter(Contracts.ReportRequest request) {
        this.lang = request.lang();
        this.ctx = request.context();
        this.variant = request.variant();
        this.tone = request.tone();
    }

    public static Contracts.ReportResponse write(Contracts.ReportRequest request) {
        return new DeterministicReportWriter(request).build(request);
    }

    private Contracts.ReportResponse build(Contracts.ReportRequest request) {
        String type = request.reportType();
        List<Contracts.Section> sections = new ArrayList<>();
        List<String> clarifications = new ArrayList<>();
        for (ReportBlueprints.SectionSpec spec : ReportBlueprints.sections(type, variant, ctx)) {
            String content = switch (type) {
                case "WEEKLY_EXECUTIVE" -> weekly(spec.key());
                case "ACHIEVEMENT_NARRATIVE" -> achievement(spec.key(), clarifications);
                case "SELF_PERFORMANCE" -> self(spec.key());
                case "STRATEGY_ANALYSIS" -> strategy(spec.key());
                default -> employee(type, spec.key());
            };
            sections.add(new Contracts.Section(spec.key(), spec.heading(lang), content == null || content.isBlank()
                    ? t("Bu bölüm için kayıtlı bilgi yok.", "No recorded information for this section.") : content));
        }
        Set<String> refs = new LinkedHashSet<>();
        for (Contracts.Section s : sections) {
            Matcher m = REF.matcher(s.content());
            while (m.find()) {
                refs.add(m.group(1));
            }
        }
        String title = ReportBlueprints.title(type, variant, lang);
        String alias = ctx.path("subject").path("alias").asString(null);
        if (alias != null) {
            title = title + " — " + alias;
        }
        return new Contracts.ReportResponse(title, sections, List.copyOf(refs), List.of(), clarifications, null, null);
    }

    // ------------------------------------------------------------------ employee reports

    private String employee(String type, String key) {
        List<JsonNode> obs = list(ctx.path("observations"));
        List<JsonNode> positive = obs.stream().filter(o -> "POSITIVE".equals(o.path("sentiment").asString())).toList();
        List<JsonNode> negative = obs.stream().filter(o -> "NEGATIVE".equals(o.path("sentiment").asString())).toList();
        String alias = ctx.path("subject").path("alias").asString(t("çalışan", "the employee"));
        return switch (key) {
            case "summary" -> summary(alias, obs, positive, negative);
            case "recognition", "strengths", "positive_patterns" -> positive.isEmpty()
                    ? t("Bu dönemde olumlu olarak işaretlenmiş gözlem yok.", "No observations marked positive in this period.")
                    : Text.bullets(positive.stream().map(this::obsLine).toList());
            case "discussion_topics", "development_areas", "improvement_patterns" -> negative.isEmpty()
                    ? t("Bu dönemde gelişim odaklı işaretlenmiş gözlem yok.", "No observations marked for development in this period.")
                    : developmentLines(negative);
            case "open_follow_ups" -> followUps();
            case "questions" -> questions(negative, type);
            case "competency_evidence" -> competencyEvidence(obs);
            case "next_period_focus", "growth_opportunities" -> focus(negative);
            case "support_actions" -> supportActions(negative);
            case "timeline" -> obs.isEmpty() ? t("Dönem içinde gözlem yok.", "No observations in the period.")
                    : Text.bullets(obs.stream().map(o -> o.path("date").asString() + " — " + obsLine(o)).toList());
            case "situation" -> negative.isEmpty()
                    ? t("Kritik geri bildirimi destekleyen olumsuz gözlem kaydı yok. Görüşmeden önce somut örnekleri kaydedin.",
                    "There are no negative observations supporting critical feedback. Record concrete examples before the conversation.")
                    : Text.bullets(negative.stream().map(o -> o.path("date").asString() + ": " + clean(o.path("title").asString())
                    + projectSuffix(o) + " [" + o.path("ref").asString() + "]").toList());
            case "behaviour" -> negative.isEmpty() ? null : Text.bullets(negative.stream()
                    .map(o -> Text.ensurePeriod(clean(o.path("text").asString(o.path("title").asString()))) + " [" + o.path("ref").asString() + "]").toList());
            case "impact" -> impact(negative);
            case "expectation" -> expectation(negative);
            case "support" -> supportActions(negative);
            case "opening" -> opening(alias);
            case "coverage_notes" -> coverage();
            default -> null;
        };
    }

    private String summary(String alias, List<JsonNode> obs, List<JsonNode> pos, List<JsonNode> neg) {
        int neutral = obs.size() - pos.size() - neg.size();
        String period = periodText();
        String base = t("%s için %s döneminde %d gözlem kaydı bulunuyor: %d olumlu, %d gelişim odaklı, %d nötr.",
                "%s has %d recorded observations for %s: %d positive, %d development-focused, %d neutral.");
        String text = "en".equals(lang)
                ? String.format(base, alias, obs.size(), period, pos.size(), neg.size(), neutral)
                : String.format(base, alias, period, obs.size(), pos.size(), neg.size(), neutral);
        int notes = ctx.path("meetingNotes").size();
        if (notes > 0) {
            text += " " + String.format(t("Ayrıca %d toplantı notu dikkate alındı.", "%d meeting notes were also considered."), notes);
        }
        return text + " " + t("Bu taslak yalnızca kayıtlı kanıtlara dayanır; puan, sıralama veya istihdam kararı içermez.",
                "This draft is based only on recorded evidence; it contains no rating, ranking or employment decision.");
    }

    private String obsLine(JsonNode o) {
        StringBuilder sb = new StringBuilder(clean(o.path("title").asString()));
        List<String> comps = strings(o.path("competencies"));
        if (!comps.isEmpty()) {
            sb.append(" (").append(String.join(", ", comps)).append(')');
        }
        if (o.hasNonNull("businessImpact")) {
            sb.append(" — ").append(t("etki: ", "impact: ")).append(clean(o.path("businessImpact").asString()));
        }
        return sb.append(" [").append(o.path("ref").asString()).append(']').toString();
    }

    private String developmentLines(List<JsonNode> negative) {
        String prefix = switch (tone == null ? "" : tone) {
            case "DIRECT_EXPECTATION" -> t("Beklenti netleştirilmeli: ", "Clarify the expectation: ");
            case "SUPPORTIVE_MOTIVATIONAL" -> t("Birlikte geliştirilebilecek alan: ", "An area to grow together: ");
            default -> "";
        };
        return Text.bullets(negative.stream().map(o -> prefix + obsLine(o)).toList());
    }

    private String followUps() {
        List<JsonNode> f = list(ctx.path("openFollowUps"));
        if (f.isEmpty()) {
            return t("Bu kişiyle ilgili açık takip yok.", "No open follow-ups related to this person.");
        }
        return Text.bullets(f.stream().map(n -> clean(n.path("title").asString())
                + (n.hasNonNull("dueDate") ? t(" — son tarih ", " — due ") + n.path("dueDate").asString() : "")
                + " [" + n.path("ref").asString() + "]").toList());
    }

    private String questions(List<JsonNode> negative, String type) {
        List<String> q = new ArrayList<>();
        q.add(t("Son dönemde işinde seni en çok ne motive etti?", "What has motivated you most in your work recently?"));
        q.add(t("Önündeki en büyük engel ne ve bunu kaldırmak için nasıl destek olabilirim?",
                "What is the biggest obstacle in front of you and how can I help remove it?"));
        Set<String> comps = new LinkedHashSet<>();
        negative.forEach(o -> comps.addAll(strings(o.path("competencies"))));
        for (String c : comps) {
            q.add(String.format(t("%s konusunda bir sonraki adım ne olabilir?", "What could be the next step regarding %s?"), c));
            if (q.size() >= 5) {
                break;
            }
        }
        if ("DEVELOPMENT_CONVERSATION".equals(type)) {
            q.add(t("Önümüzdeki 6–12 ayda hangi becerini geliştirmek istersin?",
                    "Which skill would you like to develop in the next 6–12 months?"));
        }
        q.add(t("Benden daha fazla veya daha az neye ihtiyacın var?", "What do you need more or less of from me?"));
        return Text.bullets(q);
    }

    private String competencyEvidence(List<JsonNode> obs) {
        Map<String, List<String>> byComp = new LinkedHashMap<>();
        for (JsonNode o : obs) {
            for (String c : strings(o.path("competencies"))) {
                byComp.computeIfAbsent(c, k -> new ArrayList<>()).add(o.path("ref").asString()
                        + ("POSITIVE".equals(o.path("sentiment").asString()) ? "+" : "NEGATIVE".equals(o.path("sentiment").asString()) ? "−" : ""));
            }
        }
        if (byComp.isEmpty()) {
            return t("Gözlemler henüz yetkinliklerle ilişkilendirilmemiş.", "Observations have not been linked to competencies yet.");
        }
        List<String> lines = new ArrayList<>();
        byComp.forEach((c, refs) -> lines.add(c + ": " + String.join(", ", refs.stream()
                .map(r -> "[" + r.replace("+", "").replace("−", "") + "]" + (r.endsWith("+") ? t(" (olumlu)", " (positive)")
                        : r.endsWith("−") ? t(" (gelişim)", " (development)") : "")).toList())));
        return Text.bullets(lines);
    }

    private String focus(List<JsonNode> negative) {
        List<String> lines = new ArrayList<>();
        Set<String> comps = new LinkedHashSet<>();
        negative.forEach(o -> comps.addAll(strings(o.path("competencies"))));
        for (String c : comps) {
            lines.add(String.format(t("%s alanında somut bir gelişim hedefi birlikte belirlenebilir.",
                    "A concrete development goal could be agreed together for %s."), c));
        }
        List<String> uncovered = strings(ctx.path("coverage").path("uncoveredCompetencies"));
        if (!uncovered.isEmpty()) {
            lines.add(String.format(t("Şu yetkinlikler için kayıtlı gözlem yok; önümüzdeki dönem bunlara dikkat edilebilir: %s.",
                    "No observations are recorded for these competencies; they could be observed next period: %s."),
                    String.join(", ", uncovered.subList(0, Math.min(6, uncovered.size())))));
        }
        if (lines.isEmpty()) {
            lines.add(t("Kanıtlar belirgin bir gelişim alanı göstermiyor; kişinin kendi hedefleri konuşulabilir.",
                    "The evidence does not show a clear development area; the person's own goals can be discussed."));
        }
        return Text.bullets(lines);
    }

    private String supportActions(List<JsonNode> negative) {
        List<String> lines = new ArrayList<>();
        lines.add(t("Beklentileri ve başarı ölçütlerini yazılı olarak netleştirin.", "Clarify expectations and success criteria in writing."));
        if (!negative.isEmpty()) {
            lines.add(t("Somut örnekler üzerinden düzenli kısa geri bildirim döngüsü kurun.",
                    "Set up a short, regular feedback loop based on concrete examples."));
        }
        lines.add(t("İki hafta içinde ilerlemeyi birlikte gözden geçirmek için bir takip planlayın.",
                "Schedule a follow-up within two weeks to review progress together."));
        list(ctx.path("openFollowUps")).stream().limit(3).forEach(f -> lines.add(
                t("Açık takibi sonuçlandırın: ", "Close the open follow-up: ") + clean(f.path("title").asString()) + " [" + f.path("ref").asString() + "]"));
        return Text.bullets(lines);
    }

    private String impact(List<JsonNode> negative) {
        List<String> lines = negative.stream().filter(o -> o.hasNonNull("businessImpact"))
                .map(o -> clean(o.path("businessImpact").asString()) + " [" + o.path("ref").asString() + "]").toList();
        if (lines.isEmpty()) {
            return t("Kayıtlarda etki bilgisi yok. Görüşmeden önce iş, ekip veya paydaşlar üzerindeki etkiyi netleştirin; varsayımda bulunmayın.",
                    "No impact information is recorded. Clarify the impact on work, team or stakeholders before the conversation; do not assume.");
        }
        return Text.bullets(lines);
    }

    private String expectation(List<JsonNode> negative) {
        Set<String> comps = new LinkedHashSet<>();
        negative.forEach(o -> comps.addAll(strings(o.path("competencies"))));
        String areas = comps.isEmpty() ? t("ilgili alanlarda", "in the relevant areas") : String.join(", ", comps);
        return String.format(t("Önümüzdeki dönemde %s konusunda gözlemlenebilir bir değişim bekleniyor. Beklentiyi ölçülebilir bir örnekle ve tarihle birlikte ifade edin.",
                "An observable change is expected regarding %s in the coming period. State the expectation with a measurable example and a date."), areas);
    }

    private String opening(String alias) {
        return switch (tone == null ? "BALANCED_CONSTRUCTIVE" : tone) {
            case "DIRECT_EXPECTATION" -> t("“Son haftalarda gördüğüm bazı somut durumları ve bundan sonraki beklentimi açıkça konuşmak istiyorum.”",
                    "“I want to talk openly about a few specific situations from recent weeks and my expectation going forward.”");
            case "SUPPORTIVE_MOTIVATIONAL" -> t("“Gelişimine önem verdiğim için birkaç konuyu birlikte ele almak istiyorum; senin bakış açını da duymak isterim.”",
                    "“Because I care about your growth, I'd like to look at a few topics together and hear your perspective.”");
            case "CONCISE_PROFESSIONAL" -> t("“Kısa bir geri bildirim paylaşmak ve sonraki adımlarda anlaşmak istiyorum.”",
                    "“I'd like to share brief feedback and agree on next steps.”");
            default -> t("“Son dönemdeki birkaç somut örneği seninle paylaşmak ve nasıl ilerleyebileceğimizi birlikte konuşmak istiyorum.”",
                    "“I'd like to share a few concrete recent examples with you and discuss together how we can move forward.”");
        };
    }

    private String coverage() {
        JsonNode cov = ctx.path("coverage");
        List<String> lines = new ArrayList<>();
        lines.add(String.format(t("Toplam gözlem: %d. En son gözlem: %s.", "Total observations: %d. Most recent: %s."),
                cov.path("totalObservations").asInt(), cov.path("mostRecentObservation").asString(t("yok", "none"))));
        for (String w : strings(cov.path("warnings"))) {
            lines.add(warning(w));
        }
        List<String> uncovered = strings(cov.path("uncoveredCompetencies"));
        if (!uncovered.isEmpty()) {
            lines.add(String.format(t("Kanıt bulunmayan yetkinlikler: %s.", "Competencies without evidence: %s."), String.join(", ", uncovered)));
        }
        lines.add(t("Kanıt bulunmayan alanlar hakkında sonuç çıkarılmamalıdır.", "No conclusions should be drawn about areas without evidence."));
        return Text.bullets(lines);
    }

    private String warning(String code) {
        return switch (code) {
            case "INSUFFICIENT_DATA" -> t("Gözlem sayısı az; sonuçlar sınırlı kanıta dayanıyor.", "Few observations; conclusions rest on limited evidence.");
            case "POTENTIAL_RECENCY_BIAS" -> t("Gözlemler dönemin son kısmında yoğunlaşıyor (yakınlık yanlılığı riski).", "Observations cluster at the end of the period (recency bias risk).");
            case "UNEVEN_COVERAGE" -> t("Gözlemler dönem içinde dengesiz dağılmış.", "Observations are unevenly distributed across the period.");
            case "PERIODS_WITHOUT_OBSERVATIONS" -> t("Dönem içinde gözlem olmayan aylar var.", "There are months without observations in the period.");
            case "UNCOVERED_COMPETENCIES" -> t("Bazı yetkinlikler için hiç kanıt yok.", "Some competencies have no evidence.");
            default -> code;
        };
    }

    // ------------------------------------------------------------------ weekly

    private String weekly(String key) {
        if (key.startsWith("category_")) {
            String catKey = key.substring("category_".length());
            for (JsonNode c : ctx.path("categories")) {
                if (catKey.equals(c.path("key").asString())) {
                    List<JsonNode> items = list(c.path("items"));
                    if (items.isEmpty()) {
                        return t("Bu hafta bu kategoride madde yok.", "No items in this category this week.");
                    }
                    return Text.bullets(items.stream().map(this::agendaLine).toList());
                }
            }
            return null;
        }
        return switch (key) {
            case "executive_summary" -> weeklySummary();
            case "follow_up_updates" -> {
                List<JsonNode> f = list(ctx.path("followUpUpdates"));
                yield f.isEmpty() ? t("Bu hafta takiplerde güncelleme yok.", "No follow-up updates this week.")
                        : Text.bullets(f.stream().map(n -> clean(n.path("title").asString()) + " — " + status(n.path("status").asString())
                        + " [" + n.path("ref").asString() + "]").toList());
            }
            case "achievements" -> achievementsList(ctx.path("achievements"));
            case "strategic_topics" -> ideasList(ctx.path("strategicIdeas"));
            case "attention_needed" -> attention();
            default -> null;
        };
    }

    private String agendaLine(JsonNode i) {
        StringBuilder sb = new StringBuilder(clean(i.path("title").asString()));
        sb.append(" — ").append(status(i.path("status").asString()));
        if ("CRITICAL".equals(i.path("priority").asString())) {
            sb.append(t(" (kritik)", " (critical)"));
        }
        if (i.hasNonNull("targetDate")) {
            sb.append(t(", hedef ", ", target ")).append(i.path("targetDate").asString());
        }
        if (i.path("carriedForward").asBoolean()) {
            sb.append(t(", önceki haftadan devreden", ", carried forward"));
        }
        return sb.append(" [").append(i.path("ref").asString()).append(']').toString();
    }

    private String weeklySummary() {
        int total = 0;
        int critical = 0;
        for (JsonNode c : ctx.path("categories")) {
            for (JsonNode i : c.path("items")) {
                total++;
                if ("CRITICAL".equals(i.path("priority").asString())) {
                    critical++;
                }
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add(String.format(t("Bu hafta gündemde %d madde var; %d tanesi kritik.", "%d agenda items this week; %d are critical."), total, critical));
        JsonNode prev = ctx.path("previousPeriod");
        if (prev.has("itemCount")) {
            lines.add(String.format(t("Önceki hafta %d madde vardı; %d tanesi çözüldü, %d tanesi bu haftaya devretti.",
                    "Last week had %d items; %d were resolved and %d carried forward."),
                    prev.path("itemCount").asInt(), prev.path("resolvedCount").asInt(), prev.path("carriedForwardCount").asInt()));
        }
        int ach = ctx.path("achievements").size();
        if (ach > 0) {
            lines.add(String.format(t("%d başarı paylaşılmaya hazır.", "%d achievements are ready to share."), ach));
        }
        int f = ctx.path("followUpUpdates").size();
        if (f > 0) {
            lines.add(String.format(t("%d takipte bu hafta ilerleme oldu.", "%d follow-ups progressed this week."), f));
        }
        return Text.bullets(lines);
    }

    private String attention() {
        List<String> lines = new ArrayList<>();
        for (JsonNode c : ctx.path("categories")) {
            for (JsonNode i : c.path("items")) {
                boolean critical = "CRITICAL".equals(i.path("priority").asString());
                boolean stale = i.path("noRecentUpdate").asBoolean();
                boolean carried = i.path("carriedForward").asBoolean();
                if (critical || stale || carried) {
                    List<String> why = new ArrayList<>();
                    if (critical) {
                        why.add(t("kritik", "critical"));
                    }
                    if (stale) {
                        why.add(t("14+ gündür güncellenmedi", "no update for 14+ days"));
                    }
                    if (carried) {
                        why.add(t("devreden", "carried forward"));
                    }
                    lines.add(clean(i.path("title").asString()) + " (" + String.join(", ", why) + ") [" + i.path("ref").asString() + "]");
                }
            }
        }
        return lines.isEmpty() ? t("Özel dikkat gerektiren madde yok.", "No items need special attention.") : Text.bullets(lines);
    }

    // ------------------------------------------------------------------ achievements & self performance

    private String achievement(String key, List<String> clarifications) {
        JsonNode a = ctx.path("achievement");
        List<String> missing = strings(ctx.path("missingInformation"));
        if ("missing_information".equals(key)) {
            if (missing.isEmpty()) {
                return t("Temel bilgiler eksiksiz görünüyor.", "Key information appears complete.");
            }
            for (String m : missing) {
                clarifications.add(missingQuestion(m));
            }
            return Text.bullets(missing.stream().map(this::missingQuestion).toList());
        }
        String ref = " [" + a.path("ref").asString() + "]";
        String title = clean(a.path("title").asString());
        String result = opt(a, "result");
        String metrics = metrics(a.path("metrics"));
        String impact = String.join(", ", strings(a.path("impactCategories")));
        String problem = opt(a, "problem");
        String actions = opt(a, "actions");
        String team = opt(a, "teamContribution");
        String manager = opt(a, "managerContribution");
        String fmt = variant == null ? "EXECUTIVE_SUMMARY" : variant;
        StringBuilder sb = new StringBuilder();
        switch (fmt) {
            case "AGENDA_ENTRY" -> sb.append(title).append(result != null ? " — " + result : "")
                    .append(metrics.isEmpty() ? "" : " (" + metrics + ")").append(ref);
            case "VERBAL_15S" -> sb.append(Text.ensurePeriod(title)).append(result != null ? " " + Text.ensurePeriod(result) : "").append(ref);
            case "VERBAL_30S", "VERBAL_60S", "PRESENTATION_2MIN" -> {
                if (problem != null) {
                    sb.append(t("Sorun: ", "Problem: ")).append(Text.ensurePeriod(problem)).append(' ');
                }
                sb.append(Text.ensurePeriod(title)).append(' ');
                if (actions != null && !"VERBAL_30S".equals(fmt)) {
                    sb.append(t("Yaptıklarımız: ", "What we did: ")).append(Text.ensurePeriod(actions)).append(' ');
                }
                if (result != null) {
                    sb.append(t("Sonuç: ", "Result: ")).append(Text.ensurePeriod(result)).append(' ');
                }
                if (!metrics.isEmpty()) {
                    sb.append(t("Ölçümler: ", "Metrics: ")).append(metrics).append(". ");
                }
                if (team != null && !"VERBAL_30S".equals(fmt)) {
                    sb.append(t("Ekip katkısı: ", "Team contribution: ")).append(Text.ensurePeriod(team)).append(' ');
                }
                sb.append(ref.trim());
            }
            case "SLIDE_BULLETS" -> {
                List<String> b = new ArrayList<>();
                b.add(title + ref);
                if (problem != null) {
                    b.add(t("Sorun: ", "Problem: ") + problem);
                }
                if (actions != null) {
                    b.add(t("Aksiyonlar: ", "Actions: ") + actions);
                }
                if (result != null) {
                    b.add(t("Sonuç: ", "Result: ") + result);
                }
                if (!metrics.isEmpty()) {
                    b.add(t("Ölçümler: ", "Metrics: ") + metrics);
                }
                if (!impact.isEmpty()) {
                    b.add(t("Etki alanları: ", "Impact: ") + impact);
                }
                sb.append(Text.bullets(b));
            }
            case "EMAIL_DRAFT" -> sb.append(t("Merhaba,\n\n", "Hello,\n\n"))
                    .append(String.format(t("%s çalışmasını tamamladığımızı paylaşmak isterim.", "I'm pleased to share that we have completed %s."), title))
                    .append(result != null ? " " + Text.ensurePeriod(result) : "")
                    .append(metrics.isEmpty() ? "" : " " + t("Öne çıkan ölçümler: ", "Key metrics: ") + metrics + ".")
                    .append(team != null ? "\n\n" + t("Ekibin katkısı: ", "Team contribution: ") + Text.ensurePeriod(team) : "")
                    .append(ref).append(t("\n\nSaygılarımla", "\n\nBest regards"));
            case "SELF_EVALUATION", "LEADERSHIP_SUMMARY" -> sb.append(Text.ensurePeriod(title))
                    .append(manager != null ? " " + t("Benim katkım: ", "My contribution: ") + Text.ensurePeriod(manager) : "")
                    .append(team != null ? " " + t("Ekibin katkısı: ", "Team contribution: ") + Text.ensurePeriod(team) : "")
                    .append(result != null ? " " + t("Sonuç: ", "Result: ") + Text.ensurePeriod(result) : "").append(ref);
            default -> sb.append(Text.ensurePeriod(title))
                    .append(problem != null ? " " + t("Çözülen sorun: ", "Problem addressed: ") + Text.ensurePeriod(problem) : "")
                    .append(result != null ? " " + t("Sonuç: ", "Result: ") + Text.ensurePeriod(result) : "")
                    .append(metrics.isEmpty() ? "" : " " + t("Ölçümler: ", "Metrics: ") + metrics + ".")
                    .append(impact.isEmpty() ? "" : " " + t("Etki alanları: ", "Impact areas: ") + impact + ".").append(ref);
        }
        return sb.toString().trim();
    }

    private String missingQuestion(String field) {
        return switch (field) {
            case "PROBLEM", "problem" -> t("Hangi sorun veya ihtiyaç çözüldü?", "Which problem or need was addressed?");
            case "RESULT", "result" -> t("Somut sonuç neydi?", "What was the concrete result?");
            case "METRICS", "metrics" -> t("Etkiyi gösteren bir ölçüm var mı (süre, maliyet, hata oranı vb.)?",
                    "Is there a metric that shows the impact (time, cost, error rate, etc.)?");
            case "IMPACT_CATEGORIES", "impactCategories" -> t("Bu başarı hangi iş alanını etkiledi?", "Which business area did this affect?");
            case "TEAM_CONTRIBUTION", "teamContribution" -> t("Ekipten kimler, nasıl katkı verdi?", "Who in the team contributed and how?");
            case "MANAGER_CONTRIBUTION", "managerContribution" -> t("Senin yönetici olarak katkın neydi?", "What was your contribution as the manager?");
            case "EVIDENCE", "evidence" -> t("Bunu destekleyen bir kanıt veya bağlantı var mı?", "Is there evidence or a link supporting this?");
            case "ACTIONS", "actions" -> t("Hangi aksiyonlar alındı?", "Which actions were taken?");
            default -> String.format(t("Eksik bilgi: %s", "Missing information: %s"), field);
        };
    }

    private String self(String key) {
        List<JsonNode> ach = list(ctx.path("achievements"));
        return switch (key) {
            case "summary" -> String.format(t("Bu dönemde %d başarı ve %d stratejik fikir kaydedildi. Metin yalnızca bu kayıtlara dayanır.",
                    "%d achievements and %d strategic ideas were recorded in this period. The text is based only on these records."),
                    ach.size(), ctx.path("strategicIdeas").size());
            case "key_achievements" -> achievementsList(ctx.path("achievements"));
            case "business_impact" -> {
                List<String> lines = new ArrayList<>();
                for (JsonNode a : ach) {
                    String m = metrics(a.path("metrics"));
                    String r = opt(a, "result");
                    if (!m.isEmpty() || r != null) {
                        lines.add(clean(a.path("title").asString()) + ": " + (r != null ? r : "") + (m.isEmpty() ? "" : " (" + m + ")")
                                + " [" + a.path("ref").asString() + "]");
                    }
                }
                yield lines.isEmpty() ? t("Ölçülebilir iş etkisi kaydı yok; başarılara sonuç ve metrik eklemeyi düşünün.",
                        "No measurable business impact recorded; consider adding results and metrics to achievements.") : Text.bullets(lines);
            }
            case "leadership" -> {
                List<String> lines = ach.stream().filter(a -> a.hasNonNull("managerContribution") || a.hasNonNull("teamContribution"))
                        .map(a -> clean(a.path("title").asString()) + ": " + (a.hasNonNull("managerContribution")
                                ? clean(a.path("managerContribution").asString()) : clean(a.path("teamContribution").asString()))
                                + " [" + a.path("ref").asString() + "]").toList();
                yield lines.isEmpty() ? t("Liderlik katkısı açıkça kaydedilmemiş.", "Leadership contribution has not been recorded explicitly.")
                        : Text.bullets(lines);
            }
            case "strategic_contributions" -> ideasList(ctx.path("strategicIdeas"));
            case "next_focus" -> {
                Set<String> areas = new LinkedHashSet<>();
                ach.forEach(a -> areas.addAll(strings(a.path("impactCategories"))));
                yield areas.isEmpty() ? t("Sonraki dönem odaklarını belirlemek için daha fazla kayıt gerekli.",
                        "More records are needed to suggest next-period focus areas.")
                        : String.format(t("Kanıtlar en çok şu alanlarda etki gösteriyor: %s. Sonraki dönemde bu alanlarda ölçülebilir hedefler belirlenebilir.",
                        "Evidence shows the most impact in: %s. Measurable goals in these areas could be set for next period."), String.join(", ", areas));
            }
            default -> null;
        };
    }

    private String achievementsList(JsonNode arr) {
        List<JsonNode> ach = list(arr);
        if (ach.isEmpty()) {
            return t("Seçili başarı yok.", "No achievements selected.");
        }
        return Text.bullets(ach.stream().map(a -> clean(a.path("title").asString()) + " (" + a.path("date").asString() + ")"
                + (a.hasNonNull("result") ? " — " + clean(a.path("result").asString()) : "")
                + " [" + a.path("ref").asString() + "]").toList());
    }

    private String ideasList(JsonNode arr) {
        List<JsonNode> ideas = list(arr);
        if (ideas.isEmpty()) {
            return t("Seçili stratejik fikir yok.", "No strategic ideas selected.");
        }
        return Text.bullets(ideas.stream().map(i -> clean(i.path("title").asString()) + " — " + status(i.path("status").asString())
                + " [" + i.path("ref").asString() + "]").toList());
    }

    // ------------------------------------------------------------------ strategy

    private String strategy(String key) {
        JsonNode i = ctx.path("idea");
        String ref = " [" + i.path("ref").asString() + "]";
        String title = clean(i.path("title").asString());
        String problem = opt(i, "currentProblem");
        String current = opt(i, "currentState");
        String desired = opt(i, "desiredState");
        String objective = opt(i, "strategicObjective");
        String benefits = opt(i, "expectedBenefits");
        String deps = opt(i, "dependencies");
        String risks = opt(i, "risks");
        String horizon = horizon(ctx.path("timeHorizon").asString(i.path("timeHorizon").asString()));
        String missing = t("Bu bilgi fikirde kayıtlı değil; netleştirilmesi önerilir.", "This is not recorded in the idea; clarifying it is recommended.");
        return switch (key) {
            case "vision" -> String.format(t("%s ile %s içinde ulaşılmak istenen durum: %s", "With %s, the desired state within %s: %s"),
                    title, horizon, desired != null ? desired : clean(i.path("description").asString())) + ref;
            case "current_vs_desired" -> Text.bullets(List.of(
                    t("Mevcut durum: ", "Current state: ") + (current != null ? current : problem != null ? problem : missing),
                    t("Hedef durum: ", "Desired state: ") + (desired != null ? desired : missing))) + ref;
            case "objectives" -> objective != null ? Text.ensurePeriod(objective) + ref : missing;
            case "benefits", "expected_outcomes" -> benefits != null ? Text.ensurePeriod(benefits) + ref : missing;
            case "opportunities" -> Text.bullets(List.of(
                    (problem != null ? t("Çözülecek sorun: ", "Problem to solve: ") + problem : missing) + ref,
                    benefits != null ? t("Fayda potansiyeli: ", "Benefit potential: ") + benefits : t("Fayda potansiyeli henüz tanımlı değil.", "Benefit potential is not yet defined.")));
            case "quick_wins" -> Text.bullets(List.of(
                    t("Küçük bir pilot kapsamı tanımlayın ve 2–4 hafta içinde sonuç ölçün.", "Define a small pilot scope and measure results within 2–4 weeks."),
                    t("Ana paydaşlarla kısa bir doğrulama oturumu yapın.", "Run a short validation session with key stakeholders.")));
            case "enablers", "dependencies" -> deps != null ? Text.ensurePeriod(deps) + ref : missing;
            case "assumptions" -> Text.bullets(List.of(
                    t("Sorunun tanımlandığı ölçekte var olduğu varsayılıyor", "It is assumed the problem exists at the described scale")
                            + (problem != null ? ": " + problem : "") + ref,
                    t("Gerekli kaynak ve paydaş desteğinin sağlanabileceği varsayılıyor.", "It is assumed the required resources and stakeholder support are available.")));
            case "risks" -> risks != null ? Text.ensurePeriod(risks) + ref : t("Risk kaydı yok; en az üç risk ve azaltım planı ekleyin.",
                    "No risks recorded; add at least three risks and mitigations.");
            case "counterarguments" -> Text.bullets(List.of(
                    t("Bu yatırımın getirisi diğer önceliklerden daha mı yüksek?", "Is the return of this investment higher than other priorities?"),
                    t("Mevcut süreçlerle daha küçük bir iyileştirme aynı sonucu sağlayabilir mi?", "Could a smaller improvement to current processes achieve the same?"),
                    t("Başarıyı hangi ölçütle değerlendireceğiz?", "How will success be measured?")));
            case "open_questions" -> Text.bullets(List.of(
                    t("Başarı ölçütü ve hedef değer nedir?", "What is the success metric and target value?"),
                    t("Kim sponsor olacak?", "Who will sponsor it?"),
                    t("İlk adım için gereken minimum kaynak nedir?", "What is the minimum resource needed for the first step?")));
            case "phases" -> Text.bullets(List.of(
                    t("Keşif ve doğrulama", "Discovery and validation") + " — " + horizonSlice(0),
                    t("Pilot uygulama", "Pilot") + " — " + horizonSlice(1),
                    t("Yaygınlaştırma", "Scale-up") + " — " + horizonSlice(2))) + ref;
            case "milestones" -> Text.bullets(List.of(
                    t("Problem ve başarı ölçütü onaylandı", "Problem and success metric approved"),
                    t("Pilot sonuçları ölçüldü", "Pilot results measured"),
                    t("Yaygınlaştırma kararı alındı", "Scale-up decision taken")));
            case "pitch" -> String.format(t("%s: %s", "%s: %s"), title,
                    Text.ensurePeriod(objective != null ? objective : clean(i.path("description").asString()))) + ref;
            case "why_now" -> problem != null ? Text.ensurePeriod(problem) + ref : missing;
            case "ask" -> String.format(t("%s için %s ufkunda sponsorluk ve pilot onayı talep ediliyor.",
                    "Requesting sponsorship and pilot approval for %s within %s."), title, horizon);
            default -> null;
        };
    }

    private String horizonSlice(int phase) {
        String h = ctx.path("timeHorizon").asString();
        return switch (h) {
            case "THREE_TO_SIX_MONTHS" -> new String[]{t("ilk ay", "month 1"), t("2–4. ay", "months 2–4"), t("5–6. ay", "months 5–6")}[phase];
            case "ONE_TO_THREE_YEARS" -> new String[]{t("ilk 6 ay", "first 6 months"), t("1. yıl", "year 1"), t("2–3. yıl", "years 2–3")}[phase];
            default -> new String[]{t("ilk çeyrek", "Q1"), t("2–3. çeyrek", "Q2–Q3"), t("4. çeyrek", "Q4")}[phase];
        };
    }

    private String horizon(String h) {
        return switch (h) {
            case "THREE_TO_SIX_MONTHS" -> t("3–6 ay", "3–6 months");
            case "ONE_TO_THREE_YEARS" -> t("1–3 yıl", "1–3 years");
            default -> t("1 yıl", "one year");
        };
    }

    // ------------------------------------------------------------------ helpers

    private String status(String s) {
        return switch (s) {
            case "OPEN", "NEW" -> t("açık", "open");
            case "IN_PROGRESS" -> t("devam ediyor", "in progress");
            case "WAITING", "WAITING_FOR_RESPONSE", "BLOCKED" -> t("beklemede", "waiting");
            case "COMPLETED", "RESOLVED", "DONE", "CLOSED" -> t("tamamlandı", "completed");
            case "CANCELLED" -> t("iptal", "cancelled");
            case "NOT_STARTED" -> t("başlamadı", "not started");
            case "ON_TRACK" -> t("planlandığı gibi", "on track");
            case "AT_RISK" -> t("risk altında", "at risk");
            case "DELAYED" -> t("gecikmede", "delayed");
            case "IDEA", "DRAFT" -> t("fikir", "idea");
            case "EVALUATING", "UNDER_EVALUATION" -> t("değerlendiriliyor", "under evaluation");
            case "APPROVED" -> t("onaylandı", "approved");
            case "PLANNED" -> t("planlandı", "planned");
            case "IMPLEMENTED" -> t("hayata geçti", "implemented");
            default -> s.toLowerCase().replace('_', ' ');
        };
    }

    private String periodText() {
        // The core sends monthlyDistribution as [{"month":"2026-01","count":3}, ...]; tolerate an object map too.
        List<String> months = new ArrayList<>();
        JsonNode dist = ctx.path("coverage").path("monthlyDistribution");
        if (dist.isArray()) {
            dist.forEach(m -> {
                if (m.hasNonNull("month")) {
                    months.add(m.path("month").asString());
                }
            });
        } else if (dist.isObject()) {
            months.addAll(dist.propertyNames());
        }
        if (months.isEmpty()) {
            return t("seçili dönem", "the selected period");
        }
        return months.get(0) + " – " + months.get(months.size() - 1);
    }

    private static String metrics(JsonNode arr) {
        List<String> out = new ArrayList<>();
        for (JsonNode m : arr) {
            out.add(m.path("name").asString() + ": " + m.path("value").asString() + (m.hasNonNull("unit") ? " " + m.path("unit").asString() : ""));
        }
        return String.join(", ", out);
    }

    private static String projectSuffix(JsonNode o) {
        return o.hasNonNull("project") ? " (" + o.path("project").asString() + ")" : "";
    }

    private static String opt(JsonNode n, String field) {
        return n.hasNonNull(field) && !n.path(field).asString().isBlank() ? clean(n.path(field).asString()) : null;
    }

    /** Removes inline reference-like tokens from user text so only the writer's citations remain. */
    private static String clean(String s) {
        return s == null ? "" : REF.matcher(s).replaceAll("").strip();
    }

    private static List<JsonNode> list(JsonNode arr) {
        List<JsonNode> out = new ArrayList<>();
        if (arr != null && arr.isArray()) {
            arr.forEach(out::add);
        }
        return out;
    }

    private static List<String> strings(JsonNode arr) {
        List<String> out = new ArrayList<>();
        if (arr != null && arr.isArray()) {
            arr.forEach(n -> out.add(n.asString()));
        }
        return out;
    }

    private String t(String tr, String en) {
        return "en".equals(lang) ? en : tr;
    }
}
