package com.manageros.ai.deterministic;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Keyword lists (Turkish and English) used by the rule-based engine. Matching is accent- and case-insensitive. */
final class Lexicon {

    private Lexicon() {
    }

    static final List<String> MEETING = List.of("1:1", "1-1", "birebir", "bire bir", "one-on-one", "one on one",
            "toplanti notu", "meeting note", "gorusmemizde", "gorusmede", "toplantimizda", "in our 1:1", "in our meeting");

    static final List<String> IDEA = List.of("fikir", "fikrim", "strateji", "stratejik", "vizyon", "yol haritasi",
            "uzun vadede", "ileride sunu", "idea", "strategy", "strategic", "vision", "roadmap", "long term", "long-term",
            "we could", "what if", "yapabiliriz", "kurabiliriz", "gecebiliriz");

    /** Explicit "add this to our achievements" wording; wins over completion of a follow-up. */
    static final List<String> ACHIEVEMENT_EXPLICIT = List.of("basarilarimiza", "basarilarima", "basarimiz",
            "kazanim", "achievement", "accomplishment", "rekor", "milestone");

    /**
     * The noun "başarı" (achievement) in any case form, but not the adjective "başarılı" (successful), which
     * praises a person and belongs to an observation.
     */
    static final java.util.regex.Pattern ACHIEVEMENT_NOUN = java.util.regex.Pattern.compile("\\bbasari(?!li)\\p{L}*");

    /** The note says something is finished ("Lisans yenileme onayı tamamlandı"): maybe an open follow-up. */
    static final List<String> COMPLETION = List.of("tamamlandi", "tamamlanmistir", "tamamladi", "tamamladik", "bitti",
            "bitirildi", "bitirdi", "halledildi", "hallettik", "halletti", "kapandi", "kapatildi", "cozuldu",
            "yapildi", "gonderildi", "onaylandi", "done", "completed", "finished", "closed", "resolved");

    /** The note moves a deadline ("pazartesiye ötele"). */
    static final List<String> RESCHEDULE = List.of("otele", "ertele", "kaydir", "uzat", "sonraya al", "tasiyalim",
            "postpone", "reschedule", "push back", "push to", "move to", "move the deadline");

    /** Development-area wording about a person ("daha detaylı çalışması gerekiyor"). */
    static final List<String> DEVELOPMENT = List.of("daha detayli", "daha dikkatli", "daha ozenli", "daha titiz",
            "gelistirmesi", "gelistirmeli", "iyilestirmesi", "iyilestirmeli", "gelisim alan", "gelisime acik",
            "dikkat etmesi", "odaklanmasi gerek", "needs to improve", "should improve", "more careful", "more detailed",
            "development area");

    /** A sentence that only qualifies the previous one ("Kritik bir konu.", "Acil."). */
    static final java.util.regex.Pattern MODIFIER_ONLY = java.util.regex.Pattern.compile(
            "^(?:bu\\s+)?(?:(?:konu|is|durum|mesele|oncelik|onceligi)\\s+)?(?:cok\\s+)?(kritik|acil|onemli|critical|urgent|important)(?:tir|dir)?(?:\\s+bir)?(?:\\s+(?:konu|is|durum|mesele|topic|issue|one))?(?:\\s+(?:bu|this is))?[.!\\s]*$");

    static final List<String> ACHIEVEMENT = List.of("basardik", "basardi", "tamamladik", "tamamlandi", "yayina aldik",
            "yayina alindi", "canliya aldik", "canliya alindi", "teslim ettik", "rekor", "achieved",
            "delivered", "launched", "shipped", "went live", "completed", "milestone", "released");

    static final List<String> AGENDA = List.of("gundem", "haftalik toplanti", "yonetim toplantisi", "ust yonetim",
            "yonetime", "direktor toplanti", "haftalik direktor", "kritik konular", "gundemine", "agenda", "weekly meeting", "leadership meeting", "management meeting", "escalat", "eskalasyon",
            "raise with", "raise in");

    static final List<String> INCIDENT = List.of("kesinti", "incident", "outage", "olay", "sorun", "problem", "hata",
            "ariza", "kriz", "crisis");

