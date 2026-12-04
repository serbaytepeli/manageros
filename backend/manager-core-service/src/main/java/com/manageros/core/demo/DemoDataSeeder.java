package com.manageros.core.demo;

import com.manageros.core.achievement.Achievement.ImpactCategory;
import com.manageros.core.achievement.AchievementDtos.AchievementRequest;
import com.manageros.core.achievement.AchievementDtos.AchievementResponse;
import com.manageros.core.achievement.AchievementDtos.MetricDto;
import com.manageros.core.achievement.AchievementService;
import com.manageros.core.agenda.AgendaDtos.AgendaItemRequest;
import com.manageros.core.agenda.AgendaDtos.CategoryResponse;
import com.manageros.core.agenda.AgendaItem.ProjectStatus;
import com.manageros.core.agenda.AgendaService;
import com.manageros.core.auth.AuthDtos.RegisterRequest;
import com.manageros.core.auth.AuthService;
import com.manageros.core.auth.UserRepository;
import com.manageros.core.competency.CompetencyDtos.CompetencyResponse;
import com.manageros.core.competency.CompetencyService;
import com.manageros.core.followup.FollowUp;
import com.manageros.core.followup.FollowUpDtos.CompleteRequest;
import com.manageros.core.followup.FollowUpDtos.FollowUpRequest;
import com.manageros.core.followup.FollowUpDtos.FollowUpResponse;
import com.manageros.core.followup.FollowUpDtos.StatusUpdateRequest;
import com.manageros.core.followup.FollowUpService;
import com.manageros.core.meeting.MeetingDtos.MeetingNoteRequest;
import com.manageros.core.meeting.MeetingNote;
import com.manageros.core.meeting.MeetingNoteService;
import com.manageros.core.observation.Observation;
import com.manageros.core.observation.ObservationDtos.ObservationRequest;
import com.manageros.core.observation.ObservationService;
import com.manageros.core.report.ReportDtos.ManualReportRequest;
import com.manageros.core.report.ReportService;
import com.manageros.core.report.ReportType;
import com.manageros.core.strategy.StrategicIdea;
import com.manageros.core.strategy.StrategyDtos.StrategicIdeaRequest;
import com.manageros.core.strategy.StrategicIdeaService;
import com.manageros.core.team.TeamDtos.TeamMemberRequest;
import com.manageros.core.team.TeamDtos.TeamMemberResponse;
import com.manageros.core.team.TeamMember.Role;
import com.manageros.core.team.TeamMember.Seniority;
import com.manageros.core.team.TeamService;
import com.manageros.core.common.time.TimeService;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Loads a SYNTHETIC demonstration account. Every person, project and event below is fictional.
 * Active only with the "demo" profile and refuses to run together with the "prod" profile.
 */
