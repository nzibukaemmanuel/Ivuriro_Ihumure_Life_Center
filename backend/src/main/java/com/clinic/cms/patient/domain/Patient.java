package com.clinic.cms.patient.domain;

import com.clinic.cms.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * A person registered at the clinic. Never hard-deleted: archive instead, because clinical and
 * financial records will point at the patient. Text is trimmed here and the national ID is stored
 * in upper case so the same person cannot be entered twice by differing capitalisation.
 */
@Getter
@Entity
@Table(name = "patients")
public class Patient extends AuditableEntity {

    @Column(name = "clinic_id")
    private UUID clinicId;

    /** Assigned by the database from a sequence (for example IIL-000042). */
    @Generated(event = EventType.INSERT)
    @Column(name = "patient_number", nullable = false, insertable = false, updatable = false, length = 20)
    private String patientNumber;

    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 80)
    private String lastName;

    @Column(name = "other_names", length = 80)
    private String otherNames;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Sex sex;

    @Column(name = "date_of_birth", nullable = false)
    private LocalDate dateOfBirth;

    @Column(name = "dob_estimated", nullable = false)
    private boolean dobEstimated;

    @Column(length = 20)
    private String phone;

    @Column(name = "alternative_phone", length = 20)
    private String alternativePhone;

    @Column(length = 254)
    private String email;

    @Column(name = "national_id", length = 20)
    private String nationalId;

    @Column(length = 80)
    private String district;

    @Column(length = 200)
    private String address;

    @Column(name = "next_of_kin_name", length = 150)
    private String nextOfKinName;

    @Column(name = "next_of_kin_relationship", length = 60)
    private String nextOfKinRelationship;

    @Column(name = "next_of_kin_phone", length = 20)
    private String nextOfKinPhone;

    @Column(name = "blood_group", length = 3)
    private String bloodGroup;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PatientStatus status = PatientStatus.ACTIVE;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "archived_by")
    private UUID archivedBy;

    @Column(name = "archive_reason", length = 300)
    private String archiveReason;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    protected Patient() {
        // for JPA
    }

    public Patient(PatientDetails details, UUID actorId) {
        applyDetails(details);
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    public void update(PatientDetails details, UUID actorId) {
        applyDetails(details);
        this.updatedBy = actorId;
    }

    public void archive(UUID actorId) {
        archive(actorId, null);
    }

    public void archive(UUID actorId, String reason) {
        if (status == PatientStatus.ARCHIVED) {
            return;
        }
        this.status = PatientStatus.ARCHIVED;
        this.archiveReason = clean(reason);
        this.archivedAt = Instant.now();
        this.archivedBy = actorId;
        this.updatedBy = actorId;
    }

    public void restore(UUID actorId) {
        this.status = PatientStatus.ACTIVE;
        this.archivedAt = null;
        this.archivedBy = null;
        this.archiveReason = null;
        this.updatedBy = actorId;
    }

    /** The current editable details, used to work out which fields an update changed. */
    public PatientDetails details() {
        return new PatientDetails(firstName, lastName, otherNames, sex, dateOfBirth, dobEstimated, phone,
                alternativePhone, email, nationalId, district, address, nextOfKinName, nextOfKinRelationship,
                nextOfKinPhone, bloodGroup);
    }

    public boolean isArchived() {
        return status == PatientStatus.ARCHIVED;
    }

    private void applyDetails(PatientDetails d) {
        this.firstName = clean(d.firstName());
        this.lastName = clean(d.lastName());
        this.otherNames = clean(d.otherNames());
        this.sex = d.sex();
        this.dateOfBirth = d.dateOfBirth();
        this.dobEstimated = d.dobEstimated();
        this.phone = clean(d.phone());
        this.alternativePhone = clean(d.alternativePhone());
        this.email = lower(clean(d.email()));
        this.nationalId = upper(clean(d.nationalId()));
        this.district = clean(d.district());
        this.address = clean(d.address());
        this.nextOfKinName = clean(d.nextOfKinName());
        this.nextOfKinRelationship = clean(d.nextOfKinRelationship());
        this.nextOfKinPhone = clean(d.nextOfKinPhone());
        this.bloodGroup = upper(clean(d.bloodGroup()));
    }

    /** Trims, and turns blank into null so "no value" is stored one way only. */
    private static String clean(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String upper(String s) {
        return s == null ? null : s.toUpperCase(Locale.ROOT);
    }

    private static String lower(String s) {
        return s == null ? null : s.toLowerCase(Locale.ROOT);
    }
}