    static final List<String> FOLLOW_UP = List.of("takip", "hatirlat", "kontrol et", "kontrol edecegim", "yapilacak",
            "yapmam", "gerek", "lazim", "unutma", "ayarla", "planla", "gonder", "konusmam", "konusacagim", "konusalim", "soracagim", "sormam", "follow up",
            "follow-up", "remind", "check ", "check on", "need to", "must ", "todo", "to do", "should", "make sure",
            "schedule", "send ", "ask ", "talk to", "sync with", "to review", "i will", "i'll", "don't forget");

    static final List<String> POSITIVE = List.of("harika", "cok iyi", "mukemmel", "basarili", "basariyla", "tesekkur",
            "takdir", "guzel", "proaktif", "yardim etti", "destek oldu", "sahiplendi", "hizli", "ozenli", "great",
            "excellent", "well done", "good job", "impressive", "helped", "supported", "proactive", "thank", "praised",
            "outstanding", "took ownership", "cozdu", "solved");

    static final List<String> NEGATIVE = List.of("gec kaldi", "gecikti", "gecikme", "kacirdi", "unuttu", "hata yapti",
            "eksik", "yetersiz", "sorunlu", "sikayet", "ozensiz", "teslim etmedi", "yapmadi", "late", "delayed",
            "missed", "forgot", "mistake", "error", "incomplete", "complaint", "careless", "did not deliver",
            "didn't", "did not", "struggled", "zorlandi");

    static final List<String> CRITICAL_PRIORITY = List.of("acil", "kritik", "urgent", "critical", "hemen", "immediately");

    static final List<String> HIGH_PRIORITY = List.of("onemli", "oncelikli", "important", "priority", "asap",
            "en kisa surede", "as soon as possible");

    static final List<String> SHORT_HORIZON = List.of("kisa vade", "3-6 ay", "3 ay", "6 ay", "bu ceyrek", "short term",
            "short-term", "this quarter", "next quarter", "few months");

    static final List<String> LONG_HORIZON = List.of("uzun vade", "yillar", "2 yil", "3 yil", "1-3 yil", "long term",
            "long-term", "years", "multi-year");

    /** Agenda category codes by keyword. Order matters: first match wins. */
    static final Map<String, List<String>> AGENDA_CATEGORIES = new LinkedHashMap<>();

    static {
        AGENDA_CATEGORIES.put("PROBLEMS_INCIDENTS", INCIDENT);
        AGENDA_CATEGORIES.put("CRITICAL_TOPICS", List.of("kritik", "critical", "risk", "escalat", "eskalasyon", "acil", "urgent"));
        AGENDA_CATEGORIES.put("PROJECT_STATUS", List.of("proje", "project", "sprint", "release", "surum", "durum", "status",
                "teslim", "milestone", "faz", "phase"));
    }

    /** Impact categories by keyword. */
    static final Map<String, List<String>> IMPACT = new LinkedHashMap<>();

    static {
        IMPACT.put("COST_REDUCTION", List.of("maliyet", "tasarruf", "cost", "saving", "savings"));
        IMPACT.put("REVENUE_CONTRIBUTION", List.of("gelir", "satis", "ciro", "revenue", "sales"));
        IMPACT.put("CUSTOMER_EXPERIENCE", List.of("musteri", "kullanici deneyimi", "customer", "user experience", "nps"));
        IMPACT.put("DELIVERY_SPEED", List.of("hizlandi", "sure", "daha hizli", "faster", "lead time", "time to market", "cycle time"));
        IMPACT.put("RISK_REDUCTION", List.of("risk", "guvenlik", "security", "zafiyet", "vulnerability"));
        IMPACT.put("REGULATORY_COMPLIANCE", List.of("regulasyon", "mevzuat", "uyum", "kvkk", "gdpr", "compliance", "audit", "denetim"));
        IMPACT.put("TECHNICAL_IMPROVEMENT", List.of("performans", "gecikme suresi", "latency", "migration", "migrasyon", "teknik", "technical", "altyapi", "infrastructure"));
        IMPACT.put("OPERATIONAL_EFFICIENCY", List.of("otomasyon", "verimlilik", "efficiency", "automation", "manuel is", "manual work"));
        IMPACT.put("INNOVATION", List.of("inovasyon", "yenilik", "innovation", "prototip", "prototype", "yapay zeka", "ai "));
        IMPACT.put("TEAM_DEVELOPMENT", List.of("ekip gelisimi", "mentor", "egitim", "training", "onboarding", "team development"));
        IMPACT.put("STAKEHOLDER_SATISFACTION", List.of("paydas", "stakeholder", "is birimi", "business unit"));
        IMPACT.put("ENGINEERING_PRODUCTIVITY", List.of("ci/cd", "pipeline", "build", "developer experience", "gelistirici verimliligi"));
    }

