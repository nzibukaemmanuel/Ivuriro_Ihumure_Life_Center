package com.clinic.cms.laboratory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;

/** One test the laboratory offers, with the range a normal numeric result falls in. Reference data. */
@Getter
@Entity
@Table(name = "lab_tests")
public class LabTest {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false, length = 20)
    private String code;

    @Column(nullable = false, updatable = false, length = 100)
    private String name;

    @Column(nullable = false, updatable = false, length = 40)
    private String specimen;

    @Column(name = "result_type", nullable = false, updatable = false, length = 8)
    private String resultType;

    @Column(updatable = false, length = 20)
    private String unit;

    @Column(name = "ref_low", updatable = false)
    private BigDecimal refLow;

    @Column(name = "ref_high", updatable = false)
    private BigDecimal refHigh;

    @Column(name = "ref_text", updatable = false, length = 100)
    private String refText;

    @Column(nullable = false, updatable = false)
    private boolean active;

    protected LabTest() {
        // for JPA
    }

    public boolean isNumeric() {
        return "NUMERIC".equals(resultType);
    }

    /** A readable normal range, such as "12.0 to 17.5 g/dL" or "Negative". */
    public String referenceRange() {
        if (isNumeric() && refLow != null && refHigh != null) {
            return refLow.stripTrailingZeros().toPlainString() + " to " + refHigh.stripTrailingZeros().toPlainString()
                    + (unit == null ? "" : " " + unit);
        }
        return refText;
    }
}
