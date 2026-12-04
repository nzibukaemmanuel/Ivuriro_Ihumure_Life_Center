package com.clinic.cms.laboratory.application;

import com.clinic.cms.clinical.application.VisitLookup;
import com.clinic.cms.clinical.application.VisitLookup.VisitBrief;
import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.laboratory.application.LabOrderView.PersonRef;
import com.clinic.cms.laboratory.application.LabOrderView.Result;
import com.clinic.cms.laboratory.application.LabOrderView.TestRef;
import com.clinic.cms.laboratory.domain.LabOrder;
import com.clinic.cms.laboratory.domain.LabOrderStatus;
import com.clinic.cms.laboratory.domain.LabPriority;
import com.clinic.cms.laboratory.domain.LabTest;
import com.clinic.cms.laboratory.infrastructure.LabOrderRepository;
import com.clinic.cms.laboratory.infrastructure.LabTestRepository;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lab orders. The visit's own doctor orders tests; nurses and technicians record collection; technicians enter and
 * verify results. Verification may be done by the person who entered the result (small clinics have one technician);
 * both people are recorded either way.
 */
@Service
@RequiredArgsConstructor
public class LabService {

    private static final String VALUE = "value";
    private static final BigDecimal MAX_NUMERIC = new BigDecimal("1000000");
    private static final Set<LabOrderStatus> OPEN = Set.of(LabOrderStatus.ORDERED, LabOrderStatus.COLLECTED, LabOrderStatus.RESULTED);

    private final LabOrderRepository orders;
    private final LabTestRepository tests;
    private final VisitLookup visits;
    private final PatientLookup patients;
    private final StaffDirectory staff;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<TestRef> catalogue() {
        return tests.findByActiveTrueOrderByNameAsc().stream()
                .map(t -> new TestRef(t.getId(), t.getCode(), t.getName(), t.getSpecimen(), t.getUnit(), t.referenceRange(), t.isNumeric()))
                .toList();
    }