    /** Competency label fragments (TR|EN) mapped to trigger words. */
    static final Map<List<String>, List<String>> COMPETENCY_TRIGGERS = new LinkedHashMap<>();

    static {
        put(List.of("iletisim", "communication"), "sunum", "anlatti", "acikladi", "bilgilendirdi", "iletisim", "presented",
                "presentation", "explained", "communicated", "informed");
        put(List.of("proaktif", "proactiv"), "inisiyatif", "onceden", "kendiliginden", "proaktif", "initiative",
                "proactive", "anticipated");
        put(List.of("sahiplen", "sorumluluk al", "ownership"), "sahiplendi", "sahiplik", "ustlendi", "took ownership", "owned");
        put(List.of("sorumlu", "hesap verebil", "accountab"), "sorumluluk", "sozunu tuttu", "accountable", "responsibility");
        put(List.of("takim", "ekip calis", "teamwork"), "yardim etti", "destek oldu", "birlikte", "helped", "supported",
                "collaborat", "together");
        put(List.of("problem"), "cozdu", "cozum", "kok neden", "solved", "root cause", "fixed", "troubleshoot");
        put(List.of("zaman", "time management"), "gecikti", "gec kaldi", "zamaninda", "deadline", "teslim tarihi",
                "late", "on time", "missed");
        put(List.of("liderlik", "leadership"), "liderlik", "yonlendirdi", "koordine", "led ", "leadership", "coordinated");
        put(List.of("ogrenme", "learning"), "ogrendi", "egitim", "sertifika", "learned", "training", "course", "certification");
        put(List.of("teslim kalite", "delivery quality"), "kalite", "bug", "defect", "quality");
        put(List.of("paydas yonetim", "stakeholder management"), "paydas", "musteri", "is birimi", "stakeholder",
                "customer", "business unit");
        put(List.of("teknik yetkinlik", "technical competency"), "teknik", "technical");
        put(List.of("kod kalite", "code quality"), "kod kalitesi", "clean code", "refactor", "code quality");
        put(List.of("mimari", "architecture"), "mimari", "architecture", "design");
        put(List.of("kod inceleme", "code review"), "code review", "kod inceleme", "pull request");
        put(List.of("test"), "unit test", "test", "otomasyon testi");
        put(List.of("guvenlik", "security"), "guvenlik", "zafiyet", "security", "vulnerability");
        put(List.of("teknik borc", "technical debt"), "teknik borc", "tech debt", "technical debt");
        put(List.of("mentor"), "mentor", "eslestirme", "pairing", "onboarding");
        put(List.of("verimlilik", "productivity"), "otomasyon", "pipeline", "verimlilik", "productivity", "automation");
        put(List.of("inovasyon", "innovation"), "yenilik", "inovasyon", "innovation", "prototype", "prototip");
        put(List.of("analiz kalite", "analysis quality"), "analiz", "analysis");
        put(List.of("is bilgisi", "business knowledge"), "is kurali", "domain", "business rule");
        put(List.of("gereksinim yonetim", "requirements management"), "gereksinim", "requirement", "user story");
        put(List.of("dokumantasyon", "documentation"), "dokuman", "documentation", "wiki", "confluence");
        put(List.of("etki analiz", "impact analysis"), "etki analizi", "impact analysis");
        put(List.of("senaryo", "scenario"), "test senaryo", "test scenario");
        put(List.of("surec", "process"), "surec", "process");
        put(List.of("izlenebilir", "traceab"), "izlenebilirlik", "traceability");
        put(List.of("is degeri", "business value"), "is degeri", "business value", "gelir", "revenue");
        put(List.of("paydas iletisim", "stakeholder communication"), "paydas", "stakeholder", "is birimi");
    }

    private static void put(List<String> labelFragments, String... triggers) {
        COMPETENCY_TRIGGERS.put(labelFragments, List.of(triggers));
    }
}
