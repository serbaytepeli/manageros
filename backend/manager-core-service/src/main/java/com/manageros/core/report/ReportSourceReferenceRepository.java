package com.manageros.core.report;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReportSourceReferenceRepository extends JpaRepository<ReportSourceReference, ReportSourceReference.Key> {

    List<ReportSourceReference> findAllByReportId(UUID reportId);

    @Query("select distinct r.reportId from ReportSourceReference r where r.sourceId in :sourceIds")
    List<UUID> findReportIdsBySourceIds(Collection<UUID> sourceIds);

    @Modifying
    @Query("delete from ReportSourceReference r where r.sourceId in :sourceIds")
    int deleteBySourceIds(Collection<UUID> sourceIds);
}
