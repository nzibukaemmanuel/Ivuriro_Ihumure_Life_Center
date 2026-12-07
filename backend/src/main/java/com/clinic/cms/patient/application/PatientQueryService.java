package com.clinic.cms.patient.application;

import com.clinic.cms.common.error.BadRequestException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientStatus;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reading patient records. Looking at someone's record is itself recorded in the audit log (who looked,
 * at which patient, when), so these methods are deliberately not read-only transactions: the audit row
 * is written in the same transaction, and if it cannot be written the read does not happen.
 */
@Service
@RequiredArgsConstructor
public class PatientQueryService {

    private static final Set<String> SORTABLE =
            Set.of("lastName", "firstName", "patientNumber", "createdAt", "dateOfBirth");
    private static final int MAX_WORDS = 5;

    private final PatientRepository patients;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Transactional
    public PatientView get(UUID actorId, UUID id) {
        Patient patient = patients.findById(id).orElseThrow(() -> new NotFoundException("Patient not found"));
        events.publishEvent(new PatientEvent.Viewed(actorId, id));
        return PatientView.from(patient, today());
    }

    @Transactional
    public Page<PatientSummary> search(UUID actorId, PatientSearch search, Pageable pageable) {
        pageable.getSort().forEach(order -> {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new BadRequestException("INVALID_SORT",
                        "Sort must be one of: " + String.join(", ", new TreeSet<>(SORTABLE)));
            }
        });
        PatientStatus status = search.status() == null ? PatientStatus.ACTIVE : search.status();
        List<String> words = words(search.text());
        // Same-name patients must not swap places between pages, so the id is always the last tie-breaker.
        Pageable stable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                pageable.getSort().and(Sort.by("id")));

        Page<Patient> page = patients.findAll(toSpec(words, status, search.registeredFrom(), search.registeredTo()), stable);

        List<String> filters = new ArrayList<>();
        if (!words.isEmpty()) {
            filters.add("text");
        }
        if (search.status() != null) {
            filters.add("status");
        }
        if (search.registeredFrom() != null || search.registeredTo() != null) {
            filters.add("registered");
        }
        events.publishEvent(new PatientEvent.Searched(actorId, filters, page.getNumberOfElements()));
        LocalDate today = today();
        return page.map(p -> PatientSummary.from(p, today));
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static List<String> words(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String[] parts = text.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length > MAX_WORDS) {
            throw new BadRequestException("SEARCH_TOO_LONG", "Use at most " + MAX_WORDS + " search words");
        }
        return List.of(parts);
    }

    private static final java.time.ZoneId CLINIC_ZONE = java.time.ZoneId.of("Africa/Kampala");

    private static Specification<Patient> toSpec(List<String> words, PatientStatus status, LocalDate from, LocalDate to) {
        return (root, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(root.get("status"), status));
            if (from != null) {
                all.add(cb.greaterThanOrEqualTo(root.<java.time.Instant>get("createdAt"), from.atStartOfDay(CLINIC_ZONE).toInstant()));
            }
            if (to != null) {
                all.add(cb.lessThan(root.<java.time.Instant>get("createdAt"), to.plusDays(1).atStartOfDay(CLINIC_ZONE).toInstant()));
            }
            for (String word : words) {
                String like = "%" + escape(word) + "%";
                List<Predicate> any = new ArrayList<>();
                for (String field : List.of("firstName", "lastName", "otherNames", "patientNumber")) {
                    any.add(cb.like(cb.lower(root.get(field)), like, '\\'));
                }
                any.add(cb.like(cb.lower(root.get("nationalId")), like, '\\'));
                String digits = phoneDigits(word);
                if (digits != null) {
                    any.add(cb.like(root.get("phone"), "%" + digits + "%"));
                }
                all.add(cb.or(any.toArray(Predicate[]::new)));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    /**
     * For a word that looks like part of a phone number, the digits to look for in the stored +256 form.
     * "0700123" and "256700123" both become "700123". Anything shorter than 4 digits is too vague to be a phone.
     */
    static String phoneDigits(String word) {
        if (!word.matches("[+0-9]+")) {
            return null;
        }
        String d = word.replace("+", "");
        if (d.startsWith("256")) {
            d = d.substring(3);
        } else if (d.startsWith("0")) {
            d = d.substring(1);
        }
        return d.length() >= 4 ? d : null;
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
