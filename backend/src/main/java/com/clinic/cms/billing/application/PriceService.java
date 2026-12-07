package com.clinic.cms.billing.application;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The clinic's price list: what a consultation, a lab test and each medicine cost. The Accountant edits it. */
@Service
@RequiredArgsConstructor
public class PriceService {

    static final long MAX_PRICE_UGX = 100_000_000L;

    /** What the system needs to raise one automatic charge. */
    record Price(long priceUgx, String label) { }

    private final JdbcClient jdbc;
    private final StaffDirectory staff;
    private final ApplicationEventPublisher events;

    @Transactional
    public List<PriceView> list() {
        Map<UUID, String> names = new java.util.HashMap<>();
        return jdbc.sql("""
                select id, kind, ref_code, label, unit_label, price_ugx, updated_at, updated_by
                  from service_prices order by kind, label
                """).query((rs, n) -> {
                    UUID by = rs.getObject("updated_by", UUID.class);
                    String name = by == null ? null : names.computeIfAbsent(by,
                            id -> staff.find(id).map(StaffMember::fullName).orElse(""));
                    return new PriceView(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("ref_code"),
                            rs.getString("label"), rs.getString("unit_label"), rs.getLong("price_ugx"),
                            rs.getTimestamp("updated_at").toInstant(), name == null || name.isEmpty() ? null : name);
                }).list();
    }

    @Transactional
    public PriceView update(UUID actorId, UUID priceId, long priceUgx) {
        if (priceUgx < 0 || priceUgx > MAX_PRICE_UGX) {
            throw new FieldValidationException(List.of(new FieldViolation("priceUgx",
                    "Price must be between UGX 0 and UGX " + MAX_PRICE_UGX)));
        }
        Optional<long[]> old = jdbc.sql("select price_ugx from service_prices where id = :id for update").param("id", priceId)
                .query((rs, n) -> new long[] {rs.getLong(1)}).optional();
        long before = old.orElseThrow(() -> new NotFoundException("Price not found"))[0];
        jdbc.sql("update service_prices set price_ugx = :p, updated_at = now(), updated_by = :by where id = :id")
                .param("p", priceUgx).param("by", actorId).param("id", priceId).update();
        jdbc.sql("insert into price_changes (price_id, old_ugx, new_ugx, changed_by) values (:id, :old, :new, :by)")
                .param("id", priceId).param("old", before).param("new", priceUgx).param("by", actorId).update();
        PriceView view = list().stream().filter(v -> v.id().equals(priceId)).findFirst().orElseThrow();
        events.publishEvent(new BillingEvent.PriceChanged(actorId, priceId, view.kind(), view.refCode(), before, priceUgx));
        return view;
    }

    /** Past changes to one price, newest first. */
    @Transactional
    public List<PriceChangeView> history(UUID priceId) {
        Integer exists = jdbc.sql("select count(*) from service_prices where id = :id").param("id", priceId).query(Integer.class).single();
        if (exists == 0) {
            throw new NotFoundException("Price not found");
        }
        Map<UUID, String> names = new java.util.HashMap<>();
        return jdbc.sql("select old_ugx, new_ugx, changed_at, changed_by from price_changes where price_id = :id order by changed_at desc, id limit 100")
                .param("id", priceId).query((rs, n) -> {
                    UUID by = rs.getObject("changed_by", UUID.class);
                    String name = by == null ? null : names.computeIfAbsent(by, id -> staff.find(id).map(StaffMember::fullName).orElse(""));
                    return new PriceChangeView(rs.getLong("old_ugx"), rs.getLong("new_ugx"), rs.getTimestamp("changed_at").toInstant(),
                            name == null || name.isEmpty() ? null : name);
                }).list();
    }

    /** The current price, or empty when there is none or it is zero (a zero price means "do not charge automatically"). */
    Optional<Price> find(String kind, String refCode) {
        return jdbc.sql("select price_ugx, label from service_prices where kind = :k and ref_code = :c and price_ugx > 0")
                .param("k", kind).param("c", refCode)
                .query((rs, n) -> new Price(rs.getLong(1), rs.getString(2))).optional();
    }
}
