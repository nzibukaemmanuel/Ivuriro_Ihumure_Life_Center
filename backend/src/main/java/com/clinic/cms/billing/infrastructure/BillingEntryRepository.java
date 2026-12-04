package com.clinic.cms.billing.infrastructure;

import com.clinic.cms.billing.domain.BillingEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillingEntryRepository extends JpaRepository<BillingEntry, UUID> {

    /** The newest entries first; an entry and its reversal (always newer) therefore appear together. */
    List<BillingEntry> findTop200ByPatientIdOrderByRecordedAtDescIdDesc(UUID patientId);

    boolean existsByReversesId(UUID entryId);
}
