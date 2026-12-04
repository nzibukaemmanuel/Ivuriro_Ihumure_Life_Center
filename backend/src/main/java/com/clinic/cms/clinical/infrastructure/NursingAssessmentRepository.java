package com.clinic.cms.clinical.infrastructure;

import com.clinic.cms.clinical.domain.NursingAssessment;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NursingAssessmentRepository extends JpaRepository<NursingAssessment, UUID> {

    /** Newest first: the first element is the current assessment. */
    List<NursingAssessment> findByVisitIdOrderByRecordedAtDescIdDesc(UUID visitId);

    List<NursingAssessment> findByVisitIdInOrderByRecordedAtDescIdDesc(Collection<UUID> visitIds);
}