    @Transactional
    public LabOrderView order(UUID actorId, UUID visitId, UUID testId, String priority, String note) {
        VisitBrief visit = visits.find(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        if (!visit.providerId().equals(actorId)) {
            throw new AccessDeniedException("Only the doctor this patient is with can order tests");
        }
        if (visit.completed()) {
            throw new BusinessRuleException("VISIT_COMPLETED", "This visit is finished. Tests can no longer be ordered for it");
        }
        LabTest test = tests.findById(testId).filter(LabTest::isActive).orElseThrow(() -> new FieldValidationException(
                List.of(new FieldViolation("testId", "Choose a test from the list"))));
        LabPriority level = priority == null || priority.isBlank() ? LabPriority.ROUTINE : parsePriority(priority);
        LabOrder saved = orders.saveAndFlush(new LabOrder(visitId, visit.patientId(), test.getId(), level,
                note == null || note.isBlank() ? null : note.trim(), actorId));
        events.publishEvent(new LabEvent.Ordered(actorId, saved.getId(), visitId, test.getCode(), level.name()));
        return one(saved);
    }

    @Transactional
    public List<LabOrderView> forVisit(UUID actorId, UUID visitId) {
        visits.find(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        List<LabOrder> found = orders.findByVisitIdOrderByOrderedAtAscIdAsc(visitId);
        events.publishEvent(new LabEvent.VisitOrdersViewed(actorId, visitId, found.size()));
        return views(found);
    }

    /** The lab's work: everything still open (default), or recently verified results. */
    @Transactional
    public List<LabOrderView> worklist(UUID actorId, LabOrderStatus status) {
        List<LabOrder> found;
        if (status == null) {
            found = orders.findTop300ByStatusInOrderByOrderedAtAscIdAsc(OPEN);
        } else if (status == LabOrderStatus.VERIFIED) {
            found = orders.findTop100ByStatusOrderByVerifiedAtDescIdDesc(status);
        } else {
            found = orders.findTop300ByStatusInOrderByOrderedAtAscIdAsc(Set.of(status));
        }
        List<LabOrder> sorted = new ArrayList<>(found);
        if (status == null) {
            // urgent first, then oldest first
            sorted.sort((a, b) -> a.getPriority() != b.getPriority() ? a.getPriority().compareTo(b.getPriority())
                    : a.getOrderedAt().compareTo(b.getOrderedAt()));
        }
        events.publishEvent(new LabEvent.WorklistViewed(actorId, sorted.size()));
        return views(sorted);
    }

    @Transactional
    public LabOrderView collect(UUID actorId, UUID orderId, long expectedVersion) {
        LabOrder o = load(orderId, expectedVersion);
        o.collect(actorId, clock.instant());
        LabOrder saved = orders.saveAndFlush(o);
        events.publishEvent(new LabEvent.Collected(actorId, saved.getId()));
        return one(saved);
    }

    @Transactional
    public LabOrderView recordResult(UUID actorId, UUID orderId, long expectedVersion, String value, Boolean abnormal, String comment) {
        LabOrder o = load(orderId, expectedVersion);
        LabTest test = tests.findById(o.getTestId()).orElseThrow();
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new FieldValidationException(List.of(new FieldViolation(VALUE, "Enter the result")));
        }
        Interpreted r = interpret(test, trimmed, abnormal);
        o.recordResult(r.stored(), r.flag(), comment == null || comment.isBlank() ? null : comment.trim(), actorId, clock.instant());
        LabOrder saved = orders.saveAndFlush(o);
        events.publishEvent(new LabEvent.Resulted(actorId, saved.getId(), r.flag()));
        return one(saved);
    }

    private record Interpreted(String stored, String flag) { }

    /** A numeric result is checked and flagged against the test's range; a text result is flagged by the technician. */
    private static Interpreted interpret(LabTest test, String value, Boolean abnormal) {
        if (!test.isNumeric()) {
            return new Interpreted(value, Boolean.TRUE.equals(abnormal) ? "ABNORMAL" : "NORMAL");
        }
        BigDecimal number;
        try {
            number = new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new FieldValidationException(List.of(new FieldViolation(VALUE, "Enter a number, for example 12.5")));
        }
        if (number.signum() < 0 || number.compareTo(MAX_NUMERIC) > 0) {
            throw new FieldValidationException(List.of(new FieldViolation(VALUE, "That number is outside what this test can report")));
        }
        String flag = "NORMAL";
        if (test.getRefLow() != null && number.compareTo(test.getRefLow()) < 0) {
            flag = "LOW";
        } else if (test.getRefHigh() != null && number.compareTo(test.getRefHigh()) > 0) {
            flag = "HIGH";
        }
        return new Interpreted(number.stripTrailingZeros().toPlainString(), flag);
    }

    @Transactional
    public LabOrderView verify(UUID actorId, UUID orderId, long expectedVersion) {
        LabOrder o = load(orderId, expectedVersion);
        o.verify(actorId, clock.instant());
        LabOrder saved = orders.saveAndFlush(o);
        LabOrderView view = one(saved);
        events.publishEvent(new LabEvent.Verified(actorId, saved.getId(), saved.getResultFlag(), saved.getOrderedBy(),
                saved.getVisitId(), view.test().code()));
        return view;
    }

    @Transactional
    public LabOrderView cancel(UUID actorId, UUID orderId, long expectedVersion, String reason) {
        LabOrder o = load(orderId, expectedVersion);
        if (!o.getOrderedBy().equals(actorId)) {
            throw new AccessDeniedException("Only the doctor who ordered this test can cancel it");
        }
        if (reason == null || reason.isBlank()) {
            throw new FieldValidationException(List.of(new FieldViolation("reason", "Say why the test is being cancelled")));
        }
        o.cancel(reason.trim(), actorId, clock.instant());
        LabOrder saved = orders.saveAndFlush(o);
        events.publishEvent(new LabEvent.Cancelled(actorId, saved.getId()));
        return one(saved);
    }

    // ---- helpers ----

    private LabOrder load(UUID orderId, long expectedVersion) {
        LabOrder o = orders.findById(orderId).orElseThrow(() -> new NotFoundException("Lab order not found"));
        if (o.getVersion() != expectedVersion) {
            throw new ObjectOptimisticLockingFailureException(LabOrder.class, orderId);
        }
        return o;
    }

    private static LabPriority parsePriority(String priority) {
        try {
            return LabPriority.valueOf(priority.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new FieldValidationException(List.of(new FieldViolation("priority", "Priority must be ROUTINE or URGENT")));
        }
    }

    private LabOrderView one(LabOrder o) {
        return views(List.of(o)).get(0);
    }

    private List<LabOrderView> views(Collection<LabOrder> list) {
        Map<UUID, LabTest> byTest = tests.findAllById(list.stream().map(LabOrder::getTestId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(LabTest::getId, t -> t));
        Map<UUID, PatientBrief> people = patients.findAll(list.stream().map(LabOrder::getPatientId).distinct().toList());
        Set<UUID> staffIds = new HashSet<>();
        for (LabOrder o : list) {
            staffIds.add(o.getOrderedBy());
            for (UUID id : new UUID[] {o.getCollectedBy(), o.getResultedBy(), o.getVerifiedBy()}) {
                if (id != null) {
                    staffIds.add(id);
                }
            }
        }
        Map<UUID, String> names = new HashMap<>();
        staffIds.forEach(id -> names.put(id, staff.find(id).map(StaffMember::fullName).orElse("Unknown")));

        return list.stream().map(o -> {
            LabTest t = byTest.get(o.getTestId());
            PatientBrief p = people.get(o.getPatientId());
            Result result = o.getResultValue() == null ? null
                    : new Result(o.getResultValue(), o.getResultFlag(), o.getResultComment(), o.getResultedAt(), names.get(o.getResultedBy()));
            return new LabOrderView(o.getId(), o.getVisitId(),
                    new PersonRef(o.getPatientId(), p == null ? "" : p.patientNumber(), p == null ? "Unknown patient" : p.fullName()),
                    new TestRef(t.getId(), t.getCode(), t.getName(), t.getSpecimen(), t.getUnit(), t.referenceRange(), t.isNumeric()),
                    o.getPriority().name(), o.getClinicalNote(), o.getStatus().name(), o.getOrderedAt(), names.get(o.getOrderedBy()),
                    o.getCollectedAt(), o.getCollectedBy() == null ? null : names.get(o.getCollectedBy()), result,
                    o.getVerifiedAt(), o.getVerifiedBy() == null ? null : names.get(o.getVerifiedBy()), o.getCancelReason(),
                    o.getVersion());
        }).toList();
    }
}
