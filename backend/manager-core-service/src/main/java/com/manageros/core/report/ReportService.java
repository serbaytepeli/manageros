package com.manageros.core.report;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manageros.core.ai.AiContracts;
import com.manageros.core.ai.AiGateway;
import com.manageros.core.ai.AiServiceClient;
import com.manageros.core.ai.CommunicationCoach;
import com.manageros.core.common.audit.AuditService;
import com.manageros.core.common.crypto.Hashing;
import com.manageros.core.common.error.ApiException;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.error.NotFoundException;
import com.manageros.core.common.idempotency.IdempotencyService;
import com.manageros.core.common.time.TimeService;
import com.manageros.core.report.ReportDtos.ExportResponse;
import com.manageros.core.report.ReportDtos.GenerateReportRequest;
import com.manageros.core.report.ReportDtos.ManualReportRequest;
import com.manageros.core.report.ReportDtos.ReferenceResponse;
import com.manageros.core.report.ReportDtos.RefineReportResponse;
import com.manageros.core.report.ReportDtos.ReportResponse;
import com.manageros.core.report.ReportDtos.ReportSummary;
import com.manageros.core.report.ReportDtos.UpdateContentRequest;
import com.manageros.core.report.ReportDtos.VersionResponse;
import com.manageros.core.report.ReportDtos.VersionSummary;
import com.manageros.core.team.TeamMember;
import com.manageros.core.team.TeamService;
import com.manageros.core.user.PreferencesService;
import com.manageros.core.user.UserPreferences;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {

    private static final Pattern INLINE_REF = Pattern.compile("\\[([OMFGAS]\\d{1,4})\\]");

    private final ReportRepository reports;
    private final ReportVersionRepository versions;
    private final ReportSourceReferenceRepository references;
    private final ReportContextBuilder contextBuilder;
    private final ReferenceLabeler labeler;
    private final AiGateway gateway;
    private final AiServiceClient client;
    private final CommunicationCoach coach;
    private final TeamService team;
    private final PreferencesService preferences;
    private final TimeService time;
    private final IdempotencyService idempotency;
    private final AuditService audit;
    private final ObjectMapper mapper;

    public ReportService(ReportRepository reports, ReportVersionRepository versions,
                         ReportSourceReferenceRepository references, ReportContextBuilder contextBuilder,
                         ReferenceLabeler labeler, AiGateway gateway, AiServiceClient client, CommunicationCoach coach,
                         TeamService team, PreferencesService preferences, TimeService time,
                         IdempotencyService idempotency, AuditService audit, ObjectMapper mapper) {
        this.reports = reports;
        this.versions = versions;
        this.references = references;
        this.contextBuilder = contextBuilder;
        this.labeler = labeler;
        this.gateway = gateway;
        this.client = client;
        this.coach = coach;
        this.team = team;
        this.preferences = preferences;
        this.time = time;
        this.idempotency = idempotency;
        this.audit = audit;
        this.mapper = mapper;
    }

    // ---------------------------------------------------------------- queries

    @Transactional(readOnly = true)
    public List<ReportSummary> list(UUID ownerId, ReportType type, UUID teamMemberId, UUID strategicIdeaId,
                                    UUID achievementId, Report.Status status, boolean includeArchived) {
        List<Report> all = reports.findAllByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
                .filter(r -> type == null || r.getReportType() == type)
                .filter(r -> teamMemberId == null || teamMemberId.equals(r.getTeamMemberId()))
                .filter(r -> strategicIdeaId == null || strategicIdeaId.equals(r.getStrategicIdeaId()))
                .filter(r -> achievementId == null || achievementId.equals(r.getAchievementId()))
                .filter(r -> status != null ? r.getStatus() == status : includeArchived || r.getStatus() != Report.Status.ARCHIVED)
                .toList();
        Map<UUID, TeamMember> members = team.byIds(ownerId, all.stream().map(Report::getTeamMemberId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        return all.stream().map(r -> summary(r, members.get(r.getTeamMemberId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<ReportSummary> recent(UUID ownerId, int limit) {
        List<Report> list = reports.findAllByOwnerIdOrderByCreatedAtDesc(ownerId,
                org.springframework.data.domain.PageRequest.of(0, limit));
        Map<UUID, TeamMember> members = team.byIds(ownerId, list.stream().map(Report::getTeamMemberId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        return list.stream().map(r -> summary(r, members.get(r.getTeamMemberId()))).toList();
    }

    @Transactional(readOnly = true)
    public ReportResponse get(UUID ownerId, UUID id) {
        return response(ownerId, require(ownerId, id));
    }

    @Transactional(readOnly = true)
    public VersionResponse version(UUID ownerId, UUID id, int number) {
        require(ownerId, id);
        ReportVersion v = versions.findByReportIdAndVersionNumber(id, number)
                .orElseThrow(() -> NotFoundException.of("report-version"));
        return new VersionResponse(v.getVersionNumber(), v.getOrigin(), v.getContent(), v.getCreatedAt());
    }

    // ---------------------------------------------------------------- generation

    @Transactional
    public ReportResponse generate(UUID ownerId, GenerateReportRequest request, String idempotencyKey) {
        return idempotency.execute(ownerId, idempotencyKey, "report.generate", request, ReportResponse.class, () -> {
            Report report = new Report(ownerId, request.reportType());
            generateInto(ownerId, report, request, ReportVersion.Origin.GENERATED);
            audit.record(ownerId, "REPORT_GENERATED", "REPORT", report.getId());
            return response(ownerId, report);
        });
    }

    @Transactional
    public ReportResponse regenerate(UUID ownerId, UUID id) {
        Report report = require(ownerId, id);
        if (report.getParameters() == null) {
            throw new ConflictException("not-regenerable", "Manually created reports cannot be regenerated");
        }
        GenerateReportRequest request = readParameters(report.getParameters());
        generateInto(ownerId, report, request, ReportVersion.Origin.REGENERATED);
        return response(ownerId, report);
    }

    private void generateInto(UUID ownerId, Report report, GenerateReportRequest r, ReportVersion.Origin origin) {
        validateVariant(r);
        AiContracts.ProviderInfo info = gateway.ensureAllowed(ownerId, false);
        UserPreferences prefs = preferences.getEntity(ownerId);
        String language = r.language() != null ? r.language() : prefs.getLanguage();
        ZoneId zone = TimeService.zoneOrDefault(prefs.getTimeZone());
        ReportContextBuilder.BuiltContext built = contextBuilder.build(ownerId, r, language, time.today(zone), zone);
        String variant = resolveVariant(r);
        String instructions = r.instructions() == null ? null : built.pseudonymizer().pseudonymize(r.instructions());
        AiContracts.ReportRequest aiRequest = new AiContracts.ReportRequest(r.reportType().name(), variant, language,
                r.tone() == null ? "BALANCED_CONSTRUCTIVE" : r.tone(), instructions, built.periodStart(),
                built.periodEnd(), built.context());
        String dedupe = Hashing.sha256Hex(report.getId() + ":" + toJson(aiRequest));
        AiContracts.ReportResponse ai = gateway.execute(ownerId, "REPORT_" + r.reportType().name(), dedupe,
                () -> client.generateReport(aiRequest), AiContracts.ReportResponse::usage);

        Set<ReportSourceReference> refs = validateReferences(report, ai, built.refs());
        String title = built.pseudonymizer().reidentify(blankOr(ai.title(), r.reportType().name()));
        String content = render(title, ai, built, language);
        List<String> warnings = new ArrayList<>(new LinkedHashSet<>(concat(built.deterministicWarnings(),
                ai.warnings() == null ? List.of() : ai.warnings())));

        report.setTitle(truncate(title, 200));
        report.setTeamMemberId(built.subject() != null ? built.subject().getId() : null);
        report.setStrategicIdeaId(r.strategicIdeaId());
        report.setAchievementId(r.achievementId());
        report.setPeriodStart(built.periodStart());
        report.setPeriodEnd(built.periodEnd());
        report.setLanguage(language);
        report.setTone(r.tone());
        report.setVariant(variant);
        report.setParameters(toJson(r));
        report.setStatus(Report.Status.GENERATED);
        report.setPromptVersion(ai.promptVersion());
        report.setAiProvider(ai.usage() == null ? info.provider() : ai.usage().provider());
        report.setAiModel(ai.usage() == null ? info.model() : ai.usage().model());
        report.setSimulated(ai.usage() != null ? ai.usage().simulated() : info.simulated());
        report.setWarnings(toJson(warnings));
        report.setGeneratedAt(time.now());
        report.setReviewedAt(null);
        int next = report.getCurrentVersion() + 1;
        report.setCurrentVersion(next);
        reports.save(report);
        reports.flush();
        versions.save(new ReportVersion(report.getId(), next, content, origin, time.now()));
        references.deleteAll(references.findAllByReportId(report.getId()));
        references.flush();
        references.saveAll(refs);
        reports.flush();
    }

    /**
     * Every reference returned by the AI (listed or inline) must be one we supplied for this request.
     * Unknown references indicate fabricated evidence, so the whole output is rejected and nothing is stored.
     */
    private Set<ReportSourceReference> validateReferences(Report report, AiContracts.ReportResponse ai, RefRegistry registry) {
        if (ai.sections() == null || ai.sections().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "ai-invalid-output", "The AI response did not contain any sections");
        }
        Set<String> cited = new LinkedHashSet<>(ai.references() == null ? List.of() : ai.references());
        for (AiContracts.Section s : ai.sections()) {
            Matcher m = INLINE_REF.matcher(s.content() == null ? "" : s.content());
            while (m.find()) {
                cited.add(m.group(1));
            }
        }
        Set<ReportSourceReference> result = new HashSet<>();
        for (String ref : cited) {
            RefRegistry.Target target = registry.resolve(ref);
            if (target == null) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "ai-invalid-reference",
                        "The AI response referenced a source record that was not provided");
            }
            result.add(new ReportSourceReference(report.getId(), target.type(), target.id()));
        }
        return result;
    }

    private String render(String title, AiContracts.ReportResponse ai, ReportContextBuilder.BuiltContext built, String lang) {
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(title).append("\n\n");
        boolean simulated = ai.usage() != null && ai.usage().simulated();
        if (simulated) {
            sb.append("> ").append("tr".equals(lang)
                    ? "SİMÜLE EDİLMİŞ ÇIKTI — geliştirme amaçlı deterministik sağlayıcı tarafından üretildi."
                    : "SIMULATED OUTPUT — produced by the deterministic development provider.").append("\n\n");
        }
        sb.append("> ").append("tr".equals(lang)
                ? "Yapay zekâ destekli taslaktır. Paylaşmadan önce gözden geçirin; istihdam kararı yerine geçmez."
                : "AI-assisted draft. Review before sharing; it is not a substitute for an employment decision.").append("\n\n");
        for (AiContracts.Section s : ai.sections()) {
            sb.append("## ").append(built.pseudonymizer().reidentify(blankOr(s.heading(), s.key()))).append("\n\n");
            sb.append(built.pseudonymizer().reidentify(blankOr(s.content(), "-")).trim()).append("\n\n");
        }
        if (ai.clarificationQuestions() != null && !ai.clarificationQuestions().isEmpty()) {
            sb.append("## ").append("tr".equals(lang) ? "Netleştirme Soruları" : "Clarification Questions").append("\n\n");
            ai.clarificationQuestions().forEach(q -> sb.append("- ").append(built.pseudonymizer().reidentify(q)).append("\n"));
            sb.append("\n");
        }
        return sb.toString().trim() + "\n";
    }

    // ---------------------------------------------------------------- lifecycle

    @Transactional
    public ReportResponse createManual(UUID ownerId, ManualReportRequest r) {
        team.requireOwnedIfPresent(ownerId, r.teamMemberId());
        Report report = new Report(ownerId, r.reportType());
        report.setTitle(r.title().trim());
        report.setTeamMemberId(r.teamMemberId());
        report.setStrategicIdeaId(r.strategicIdeaId());
        report.setPeriodStart(r.periodStart());
        report.setPeriodEnd(r.periodEnd());
        report.setLanguage(r.language() == null ? preferences.getEntity(ownerId).getLanguage() : r.language());
        report.setStatus(Report.Status.DRAFT);
        report.setCurrentVersion(1);
        reports.save(report);
        reports.flush();
        versions.save(new ReportVersion(report.getId(), 1, r.content(), ReportVersion.Origin.MANUAL, time.now()));
        return response(ownerId, report);
    }

    /** Saves an edit as a new version; the original generated version is always preserved. */
    @Transactional
    public ReportResponse updateContent(UUID ownerId, UUID id, UpdateContentRequest r) {
        Report report = require(ownerId, id);
        ConflictException.checkVersion(r.version(), report.getVersion());
        if (report.getStatus() == Report.Status.ARCHIVED) {
            throw new ConflictException("report-archived", "Archived reports cannot be edited");
        }
        int next = report.getCurrentVersion() + 1;
        report.setCurrentVersion(next);
        report.setTitle(r.title().trim());
        report.setStatus(Report.Status.DRAFT);
        report.setReviewedAt(null);
        versions.save(new ReportVersion(report.getId(), next, r.content(),
                "REFINED".equals(r.origin()) ? ReportVersion.Origin.REFINED : ReportVersion.Origin.EDITED, time.now()));
        reports.flush();
        return response(ownerId, report);
    }

    @Transactional
    public ReportResponse markReviewed(UUID ownerId, UUID id) {
        Report report = require(ownerId, id);
        if (report.getStatus() == Report.Status.ARCHIVED) {
            throw new ConflictException("report-archived", "Archived reports cannot be reviewed");
        }
        report.setStatus(Report.Status.REVIEWED);
        report.setReviewedAt(time.now());
        reports.flush();
        audit.record(ownerId, "REPORT_REVIEWED", "REPORT", id);
        return response(ownerId, report);
    }

    @Transactional
    public ReportResponse archive(UUID ownerId, UUID id) {
        Report report = require(ownerId, id);
        report.setStatus(Report.Status.ARCHIVED);
        reports.flush();
        return response(ownerId, report);
    }

    @Transactional
    public void delete(UUID ownerId, UUID id) {
        reports.delete(require(ownerId, id));
        audit.record(ownerId, "REPORT_DELETED", "REPORT", id);
    }

    /**
     * Exports the current version as Markdown or plain text. Sensitive employee reports must be reviewed first;
     * reports are never sent anywhere automatically.
     */
    @Transactional(readOnly = true)
    public ExportResponse export(UUID ownerId, UUID id, String format) {
        Report report = require(ownerId, id);
        if (report.getReportType().isEmployeeReport() && report.getStatus() != Report.Status.REVIEWED) {
            throw new ConflictException("review-required", "Employee reports must be marked as reviewed before sharing");
        }
        String content = currentContent(report);
        boolean markdown = !"text".equalsIgnoreCase(format);
        String body = markdown ? content : MarkdownText.toPlainText(content);
        String fileName = report.getReportType().name().toLowerCase() + "-" + report.getId().toString().substring(0, 8)
                + (markdown ? ".md" : ".txt");
        return new ExportResponse(markdown ? "markdown" : "text", fileName, body);
    }

    @Transactional(readOnly = true)
    public RefineReportResponse refine(UUID ownerId, UUID id, String instruction, String text) {
        Report report = require(ownerId, id);
        String source = text != null && !text.isBlank() ? text : currentContent(report);
        var refined = coach.refine(ownerId, source, instruction, report.getLanguage());
        return new RefineReportResponse(source, refined.refined(), refined.simulated());
    }

    // ---------------------------------------------------------------- helpers

    private ReportResponse response(UUID ownerId, Report r) {
        TeamMember member = r.getTeamMemberId() == null ? null
                : team.byIds(ownerId, Set.of(r.getTeamMemberId())).get(r.getTeamMemberId());
        List<ReportVersion> all = versions.findAllByReportIdOrderByVersionNumberAsc(r.getId());
        String content = all.stream().filter(v -> v.getVersionNumber() == r.getCurrentVersion()).findFirst()
                .map(ReportVersion::getContent).orElse("");
        List<ReferenceResponse> refs = labeler.label(ownerId, references.findAllByReportId(r.getId()));
        return new ReportResponse(summary(r, member), content, readWarnings(r.getWarnings()), refs,
                all.stream().map(v -> new VersionSummary(v.getVersionNumber(), v.getOrigin(), v.getCreatedAt())).toList(),
                r.getPromptVersion(), r.getAiProvider(), r.getAiModel(), r.getReportType().isEmployeeReport());
    }

    private static ReportSummary summary(Report r, TeamMember member) {
        return new ReportSummary(r.getId(), r.getReportType(), r.getTitle(), r.getTeamMemberId(),
                member == null ? null : member.preferredName(), r.getStrategicIdeaId(), r.getAchievementId(),
                r.getPeriodStart(), r.getPeriodEnd(), r.getLanguage(), r.getTone(), r.getVariant(), r.getStatus(),
                r.getCurrentVersion(), r.getGeneratedAt() != null, r.isSimulated(), r.getGeneratedAt(),
                r.getReviewedAt(), r.getCreatedAt(), r.getUpdatedAt(), r.getVersion() == null ? 0 : r.getVersion());
    }

    private String currentContent(Report r) {
        return versions.findByReportIdAndVersionNumber(r.getId(), r.getCurrentVersion())
                .map(ReportVersion::getContent).orElse("");
    }

    private Report require(UUID ownerId, UUID id) {
        return reports.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> NotFoundException.of("report"));
    }

    private static void validateVariant(GenerateReportRequest r) {
        if (r.variant() == null) {
            return;
        }
        List<String> allowed = switch (r.reportType()) {
            case ACHIEVEMENT_NARRATIVE -> ReportDtos.ACHIEVEMENT_FORMATS;
            case STRATEGY_ANALYSIS -> ReportDtos.STRATEGY_MODES;
            default -> List.of();
        };
        if (!allowed.contains(r.variant())) {
            throw new BadRequestException("invalid-variant", "Unsupported variant for this report type");
        }
    }

    private static String resolveVariant(GenerateReportRequest r) {
        if (r.variant() != null) {
            return r.variant();
        }
        return switch (r.reportType()) {
            case ACHIEVEMENT_NARRATIVE -> "EXECUTIVE_SUMMARY";
            case STRATEGY_ANALYSIS -> "VISION_BUILDER";
            default -> null;
        };
    }

    private GenerateReportRequest readParameters(String json) {
        try {
            return mapper.readValue(json, GenerateReportRequest.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored report parameters are unreadable", e);
        }
    }

    private List<String> readWarnings(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            return mapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private String toJson(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> l = new ArrayList<>(a);
        l.addAll(b);
        return l;
    }

    private static String blankOr(String s, String fallback) {
        return s == null || s.isBlank() ? fallback : s;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
