package com.clinic.cms.clinical.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/** A later addition to a completed note, with who and when. Append-only. */
@Getter
@Entity
@Table(name = "consultation_addenda")
public class ConsultationAddendum {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "consultation_id", nullable = false, updatable = false)
    private UUID consultationId;

    @Column(nullable = false, updatable = false, length = 2000)
    private String body;

    @Generated(event = EventType.INSERT)
    @Column(name = "added_at", insertable = false, updatable = false)
    private Instant addedAt;

    @Column(name = "added_by", nullable = false, updatable = false)
    private UUID addedBy;

    protected ConsultationAddendum() {
        // for JPA
    }

    public ConsultationAddendum(UUID consultationId, String body, UUID addedBy) {
        this.consultationId = consultationId;
        this.body = body;
        this.addedBy = addedBy;
    }
}
