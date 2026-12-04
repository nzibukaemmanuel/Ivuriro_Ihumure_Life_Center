package com.clinic.cms.pharmacy.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * All pharmacy SQL. Stock changes are single atomic statements that cannot take a batch below zero, so even two
 * pharmacists dispensing at the same moment can never sell the same tablet twice.
 */
@Repository
@RequiredArgsConstructor
public class PharmacyStore {

    private final JdbcClient jdbc;

    public record DrugRow(UUID id, String code, String name, String form, String strength, String unit, int reorderLevel,
                          long onHand, long expired, LocalDate nextExpiry) { }

    public record BatchRow(UUID id, UUID drugId, String batchNumber, LocalDate expiryDate, int quantityReceived,
                           int quantityOnHand, String supplier, Instant receivedAt, UUID receivedBy) { }

    public record RxRow(UUID id, UUID visitId, UUID patientId, UUID prescribedBy, String notes, String status,
                        String cancelReason, Instant createdAt) { }

    public record ItemRow(UUID id, UUID prescriptionId, UUID drugId, String dose, String frequency, int durationDays,
                          int quantity, String instructions, String status, Instant dispensedAt, UUID dispensedBy) { }

    public record Used(UUID batchId, String batchNumber, LocalDate expiryDate, int quantity) { }

    // ---- drugs and stock ----

    /** Every active drug with what is on hand (not expired) and what has expired on the shelf. */
    public List<DrugRow> drugs(LocalDate today) {
        return jdbc.sql("""
                select d.id, d.code, d.name, d.form, d.strength, d.unit, d.reorder_level,
                       coalesce(sum(b.quantity_on_hand) filter (where b.expiry_date >= :today), 0) as on_hand,
                       coalesce(sum(b.quantity_on_hand) filter (where b.expiry_date < :today), 0) as expired,
                       min(b.expiry_date) filter (where b.expiry_date >= :today and b.quantity_on_hand > 0) as next_expiry
                  from drugs d left join stock_batches b on b.drug_id = d.id
                 where d.active
                 group by d.id order by d.name, d.strength
                """).param("today", today).query(this::mapDrug).list();
    }

    public Optional<DrugRow> drug(UUID id, LocalDate today) {
        return drugs(today).stream().filter(d -> d.id().equals(id)).findFirst();
    }

    public List<BatchRow> batches(UUID drugId) {
        return jdbc.sql("select * from stock_batches where drug_id = :d order by expiry_date, id").param("d", drugId)
                .query(this::mapBatch).list();
    }

    public Optional<BatchRow> batch(UUID id) {
        return jdbc.sql("select * from stock_batches where id = :id").param("id", id).query(this::mapBatch).optional();
    }

    public boolean batchExists(UUID drugId, String batchNumber) {
        return jdbc.sql("select count(*) from stock_batches where drug_id = :d and batch_number = :n")
                .param("d", drugId).param("n", batchNumber).query(Long.class).single() > 0;
    }

    public UUID insertBatch(UUID drugId, String batchNumber, LocalDate expiry, int quantity, String supplier, UUID actor) {
        return jdbc.sql("""
                insert into stock_batches (drug_id, batch_number, expiry_date, quantity_received, quantity_on_hand, supplier, received_by)
                values (:d, :n, :e, :q, :q, :s, :a) returning id
                """).param("d", drugId).param("n", batchNumber).param("e", expiry).param("q", quantity).param("s", supplier)
                .param("a", actor).query(UUID.class).single();
    }

