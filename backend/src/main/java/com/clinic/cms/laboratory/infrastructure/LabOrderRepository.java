package com.clinic.cms.laboratory.infrastructure;

import com.clinic.cms.laboratory.domain.LabOrder;
import com.clinic.cms.laboratory.domain.LabOrderStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LabOrderRepository extends JpaRepository<LabOrder, UUID> {

    List<LabOrder> findByVisitIdOrderByOrderedAtAscIdAsc(UUID visitId);

    List<LabOrder> findTop200ByPatientIdOrderByOrderedAtDescIdDesc(UUID patientId);

    /** The lab's worklist: oldest first so nothing waits behind newer work. */
    List<LabOrder> findTop300ByStatusInOrderByOrderedAtAscIdAsc(Collection<LabOrderStatus> statuses);

    /** Finished work, newest first. */
    List<LabOrder> findTop100ByStatusOrderByVerifiedAtDescIdDesc(LabOrderStatus status);
}
