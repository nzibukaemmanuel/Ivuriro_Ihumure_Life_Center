package com.clinic.cms.clinical.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/** One set of readings taken by a nurse. Append-only: a correction is a new assessment, never an edit. */
@Getter
@Entity
@Table(name = "nursing_assessments")
public class NursingAssessment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "visit_id", nullable = false, updatable = false)
    private UUID visitId;

    @Column(name = "temperature_c", updatable = false)
    private BigDecimal temperatureC;

    @Column(name = "pulse_bpm", updatable = false)
    private Integer pulseBpm;

    @Column(name = "systolic_mmhg", updatable = false)
    private Integer systolicMmhg;

    @Column(name = "diastolic_mmhg", updatable = false)
    private Integer diastolicMmhg;

    @Column(name = "respiratory_rate", updatable = false)
    private Integer respiratoryRate;

    @Column(name = "oxygen_percent", updatable = false)
    private Integer oxygenPercent;

    @Column(name = "weight_kg", updatable = false)
    private BigDecimal weightKg;

    @Column(name = "height_cm", updatable = false)
    private BigDecimal heightCm;

    @Column(name = "pain_score", updatable = false)
    private Integer painScore;

    @Column(name = "chief_complaint", nullable = false, updatable = false, length = 300)
    private String chiefComplaint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private TriagePriority priority;

    @Column(updatable = false, length = 500)
    private String note;

    @Generated(event = EventType.INSERT)
    @Column(name = "recorded_at", insertable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private UUID recordedBy;

    protected NursingAssessment() {
        // for JPA
    }

    /** The readings as a plain value, so the service can pass them around without a long argument list. */
    public record Readings(BigDecimal temperatureC, Integer pulseBpm, Integer systolicMmhg, Integer diastolicMmhg,
                           Integer respiratoryRate, Integer oxygenPercent, BigDecimal weightKg, BigDecimal heightCm,
                           Integer painScore) {

        public boolean any() {
            return temperatureC != null || pulseBpm != null || systolicMmhg != null || respiratoryRate != null
                    || oxygenPercent != null || weightKg != null || heightCm != null || painScore != null;
        }
    }

    public NursingAssessment(UUID visitId, Readings r, String chiefComplaint, TriagePriority priority, String note,
                             UUID recordedBy) {
        this.visitId = visitId;
        this.temperatureC = r.temperatureC();
        this.pulseBpm = r.pulseBpm();
        this.systolicMmhg = r.systolicMmhg();
        this.diastolicMmhg = r.diastolicMmhg();
        this.respiratoryRate = r.respiratoryRate();
        this.oxygenPercent = r.oxygenPercent();
        this.weightKg = r.weightKg();
        this.heightCm = r.heightCm();
        this.painScore = r.painScore();
        this.chiefComplaint = chiefComplaint;
        this.priority = priority;
        this.note = note;
        this.recordedBy = recordedBy;
    }

    /** Body mass index to one decimal, when both weight and height were taken. */
    public BigDecimal bmi() {
        if (weightKg == null || heightCm == null) {
            return null;
        }
        BigDecimal metres = heightCm.movePointLeft(2);
        return weightKg.divide(metres.multiply(metres), 1, java.math.RoundingMode.HALF_UP);
    }
}