@Component
@Profile("demo")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String[] PROJECTS = {"Ödeme Otomasyonu", "Mobil Bankacılık 3.0", "Müşteri Portalı",
            "Kredi Başvuru Akışı", "Raporlama Platformu"};

    private record Person(String first, String last, Role role, Seniority seniority, String title) {
    }

    private record ObsTemplate(Observation.Sentiment sentiment, String title, String text, List<String> competencies) {
    }

    private static final List<Person> PEOPLE = List.of(
            new Person("Ahmet", "Yılmaz", Role.SOFTWARE_DEVELOPER, Seniority.SENIOR, "Kıdemli Yazılım Geliştirici"),
            new Person("Mehmet", "Kaya", Role.SOFTWARE_DEVELOPER, Seniority.MID, null),
            new Person("Ayşe", "Demir", Role.BUSINESS_ANALYST, Seniority.SENIOR, "Kıdemli İş Analisti"),
            new Person("Zeynep", "Çelik", Role.SOFTWARE_DEVELOPER, Seniority.LEAD, "Teknik Lider"),
            new Person("Elif", "Şahin", Role.BUSINESS_ANALYST, Seniority.MID, null),
            new Person("Can", "Öztürk", Role.SOFTWARE_DEVELOPER, Seniority.JUNIOR, null),
            new Person("Burak", "Aydın", Role.SOFTWARE_DEVELOPER, Seniority.SENIOR, null),
            new Person("Deniz", "Arslan", Role.BUSINESS_ANALYST, Seniority.JUNIOR, null),
            new Person("Ece", "Koç", Role.SOFTWARE_DEVELOPER, Seniority.MID, null),
            new Person("Emre", "Kurt", Role.SOFTWARE_DEVELOPER, Seniority.MID, null),
            new Person("Selin", "Aksoy", Role.BUSINESS_ANALYST, Seniority.LEAD, "Analiz Takım Lideri"),
            new Person("Mert", "Polat", Role.SOFTWARE_DEVELOPER, Seniority.JUNIOR, null),
            new Person("Gizem", "Erdem", Role.BUSINESS_ANALYST, Seniority.MID, null),
            new Person("Oğuz", "Yıldız", Role.SOFTWARE_DEVELOPER, Seniority.SENIOR, null),
            new Person("Burcu", "Şen", Role.BUSINESS_ANALYST, Seniority.SENIOR, null),
            new Person("Kerem", "Doğan", Role.SOFTWARE_DEVELOPER, Seniority.MID, null));

    private static final List<ObsTemplate> DEV_OBS = List.of(
            new ObsTemplate(Observation.Sentiment.POSITIVE, "Üretim hatasını bağımsız çözdü",
                    "Gece yaşanan ödeme servis hatasını kök nedenine kadar inceleyip kalıcı düzeltmeyi bağımsız olarak hazırladı ve ekiple paylaştı.",
                    List.of("PROBLEM_SOLVING", "OWNERSHIP")),
            new ObsTemplate(Observation.Sentiment.POSITIVE, "Kapsamlı kod incelemesi",
                    "Yeni başlayan ekip arkadaşının PR'ına açıklayıcı ve yapıcı yorumlar bıraktı; güvenlik açığına yol açabilecek bir girdiyi fark etti.",
                    List.of("CODE_REVIEW", "SECURITY_AWARENESS", "TECHNICAL_MENTORING")),
            new ObsTemplate(Observation.Sentiment.NEGATIVE, "Risk geç paylaşıldı",
                    "Entegrasyon testlerindeki gecikme riski sprint sonuna iki gün kala paylaşıldı; plan değişikliği için zaman kısıtlı kaldı.",
                    List.of("COMMUNICATION", "TIME_MANAGEMENT")),
            new ObsTemplate(Observation.Sentiment.NEUTRAL, "Mimari tartışmaya katılım",
                    "Mikroservis ayrıştırma toplantısında iki alternatif yaklaşım sundu; karar bir sonraki toplantıya bırakıldı.",
                    List.of("SOFTWARE_ARCHITECTURE")),
            new ObsTemplate(Observation.Sentiment.POSITIVE, "Test kapsamını artırdı",
                    "Kredi hesaplama modülü için birim test kapsamını belirgin şekilde artırdı ve kırılgan testleri temizledi.",
                    List.of("TESTING", "CODE_QUALITY")),
            new ObsTemplate(Observation.Sentiment.NEGATIVE, "Teslim tarihi kaçırıldı",
                    "Raporlama ekranı geliştirmesi kararlaştırılan tarihten bir hafta sonra tamamlandı; gecikme önceden belirtilmedi.",
                    List.of("TIME_MANAGEMENT", "ACCOUNTABILITY")),
            new ObsTemplate(Observation.Sentiment.POSITIVE, "Teknik borç azaltımı önerisi",
                    "Eski log altyapısının kaldırılması için adım adım bir plan hazırladı ve ilk adımı uyguladı.",
                    List.of("TECHNICAL_DEBT_MANAGEMENT", "PROACTIVITY")),
            new ObsTemplate(Observation.Sentiment.NEUTRAL, "Eğitim talebi",
                    "Kubernetes konusunda eğitim almak istediğini belirtti; gelişim planına eklenmesi konuşuldu.",
                    List.of("LEARNING_AND_DEVELOPMENT")));

    private static final List<ObsTemplate> BA_OBS = List.of(
            new ObsTemplate(Observation.Sentiment.POSITIVE, "Net gereksinim dokümanı",
                    "Kredi başvuru akışı için hazırladığı gereksinim dokümanı geliştirme ekibinden ek soru gelmeden kullanıldı.",
                    List.of("REQUIREMENTS_MANAGEMENT", "DOCUMENTATION")),
            new ObsTemplate(Observation.Sentiment.POSITIVE, "Paydaş toplantısını iyi yönetti",
                    "İş birimiyle yapılan önceliklendirme toplantısında farklı beklentileri dengeleyip ortak bir karara ulaştırdı.",
                    List.of("STAKEHOLDER_COMMUNICATION", "STAKEHOLDER_MANAGEMENT")),
            new ObsTemplate(Observation.Sentiment.NEGATIVE, "Etki analizi eksik kaldı",
                    "Faiz parametresi değişikliğinin raporlama ekranlarına etkisi analizde yer almadı; test aşamasında fark edildi.",
                    List.of("IMPACT_ANALYSIS", "ANALYSIS_QUALITY")),
            new ObsTemplate(Observation.Sentiment.NEUTRAL, "Süreç iyileştirme fikri",
                    "Talep kabul sürecinde form alanlarının sadeleştirilmesini önerdi; iş birimi değerlendirecek.",
                    List.of("PROCESS_IMPROVEMENT")),
            new ObsTemplate(Observation.Sentiment.POSITIVE, "Kapsamlı test senaryoları",
                    "Ödeme iade akışı için uç durumları da içeren test senaryoları hazırladı; iki kritik hata canlı öncesi yakalandı.",
                    List.of("TEST_SCENARIO_QUALITY", "DELIVERY_QUALITY")),
            new ObsTemplate(Observation.Sentiment.NEGATIVE, "İzlenebilirlik matrisi güncel değil",
                    "Son sprintte eklenen gereksinimler izlenebilirlik matrisine işlenmemişti.",
                    List.of("REQUIREMENT_TRACEABILITY")));

    private final AuthService auth;
    private final UserRepository users;
    private final TeamService team;
    private final CompetencyService competencies;
    private final ObservationService observations;
    private final FollowUpService followUps;
    private final AgendaService agenda;
    private final AchievementService achievements;
    private final StrategicIdeaService ideas;
    private final MeetingNoteService meetings;
    private final ReportService reports;
    private final TimeService time;
    private final TransactionTemplate tx;
    private final Environment environment;
    private final String email;
    private final String password;

    public DemoDataSeeder(AuthService auth, UserRepository users, TeamService team, CompetencyService competencies,
                          ObservationService observations, FollowUpService followUps, AgendaService agenda,
                          AchievementService achievements, StrategicIdeaService ideas, MeetingNoteService meetings,
                          ReportService reports, TimeService time, TransactionTemplate tx, Environment environment,
                          @Value("${manageros.demo.email:demo@manageros.local}") String email,
                          @Value("${manageros.demo.password:}") String password) {
        this.auth = auth;
        this.users = users;
        this.team = team;
        this.competencies = competencies;
        this.observations = observations;
        this.followUps = followUps;
        this.agenda = agenda;
        this.achievements = achievements;
        this.ideas = ideas;
        this.meetings = meetings;
        this.reports = reports;
        this.time = time;
        this.tx = tx;
        this.environment = environment;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            throw new IllegalStateException("Demo data must never be loaded with the prod profile");
        }
        if (password == null || password.length() < 10) {
            log.warn("Demo seeding skipped: MANAGEROS_DEMO_PASSWORD (min 10 chars) is not set");
            return;
        }
        if (users.existsByEmail(email)) {
            log.info("Demo account already exists; skipping synthetic data load");
            return;
        }
        tx.executeWithoutResult(s -> seed());
        log.info("Synthetic demo data loaded for {}", email);
    }

    private void seed() {
        UUID owner = auth.register(new RegisterRequest(email, password, "Demo Yönetici", "tr", "Europe/Istanbul", "demo-seed"),
                "127.0.0.1").user().id();
        LocalDate today = time.today(ZoneId.of("Europe/Istanbul"));
        Random random = new Random(42);
        Map<String, UUID> competency = competencies.list(owner, false, null).stream()
                .filter(c -> c.code() != null).collect(Collectors.toMap(CompetencyResponse::code, CompetencyResponse::id));

        List<TeamMemberResponse> members = new ArrayList<>();
        for (Person p : PEOPLE) {
            members.add(team.create(owner, new TeamMemberRequest(p.first(), p.last(), null, p.role(), p.seniority(), p.title(),
                    today.minusMonths(6 + random.nextInt(40)), "[SENTETİK DEMO VERİSİ]", null, null), null));
        }

        // Observations spread over ~10 months; deliberately uneven so coverage warnings are visible.
        for (int i = 0; i < members.size(); i++) {
            TeamMemberResponse m = members.get(i);
            List<ObsTemplate> templates = m.role() == Role.SOFTWARE_DEVELOPER ? DEV_OBS : BA_OBS;
            int count = i % 5 == 4 ? 1 : 3 + random.nextInt(4);
            for (int j = 0; j < count; j++) {
                ObsTemplate t = templates.get((i + j) % templates.size());
                Set<UUID> comps = t.competencies().stream().map(competency::get).collect(Collectors.toSet());
                observations.createInternal(owner, new ObservationRequest(m.id(), today.minusDays(5 + random.nextInt(300)),
                        t.title(), t.text(), null, t.sentiment(), comps, PROJECTS[random.nextInt(PROJECTS.length)],
                        null, null, null), Observation.Source.MANUAL);
            }
        }

        // Follow-ups: critical, overdue, waiting, upcoming, completed.
        FollowUpResponse critical = followUps.createInternal(owner, new FollowUpRequest("Canlı ödeme hatası kök neden raporu",
                "Gece yaşanan kesintinin kök neden analizini ve kalıcı aksiyonları netleştir.", members.get(0).id(),
                PROJECTS[0], null, null, FollowUp.Priority.CRITICAL, today, null, FollowUp.Recurrence.NONE, true, null));
        followUps.createInternal(owner, new FollowUpRequest("Test durumunu sor", "Entegrasyon testlerinin güncel durumunu öğren.",
                members.get(1).id(), PROJECTS[1], null, null, FollowUp.Priority.HIGH, today.minusDays(3), null,
                FollowUp.Recurrence.NONE, false, null));
        followUps.createInternal(owner, new FollowUpRequest("Lisans yenileme onayı", "Statik kod analiz aracı lisansı için satın alma onayını takip et.",
                null, null, null, null, FollowUp.Priority.NORMAL, today.minusDays(6), null, FollowUp.Recurrence.NONE, false, null));
        FollowUpResponse waiting = followUps.createInternal(owner, new FollowUpRequest("İş biriminden kapsam onayı",
                "Kredi akışı faz-2 kapsamı için iş biriminin yazılı onayı bekleniyor.", members.get(2).id(), PROJECTS[3],
                null, null, FollowUp.Priority.HIGH, today.plusDays(2), null, FollowUp.Recurrence.NONE, false, null));
        followUps.updateStatus(owner, waiting.id(), new StatusUpdateRequest(FollowUp.Status.WAITING_FOR_RESPONSE,
                "E-posta ile soruldu, yanıt bekleniyor.", today.plusDays(2), null, null));
        followUps.createInternal(owner, new FollowUpRequest("Sprint retrospektifi aksiyonları", null, null, null, null, null,
                FollowUp.Priority.NORMAL, today.plusDays(5), null, FollowUp.Recurrence.NONE, false, null));
        FollowUpResponse done = followUps.createInternal(owner, new FollowUpRequest("Yeni geliştiricinin erişimleri",
                "Repo ve ortam erişimlerinin tamamlandığını doğrula.", members.get(5).id(), null, null, null,
                FollowUp.Priority.NORMAL, today.minusDays(10), null, FollowUp.Recurrence.NONE, false, null));
        followUps.complete(owner, done.id(), new CompleteRequest("Tüm erişimler verildi.", null));

        // Agenda for this week and last week.
        Map<String, UUID> cats = agenda.listCategories(owner).stream().filter(c -> c.code() != null)
                .collect(Collectors.toMap(CategoryResponse::code, CategoryResponse::id));
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        agenda.createInternal(owner, new AgendaItemRequest(cats.get("CRITICAL_TOPICS"), "Ödeme servisi kesintisi",
                "Gece 02:10-02:45 arasında ödeme servisinde kesinti yaşandı; geçici çözüm uygulandı.", FollowUp.Priority.CRITICAL,
                PROJECTS[0], ProjectStatus.AT_RISK, weekStart, "Müşteri işlemleri 35 dakika etkilendi.",
                "Kök neden raporu ve kalıcı düzeltme", today.plusDays(3), true, critical.id(), null, null, null));
        agenda.createInternal(owner, new AgendaItemRequest(cats.get("PROJECT_STATUS"), "Mobil Bankacılık 3.0 sürümü",
                "Regresyon testleri devam ediyor.", FollowUp.Priority.HIGH, PROJECTS[1], ProjectStatus.ON_TRACK, weekStart.plusDays(1),
                null, "Canlı geçiş tarihi onayı", today.plusDays(10), true, null, null, null, null));
        agenda.createInternal(owner, new AgendaItemRequest(cats.get("PROBLEMS_INCIDENTS"), "Test ortamı kararsızlığı",
                "Test ortamında haftada iki kez veri tabanı bağlantı sorunu yaşandı.", FollowUp.Priority.NORMAL, null,
                ProjectStatus.IN_PROGRESS, weekStart.minusDays(5), null, "Altyapı ekibiyle ortak inceleme", null, true,
                null, null, null, null));
        agenda.createInternal(owner, new AgendaItemRequest(cats.get("OTHER_TOPICS"), "Yaz stajyeri planlaması", null,
                FollowUp.Priority.NORMAL, null, ProjectStatus.NOT_STARTED, weekStart.plusDays(2), null, null, null, true,
                null, null, null, null));

        AchievementResponse automation = achievements.createInternal(owner, new AchievementRequest(
                "Ödeme otomasyonu canlıya alındı",
                "Manuel ödeme mutabakat adımları otomatikleştirildi ve canlıya alındı.", today.minusDays(12), PROJECTS[0],
                "Günlük mutabakat operasyon ekibi tarafından manuel yapılıyordu ve hata riski yüksekti.",
                "Eski sistemle paralel çalışma gerekliliği ve sınırlı test ortamı.",
                "Mutabakat kuralları servisleştirildi, otomatik uyarılar eklendi, iki hafta paralel koşuldu.",
                "Geliştirme ekibi servisleri ve testleri hazırladı; analistler kural setini doğruladı.",
                "Önceliklendirme, iş birimiyle kapsam anlaşması ve paralel çalışma planının yönetimi.",
                "Günlük manuel mutabakat adımları kaldırıldı.", "Operasyon ekibinin onay e-postası (sentetik)",
                Set.of(ImpactCategory.OPERATIONAL_EFFICIENCY, ImpactCategory.RISK_REDUCTION),
                List.of(new MetricDto("Günlük manuel işlem", "120", "adet → 0")), Set.of(members.get(0).id(), members.get(2).id()),
                true, null), null);
        achievements.createInternal(owner, new AchievementRequest("Kod inceleme süresi kısaldı",
                "PR şablonları ve otomatik kontroller ile inceleme süreci hızlandı.", today.minusDays(40), null, null, null,
                null, null, null, null, null, Set.of(ImpactCategory.ENGINEERING_PRODUCTIVITY), List.of(), Set.of(), false, null), null);

        StrategicIdeaRequest releaseRisk = new StrategicIdeaRequest("Sürüm riski tahminleme",
                "Kaynak kontrol, CI/CD, kod kalitesi ve olay verilerini kullanarak canlıya geçiş öncesi sürüm riskini hesaplamak.",
                "Sürüm riskleri deneyime dayalı ve geç fark ediliyor.", "Riskler manuel kontrol listeleriyle değerlendiriliyor.",
                "Kanıta dayalı, risk farkındalığı yüksek sürüm yönetişimi.", null,
                "Canlı olay sayısını azaltmak ve sürüm kararlarını hızlandırmak", StrategicIdea.TimeHorizon.ONE_YEAR,
                StrategicIdea.Audience.SENIOR_MANAGEMENT, StrategicIdea.Status.UNDER_EVALUATION,
                "Daha az geri alma, daha hızlı onay süreci (öneri)", "CI/CD verilerine erişim, olay yönetimi verisi",
                "Veri kalitesi, ekiplerin benimsemesi", Set.of("devops", "ai", "kalite"), Set.of(), true, null);
        ideas.createInternal(owner, releaseRisk);
        ideas.createInternal(owner, new StrategicIdeaRequest("Yapay zekâ ile doküman doğrulama",
                "Kredi başvuru dokümanlarının yapay zekâ destekli ön doğrulaması.", "Doküman kontrolü manuel ve yavaş.",
                null, null, PROJECTS[3], null, StrategicIdea.TimeHorizon.ONE_TO_THREE_YEARS, StrategicIdea.Audience.DIRECT_MANAGER,
                StrategicIdea.Status.IDEA, null, null, null, Set.of("ai", "otomasyon"), Set.of(automation.id()), false, null));

        meetings.createInternal(owner, new MeetingNoteRequest(members.get(1).id(), null, today.minusDays(14),
                "Birebir görüşme", "Sprint yükü ve öğrenme hedefleri konuşuldu.", "Test ortamı sorunlarının motivasyonu düşürdüğünü belirtti.",
                "Altyapı ekibiyle görüşmeyi organize edeceğim.", "İki hafta içinde bir teknik sunum hazırlayacak.", null),
                MeetingNote.Source.MANUAL);
        meetings.createInternal(owner, new MeetingNoteRequest(members.get(2).id(), null, today.minusDays(30),
                "Gelişim görüşmesi", "Liderlik hedefleri ve paydaş yönetimi konuşuldu.", null, null,
                "Bir sonraki çeyrekte analiz ekibine mentorluk yapacak.", null), MeetingNote.Source.MANUAL);

        reports.createManual(owner, new ManualReportRequest(ReportType.WEEKLY_EXECUTIVE, "Haftalık Yönetici Raporu (örnek)",
                "# Haftalık Yönetici Raporu (örnek)\n\n> SENTETİK DEMO VERİSİ\n\n## Yönetici Özeti\n\nÖdeme servisinde yaşanan kesinti geçici çözümle giderildi; kök neden analizi sürüyor.\n\n## Proje Durumu\n\n- Mobil Bankacılık 3.0: Planlandığı gibi ilerliyor.\n",
                null, null, weekStart.minusDays(7), weekStart.minusDays(1), "tr"));
        reports.createManual(owner, new ManualReportRequest(ReportType.ONE_TO_ONE_PREP, "Birebir görüşme hazırlığı (örnek)",
                "# Birebir görüşme hazırlığı (örnek)\n\n> SENTETİK DEMO VERİSİ\n\n## Yönetici Özeti\n\nBu örnek rapor demo amaçlıdır.\n",
                members.get(1).id(), null, today.minusMonths(3), today, "tr"));
    }
}
