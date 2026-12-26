package com.manageros.core.common.i18n;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Server-side labels for built-in codes, used when building AI context and exports. */
public final class Labels {

    private static final Map<String, String> TR = Map.ofEntries(
            Map.entry("PROACTIVITY", "Proaktiflik"), Map.entry("COMMUNICATION", "İletişim"),
            Map.entry("OWNERSHIP", "Sorumluluk Alma"), Map.entry("ACCOUNTABILITY", "Hesap Verebilirlik"),
            Map.entry("TEAMWORK", "Takım Çalışması"), Map.entry("PROBLEM_SOLVING", "Problem Çözme"),
            Map.entry("TIME_MANAGEMENT", "Zaman Yönetimi"), Map.entry("LEADERSHIP", "Liderlik"),
            Map.entry("LEARNING_AND_DEVELOPMENT", "Öğrenme ve Gelişim"), Map.entry("DELIVERY_QUALITY", "Teslimat Kalitesi"),
            Map.entry("STAKEHOLDER_MANAGEMENT", "Paydaş Yönetimi"), Map.entry("TECHNICAL_COMPETENCY", "Teknik Yetkinlik"),
            Map.entry("CODE_QUALITY", "Kod Kalitesi"), Map.entry("SOFTWARE_ARCHITECTURE", "Yazılım Mimarisi"),
            Map.entry("CODE_REVIEW", "Kod İnceleme"), Map.entry("TESTING", "Test"),
            Map.entry("SECURITY_AWARENESS", "Güvenlik Farkındalığı"), Map.entry("TECHNICAL_DEBT_MANAGEMENT", "Teknik Borç Yönetimi"),
            Map.entry("TECHNICAL_MENTORING", "Teknik Mentorluk"), Map.entry("ENGINEERING_PRODUCTIVITY", "Mühendislik Verimliliği"),
            Map.entry("INNOVATION", "İnovasyon"), Map.entry("ANALYSIS_QUALITY", "Analiz Kalitesi"),
            Map.entry("BUSINESS_KNOWLEDGE", "İş Bilgisi"), Map.entry("REQUIREMENTS_MANAGEMENT", "Gereksinim Yönetimi"),
            Map.entry("DOCUMENTATION", "Dokümantasyon"), Map.entry("IMPACT_ANALYSIS", "Etki Analizi"),
            Map.entry("TEST_SCENARIO_QUALITY", "Test Senaryosu Kalitesi"), Map.entry("STAKEHOLDER_COMMUNICATION", "Paydaş İletişimi"),
            Map.entry("PROCESS_IMPROVEMENT", "Süreç İyileştirme"), Map.entry("REQUIREMENT_TRACEABILITY", "Gereksinim İzlenebilirliği"),
            Map.entry("BUSINESS_VALUE_AWARENESS", "İş Değeri Farkındalığı"),
            Map.entry("CRITICAL_TOPICS", "Kritik Konular"), Map.entry("PROBLEMS_INCIDENTS", "Problemler ve Olaylar"),
            Map.entry("PROJECT_STATUS", "Proje Durumu"), Map.entry("OTHER_TOPICS", "Diğer Konular"),
            Map.entry("ACHIEVEMENTS", "Başarılar"), Map.entry("RISKS_DEPENDENCIES", "Riskler ve Bağımlılıklar"),
            Map.entry("DECISIONS_SUPPORT", "Karar ve Destek İhtiyaçları"), Map.entry("NEXT_WEEK_PRIORITIES", "Gelecek Haftanın Öncelikleri"),
            Map.entry("OPERATIONAL_EFFICIENCY", "Operasyonel Verimlilik"), Map.entry("COST_REDUCTION", "Maliyet Azaltımı"),
            Map.entry("REVENUE_CONTRIBUTION", "Gelir Katkısı"), Map.entry("CUSTOMER_EXPERIENCE", "Müşteri Deneyimi"),
            Map.entry("STAKEHOLDER_SATISFACTION", "Paydaş Memnuniyeti"), Map.entry("DELIVERY_SPEED", "Teslimat Hızı"),
            Map.entry("RISK_REDUCTION", "Risk Azaltımı"), Map.entry("REGULATORY_COMPLIANCE", "Mevzuat Uyumu"),
            Map.entry("TECHNICAL_IMPROVEMENT", "Teknik İyileştirme"), Map.entry("TEAM_DEVELOPMENT", "Ekip Gelişimi"),
            Map.entry("STRATEGIC_TRANSFORMATION", "Stratejik Dönüşüm"));

    private Labels() {
    }

    public static String of(String code, String language) {
        if (code == null) {
            return null;
        }
        if ("tr".equals(language) && TR.containsKey(code)) {
            return TR.get(code);
        }
        return Arrays.stream(code.split("_"))
                .map(w -> w.equals("AND") ? "and" : w.charAt(0) + w.substring(1).toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(" "));
    }
}
