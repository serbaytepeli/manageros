package com.manageros.core.report;

import com.manageros.core.achievement.AchievementService;
import com.manageros.core.observation.ObservationService;
import com.manageros.core.report.ReportDtos.ReferenceResponse;
import com.manageros.core.strategy.StrategicIdeaService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Resolves stored source references into display labels, skipping records deleted since generation. */
@Component
public class ReferenceLabeler {

    private final ObservationService observations;
    private final AchievementService achievements;
    private final StrategicIdeaService ideas;

    public ReferenceLabeler(ObservationService observations, AchievementService achievements, StrategicIdeaService ideas) {
        this.observations = observations;
        this.achievements = achievements;
        this.ideas = ideas;
    }

    @Transactional(readOnly = true)
    public List<ReferenceResponse> label(UUID ownerId, List<ReportSourceReference> refs) {
        List<ReferenceResponse> result = new ArrayList<>();
        for (ReportSourceReference r : refs) {
            try {
                switch (r.getSourceType()) {
                    case OBSERVATION -> {
                        var o = observations.get(ownerId, r.getSourceId());
                        result.add(new ReferenceResponse(r.getSourceType(), r.getSourceId(), o.title(), o.observedOn()));
                    }
                    case ACHIEVEMENT -> {
                        var a = achievements.get(ownerId, r.getSourceId());
                        result.add(new ReferenceResponse(r.getSourceType(), r.getSourceId(), a.title(), a.achievedOn()));
                    }
                    case STRATEGIC_IDEA -> {
                        var i = ideas.get(ownerId, r.getSourceId());
                        result.add(new ReferenceResponse(r.getSourceType(), r.getSourceId(), i.title(), null));
                    }
                    default -> result.add(new ReferenceResponse(r.getSourceType(), r.getSourceId(), null, null));
                }
            } catch (com.manageros.core.common.error.NotFoundException e) {
                // Source deleted after generation: the reference is omitted from the response.
            }
        }
        result.sort((a, b) -> {
            if (a.date() == null || b.date() == null) {
                return a.sourceType().compareTo(b.sourceType());
            }
            return a.date().compareTo(b.date());
        });
        return result;
    }
}
