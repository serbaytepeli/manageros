package com.manageros.ai.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Section structure for every report type and variant. Both the deterministic engine and the LLM providers
 * produce exactly these sections, so the mobile app can render them consistently.
 */
public final class ReportBlueprints {

    public record SectionSpec(String key, String headingTr, String headingEn, String purpose) {
        public String heading(String lang) {
            return "en".equals(lang) ? headingEn : headingTr;
        }
    }

    public static final Set<String> REPORT_TYPES = Set.of("ONE_TO_ONE_PREP", "ANNUAL_REVIEW", "MID_YEAR_REVIEW",
            "DEVELOPMENT_CONVERSATION", "CRITICAL_FEEDBACK", "OBSERVATION_SUMMARY", "WEEKLY_EXECUTIVE",
            "ACHIEVEMENT_NARRATIVE", "SELF_PERFORMANCE", "STRATEGY_ANALYSIS");

    public static final Set<String> ACHIEVEMENT_FORMATS = Set.of("AGENDA_ENTRY", "EXECUTIVE_SUMMARY", "EMAIL_DRAFT",
            "VERBAL_15S", "VERBAL_30S", "VERBAL_60S", "PRESENTATION_2MIN", "SLIDE_BULLETS", "SELF_EVALUATION",
            "LEADERSHIP_SUMMARY", "BUSINESS_IMPACT_REPORT");

    public static final Set<String> STRATEGY_MODES = Set.of("VISION_BUILDER", "OPPORTUNITY_FINDER",
            "STRATEGY_CHALLENGER", "ROADMAP_BUILDER", "EXECUTIVE_PITCH");

    private ReportBlueprints() {
    }

    private static SectionSpec s(String key, String tr, String en, String purpose) {
        return new SectionSpec(key, tr, en, purpose);
    }

    private static final SectionSpec COVERAGE = s("coverage_notes", "Kanıt kapsamı ve sınırlılıklar",
            "Evidence coverage and limitations",
            "State how much evidence exists, gaps in time or competencies, and what cannot be concluded.");

    /** Returns the ordered section specs for a report type and variant. */
    public static List<SectionSpec> sections(String reportType, String variant, com.fasterxml.jackson.databind.JsonNode context) {
        String type = reportType.toUpperCase(Locale.ROOT);
        return switch (type) {
            case "ONE_TO_ONE_PREP" -> List.of(
                    s("summary", "Genel bakış", "Overview", "Short neutral summary of recent evidence."),
                    s("recognition", "Takdir edilecek konular", "Recognition points", "Specific behaviours to acknowledge, each cited."),
                    s("discussion_topics", "Konuşulacak konular", "Discussion topics", "Topics needing discussion, each cited."),
                    s("open_follow_ups", "Açık takipler", "Open follow-ups", "Open follow-ups relevant to the person."),
                    s("questions", "Önerilen sorular", "Suggested questions", "Open, coaching-style questions for the 1:1."),
                    COVERAGE);
            case "ANNUAL_REVIEW", "MID_YEAR_REVIEW" -> List.of(
                    s("summary", "Dönem özeti", "Period summary", "Balanced summary of the period based only on evidence."),
                    s("strengths", "Güçlü yönler", "Strengths", "Evidence-backed strengths, each cited."),
                    s("development_areas", "Gelişim alanları", "Development areas", "Evidence-backed development areas, each cited, constructive."),
                    s("competency_evidence", "Yetkinlik bazında kanıtlar", "Evidence by competency", "Group cited evidence by competency label."),
                    s("next_period_focus", "Sonraki dönem için öneriler", "Focus for next period", "Concrete development suggestions; no ratings."),
                    COVERAGE);
            case "DEVELOPMENT_CONVERSATION" -> List.of(
                    s("summary", "Genel bakış", "Overview", "Summary of growth-relevant evidence."),
                    s("growth_opportunities", "Gelişim fırsatları", "Growth opportunities", "Opportunities grounded in evidence."),
                    s("support_actions", "Yöneticinin destek adımları", "Manager support actions", "What the manager can do to support."),
                    s("questions", "Önerilen sorular", "Suggested questions", "Questions to understand the person's goals."),
                    COVERAGE);
            case "CRITICAL_FEEDBACK" -> List.of(
                    s("situation", "Durum", "Situation", "Factual description of the situations, cited."),
                    s("behaviour", "Gözlemlenen davranış", "Observed behaviour", "Observable behaviour only, no assumptions about intent."),
                    s("impact", "Etki", "Impact", "Impact on work, team or stakeholders."),
                    s("expectation", "Beklenti", "Expectation", "Clear, specific expectation going forward."),
                    s("support", "Destek ve takip", "Support and follow-up", "Support offered and how progress will be reviewed."),
                    s("opening", "Görüşmeyi açma önerisi", "Suggested opening", "A respectful opening for the conversation."),
                    COVERAGE);
            case "OBSERVATION_SUMMARY" -> List.of(
                    s("summary", "Özet", "Summary", "Neutral summary of observations in the period."),
                    s("positive_patterns", "Olumlu örüntüler", "Positive patterns", "Recurring positive behaviours, cited."),
                    s("improvement_patterns", "Gelişim gerektiren örüntüler", "Patterns needing improvement", "Recurring issues, cited."),
                    s("timeline", "Zaman çizelgesi", "Timeline", "Chronological list of key observations, cited."),
                    COVERAGE);
            case "WEEKLY_EXECUTIVE" -> weekly(context);
            case "ACHIEVEMENT_NARRATIVE" -> List.of(
                    s("narrative", formatHeadingTr(variant), formatHeadingEn(variant),
                            "The achievement written in the requested format, cited."),
                    s("missing_information", "Eksik bilgiler", "Missing information",
                            "Which facts are missing and would strengthen the narrative; never invent them."));
            case "SELF_PERFORMANCE" -> List.of(
                    s("summary", "Dönem özeti", "Period summary", "Summary of the manager's own contributions."),
                    s("key_achievements", "Öne çıkan başarılar", "Key achievements", "Achievements with outcomes, cited."),
                    s("business_impact", "İş etkisi", "Business impact", "Business impact grounded in metrics and evidence."),
                    s("leadership", "Liderlik ve ekip gelişimi", "Leadership and team development", "Leadership contributions, cited."),
                    s("strategic_contributions", "Stratejik katkılar", "Strategic contributions", "Strategic ideas and their status."),
                    s("next_focus", "Sonraki dönem odakları", "Next period focus", "Focus areas suggested by the evidence."));
            case "STRATEGY_ANALYSIS" -> strategy(variant);
            default -> throw new IllegalArgumentException("Unsupported report type");
        };
    }

