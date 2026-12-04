package com.clinic.cms.laboratory.infrastructure;

import com.clinic.cms.laboratory.domain.LabTest;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LabTestRepository extends JpaRepository<LabTest, UUID> {

    List<LabTest> findByActiveTrueOrderByNameAsc();
}
