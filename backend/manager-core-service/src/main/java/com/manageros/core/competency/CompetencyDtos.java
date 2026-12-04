package com.manageros.core.competency;

import com.manageros.core.team.TeamMember;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class CompetencyDtos {

    private CompetencyDtos() {
    }

    public record CompetencyRequest(@NotBlank @Size(max = 120) String name, TeamMember.Role applicableRole,
                                    Integer sortOrder, Long version) {
    }

    public record CompetencyResponse(UUID id, String code, String name, TeamMember.Role applicableRole,
                                     boolean archived, int sortOrder, boolean builtIn, long version) {

        public static CompetencyResponse from(Competency c) {
            return new CompetencyResponse(c.getId(), c.getCode(), c.getName(), c.getApplicableRole(), c.isArchived(),
                    c.getSortOrder(), c.getCode() != null, c.getVersion() == null ? 0 : c.getVersion());
        }
    }
}