    private static List<SectionSpec> weekly(com.fasterxml.jackson.databind.JsonNode context) {
        List<SectionSpec> list = new ArrayList<>();
        list.add(s("executive_summary", "Yönetici özeti", "Executive summary", "Three to five bullet summary of the week."));
        if (context != null && context.path("categories").isArray()) {
            for (com.fasterxml.jackson.databind.JsonNode c : context.path("categories")) {
                String key = c.path("key").asText();
                String label = c.path("label").asText(key);
                list.add(s("category_" + key, label, label, "Items in this agenda category, cited, with status."));
            }
        }
        list.add(s("follow_up_updates", "Takip güncellemeleri", "Follow-up updates", "Progress on follow-ups this week."));
        list.add(s("achievements", "Başarılar", "Achievements", "Selected achievements, cited."));
        list.add(s("strategic_topics", "Stratejik konular", "Strategic topics", "Selected strategic ideas, cited."));
        list.add(s("attention_needed", "Dikkat gerektirenler", "Needs attention", "Stale, carried-forward or critical items."));
        return list;
    }

    private static List<SectionSpec> strategy(String variant) {
        String mode = variant == null ? "VISION_BUILDER" : variant;
        return switch (mode) {
            case "OPPORTUNITY_FINDER" -> List.of(
                    s("opportunities", "Fırsatlar", "Opportunities", "Opportunities implied by the idea."),
                    s("quick_wins", "Hızlı kazanımlar", "Quick wins", "Low-effort first steps."),
                    s("enablers", "Gerekli kolaylaştırıcılar", "Enablers", "Capabilities or support needed."),
                    s("open_questions", "Açık sorular", "Open questions", "What must be clarified."));
            case "STRATEGY_CHALLENGER" -> List.of(
                    s("assumptions", "Varsayımlar", "Assumptions", "Assumptions the idea relies on."),
                    s("risks", "Riskler", "Risks", "Risks and failure modes."),
                    s("counterarguments", "Karşı argümanlar", "Counterarguments", "Strongest objections a stakeholder may raise."),
                    s("open_questions", "Açık sorular", "Open questions", "Questions to validate before committing."));
            case "ROADMAP_BUILDER" -> List.of(
                    s("phases", "Aşamalar", "Phases", "Phased plan fitting the time horizon."),
                    s("milestones", "Kilometre taşları", "Milestones", "Measurable milestones."),
                    s("dependencies", "Bağımlılıklar", "Dependencies", "Dependencies and prerequisites."),
                    s("risks", "Riskler", "Risks", "Delivery risks and mitigations."));
            case "EXECUTIVE_PITCH" -> List.of(
                    s("pitch", "Özet sunum", "Pitch", "Concise pitch for the target audience."),
                    s("why_now", "Neden şimdi", "Why now", "Urgency grounded in the stated problem."),
                    s("expected_outcomes", "Beklenen sonuçlar", "Expected outcomes", "Benefits; no invented numbers."),
                    s("ask", "Talep", "The ask", "What decision or support is requested."));
            default -> List.of(
                    s("vision", "Vizyon", "Vision", "Inspiring statement of the desired future."),
                    s("current_vs_desired", "Mevcut ve hedef durum", "Current vs. desired state", "Gap between current and desired state."),
                    s("objectives", "Stratejik hedefler", "Strategic objectives", "Objectives that close the gap."),
                    s("benefits", "Beklenen faydalar", "Expected benefits", "Benefits and who gains."));
        };
    }