    /** Serialises everyone dispensing or adjusting this drug, so first-expiry-first-out picks are consistent. */
    public void lockDrug(UUID drugId) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:id, 1))").param("id", drugId.toString()).query((rs, n) -> 1).list();
    }

    /** Usable batches, soonest expiry first. Expired and empty batches are never offered. */
    public List<BatchRow> usableBatches(UUID drugId, LocalDate today) {
        return jdbc.sql("""
                select * from stock_batches where drug_id = :d and quantity_on_hand > 0 and expiry_date >= :today
                 order by expiry_date, id for update
                """).param("d", drugId).param("today", today).query(this::mapBatch).list();
    }

    /** Takes stock out only if enough is there; false means nothing was changed. */
    public boolean take(UUID batchId, int quantity) {
        return jdbc.sql("update stock_batches set quantity_on_hand = quantity_on_hand - :q where id = :id and quantity_on_hand >= :q")
                .param("q", quantity).param("id", batchId).update() == 1;
    }

    /** Adds or removes stock; false when it would leave less than zero. */
    public boolean adjust(UUID batchId, int delta) {
        return jdbc.sql("update stock_batches set quantity_on_hand = quantity_on_hand + :d where id = :id and quantity_on_hand + :d >= 0")
                .param("d", delta).param("id", batchId).update() == 1;
    }

    public void movement(UUID batchId, UUID drugId, String type, int quantity, String reason, UUID itemId, UUID actor) {
        jdbc.sql("""
                insert into stock_movements (batch_id, drug_id, movement_type, quantity, reason, prescription_item_id, created_by)
                values (:b, :d, :t, :q, :r, :i, :a)
                """).param("b", batchId).param("d", drugId).param("t", type).param("q", quantity).param("r", reason)
                .param("i", itemId).param("a", actor).update();
    }

    /** What was taken from which batch for dispensed items. */
    public record UsedFor(UUID itemId, Used used) { }

    public List<UsedFor> usedFor(Collection<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                select m.prescription_item_id as item_id, b.id as batch_id, b.batch_number, b.expiry_date, -m.quantity as quantity
                  from stock_movements m join stock_batches b on b.id = m.batch_id
                 where m.movement_type = 'DISPENSE' and m.prescription_item_id in (:ids) order by b.expiry_date
                """).param("ids", itemIds).query((rs, n) -> new UsedFor(rs.getObject("item_id", UUID.class),
                new Used(rs.getObject("batch_id", UUID.class), rs.getString("batch_number"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getInt("quantity")))).list();
    }

    // ---- prescriptions ----

    public UUID insertPrescription(UUID visitId, UUID patientId, UUID doctor, String notes) {
        return jdbc.sql("insert into prescriptions (visit_id, patient_id, prescribed_by, notes) values (:v, :p, :d, :n) returning id")
                .param("v", visitId).param("p", patientId).param("d", doctor).param("n", notes).query(UUID.class).single();
    }

    public void insertItem(UUID prescriptionId, UUID drugId, String dose, String frequency, int days, int quantity, String instructions) {
        jdbc.sql("""
                insert into prescription_items (prescription_id, drug_id, dose, frequency, duration_days, quantity, instructions)
                values (:p, :d, :dose, :f, :days, :q, :i)
                """).param("p", prescriptionId).param("d", drugId).param("dose", dose).param("f", frequency).param("days", days)
                .param("q", quantity).param("i", instructions).update();
    }

    public Optional<RxRow> prescription(UUID id) {
        return jdbc.sql("select * from prescriptions where id = :id").param("id", id).query(this::mapRx).optional();
    }

    public List<RxRow> prescriptionsForVisit(UUID visitId) {
        return jdbc.sql("select * from prescriptions where visit_id = :v order by created_at, id").param("v", visitId).query(this::mapRx).list();
    }

    /** Active prescriptions that still have something to dispense, oldest first. */
    public List<RxRow> pending() {
        return jdbc.sql("""
                select * from prescriptions p where p.status = 'ACTIVE'
                   and exists (select 1 from prescription_items i where i.prescription_id = p.id and i.status = 'PENDING')
                 order by p.created_at, p.id limit 200
                """).query(this::mapRx).list();
    }

    /** Active prescriptions with nothing left to dispense, newest first. */
    public List<RxRow> completed() {
        return jdbc.sql("""
                select * from prescriptions p where p.status = 'ACTIVE'
                   and not exists (select 1 from prescription_items i where i.prescription_id = p.id and i.status = 'PENDING')
                 order by p.created_at desc, p.id desc limit 100
                """).query(this::mapRx).list();
    }

    public List<ItemRow> items(Collection<UUID> prescriptionIds) {
        if (prescriptionIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("select * from prescription_items where prescription_id in (:ids) order by prescription_id, id")
                .param("ids", prescriptionIds).query(this::mapItem).list();
    }

    public Optional<ItemRow> itemForUpdate(UUID id) {
        return jdbc.sql("select * from prescription_items where id = :id for update").param("id", id).query(this::mapItem).optional();
    }

    public void markDispensed(UUID itemId, UUID actor) {
        jdbc.sql("update prescription_items set status = 'DISPENSED', dispensed_at = now(), dispensed_by = :a where id = :id")
                .param("a", actor).param("id", itemId).update();
    }

    /** Cancels the prescription and all its items; the caller has checked that none was dispensed. */
    public void cancel(UUID prescriptionId, String reason) {
        jdbc.sql("update prescription_items set status = 'CANCELLED' where prescription_id = :id").param("id", prescriptionId).update();
        jdbc.sql("update prescriptions set status = 'CANCELLED', cancel_reason = :r where id = :id")
                .param("r", reason).param("id", prescriptionId).update();
    }

    // ---- row mappers ----

    private DrugRow mapDrug(ResultSet rs, int n) throws SQLException {
        return new DrugRow(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"), rs.getString("form"),
                rs.getString("strength"), rs.getString("unit"), rs.getInt("reorder_level"), rs.getLong("on_hand"),
                rs.getLong("expired"), rs.getObject("next_expiry", LocalDate.class));
    }

    private BatchRow mapBatch(ResultSet rs, int n) throws SQLException {
        return new BatchRow(rs.getObject("id", UUID.class), rs.getObject("drug_id", UUID.class), rs.getString("batch_number"),
                rs.getObject("expiry_date", LocalDate.class), rs.getInt("quantity_received"), rs.getInt("quantity_on_hand"),
                rs.getString("supplier"), instant(rs, "received_at"), rs.getObject("received_by", UUID.class));
    }

    private RxRow mapRx(ResultSet rs, int n) throws SQLException {
        return new RxRow(rs.getObject("id", UUID.class), rs.getObject("visit_id", UUID.class), rs.getObject("patient_id", UUID.class),
                rs.getObject("prescribed_by", UUID.class), rs.getString("notes"), rs.getString("status"),
                rs.getString("cancel_reason"), instant(rs, "created_at"));
    }

    private ItemRow mapItem(ResultSet rs, int n) throws SQLException {
        return new ItemRow(rs.getObject("id", UUID.class), rs.getObject("prescription_id", UUID.class), rs.getObject("drug_id", UUID.class),
                rs.getString("dose"), rs.getString("frequency"), rs.getInt("duration_days"), rs.getInt("quantity"),
                rs.getString("instructions"), rs.getString("status"), instant(rs, "dispensed_at"),
                rs.getObject("dispensed_by", UUID.class));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }
}
