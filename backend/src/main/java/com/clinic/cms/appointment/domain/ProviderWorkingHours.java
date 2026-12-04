package com.clinic.cms.appointment.domain;

import com.clinic.cms.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;

/** One block of a provider's weekly working hours, cut into appointment slots of {@code slotMinutes}. */
@Getter
@Entity
@Table(name = "provider_working_hours")
public class ProviderWorkingHours extends AuditableEntity {

    @Column(name = "provider_id", nullable = false, updatable = false)
    private UUID providerId;

    /** ISO weekday, 1 = Monday ... 7 = Sunday. */
    @Column(nullable = false)
    private short weekday;

    @Column(name = "start_minute", nullable = false)
    private short startMinute;

    @Column(name = "end_minute", nullable = false)
    private short endMinute;

    @Column(name = "slot_minutes", nullable = false)
    private short slotMinutes;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    protected ProviderWorkingHours() {
        // for JPA
    }

    public ProviderWorkingHours(UUID providerId, DayOfWeek day, LocalTime start, LocalTime end, int slotMinutes,
                                UUID actorId) {
        this.providerId = providerId;
        this.weekday = (short) day.getValue();
        this.startMinute = (short) minutes(start);
        this.endMinute = (short) minutes(end);
        this.slotMinutes = (short) slotMinutes;
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    public DayOfWeek day() {
        return DayOfWeek.of(weekday);
    }

    private static int minutes(LocalTime t) {
        return t.getHour() * 60 + t.getMinute();
    }
}