    static String formatHeadingTr(String variant) {
        return switch (variant == null ? "EXECUTIVE_SUMMARY" : variant) {
            case "AGENDA_ENTRY" -> "Gündem maddesi";
            case "EMAIL_DRAFT" -> "E-posta taslağı";
            case "VERBAL_15S" -> "15 saniyelik sözlü özet";
            case "VERBAL_30S" -> "30 saniyelik sözlü özet";
            case "VERBAL_60S" -> "60 saniyelik sözlü özet";
            case "PRESENTATION_2MIN" -> "2 dakikalık sunum";
            case "SLIDE_BULLETS" -> "Sunum maddeleri";
            case "SELF_EVALUATION" -> "Öz değerlendirme metni";
            case "LEADERSHIP_SUMMARY" -> "Liderlik özeti";
            case "BUSINESS_IMPACT_REPORT" -> "İş etkisi raporu";
            default -> "Yönetici özeti";
        };
    }

    static String formatHeadingEn(String variant) {
        return switch (variant == null ? "EXECUTIVE_SUMMARY" : variant) {
            case "AGENDA_ENTRY" -> "Agenda entry";
            case "EMAIL_DRAFT" -> "Email draft";
            case "VERBAL_15S" -> "15-second verbal update";
            case "VERBAL_30S" -> "30-second verbal update";
            case "VERBAL_60S" -> "60-second verbal update";
            case "PRESENTATION_2MIN" -> "2-minute presentation";
            case "SLIDE_BULLETS" -> "Slide bullets";
            case "SELF_EVALUATION" -> "Self-evaluation text";
            case "LEADERSHIP_SUMMARY" -> "Leadership summary";
            case "BUSINESS_IMPACT_REPORT" -> "Business impact report";
            default -> "Executive summary";
        };
    }

    public static String title(String reportType, String variant, String lang) {
        boolean en = "en".equals(lang);
        return switch (reportType) {
            case "ONE_TO_ONE_PREP" -> en ? "1:1 preparation" : "Birebir görüşme hazırlığı";
            case "ANNUAL_REVIEW" -> en ? "Annual performance review draft" : "Yıllık performans değerlendirme taslağı";
            case "MID_YEAR_REVIEW" -> en ? "Mid-year review draft" : "Yıl ortası değerlendirme taslağı";
            case "DEVELOPMENT_CONVERSATION" -> en ? "Development conversation guide" : "Gelişim görüşmesi rehberi";
            case "CRITICAL_FEEDBACK" -> en ? "Critical feedback preparation" : "Kritik geri bildirim hazırlığı";
            case "OBSERVATION_SUMMARY" -> en ? "Observation summary" : "Gözlem özeti";
            case "WEEKLY_EXECUTIVE" -> en ? "Weekly executive agenda" : "Haftalık yönetim gündemi";
            case "ACHIEVEMENT_NARRATIVE" -> en ? formatHeadingEn(variant) : formatHeadingTr(variant);
            case "SELF_PERFORMANCE" -> en ? "Self performance summary" : "Öz performans özeti";
            case "STRATEGY_ANALYSIS" -> en ? "Strategy analysis" : "Strateji analizi";
            default -> reportType;
        };
    }
}
