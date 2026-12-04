package com.manageros.core.report;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportVersionRepository extends JpaRepository<ReportVersion, UUID> {

    List<ReportVersion> findAllByReportIdOrderByVersionNumberAsc(UUID reportId);

    Optional<ReportVersion> findByReportIdAndVersionNumber(UUID reportId, int versionNumber);
}
