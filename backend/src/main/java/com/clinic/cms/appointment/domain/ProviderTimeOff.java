package com.clinic.cms.appointment.domain;

import com.clinic.cms.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/** A period when a provider cannot see patients (leave, training, a public holiday). */
@Getter
@Entity
@Table(name = "provider_time_off")
public class ProviderTimeOff extends AuditableEntity {

    @Column(name = "provider_id", nullable = false, updatable = false)
    private UUID providerId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(length = 200)
    private String reason;

    @Column(name = "created_by")
    private UUID createdBy;

    protected ProviderTimeOff() {
        // for JPA
    }

    public ProviderTimeOff(UUID providerId, Instant startsAt, Instant endsAt, String reason, UUID actorId) {
        this.providerId = providerId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.reason = reason == null || reason.isBlank() ? null : reason.trim();
        this.createdBy = actorId;
    }
}
