package com.clinic.cms.patient.infrastructure;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Finds existing patients that look like a new registration. Uses trigram similarity (pg_trgm) so
 * spelling variants such as Grace/Gracia or Akello/Akelo still match.
 *
 * <p>A shared phone alone is NOT a match: families commonly share one phone. A match needs the phone
 * (or the birth date) together with a similar name.
 */
@Repository
@RequiredArgsConstructor
public class PatientDuplicateReader {

    /** Minimum name similarity (0 to 1) when the phone number is the same. */
    static final double NAME_WITH_PHONE = 0.4;
    /** Stricter when only the birth date is the same, because many people share a birthday. */
    static final double NAME_WITH_BIRTHDATE = 0.55;
    private static final int LIMIT = 5;

    private final JdbcClient jdbc;

    public record Match(UUID id, String patientNumber, String firstName, String lastName, LocalDate dateOfBirth,
                        String district, String phone, String status, boolean phoneMatch, boolean birthDateMatch) {
    }

    /** @param phone normalised +256 number or null */
    public List<Match> find(String firstName, String lastName, LocalDate dateOfBirth, String phone) {
        String name = (firstName + " " + lastName).toLowerCase();
        String reversed = (lastName + " " + firstName).toLowerCase();
        return jdbc.sql("""
                select id, patient_number, first_name, last_name, date_of_birth, district, phone, status,
                       (cast(:phone as varchar) is not null and phone = cast(:phone as varchar)) as phone_match,
                       (date_of_birth = :dob) as dob_match
                from (
                    select p.*, greatest(similarity(lower(first_name || ' ' || last_name), :name),
                                         similarity(lower(first_name || ' ' || last_name), :reversed)) as sim
                    from patients p
                    where (cast(:phone as varchar) is not null and phone = cast(:phone as varchar))
                       or date_of_birth = :dob
                ) c
                where (phone = cast(:phone as varchar) and sim >= :withPhone)
                   or (date_of_birth = :dob and sim >= :withBirthDate)
                order by sim desc, patient_number
                limit :limit
                """)
                .param("phone", phone)
                .param("dob", Date.valueOf(dateOfBirth))
                .param("name", name)
                .param("reversed", reversed)
                .param("withPhone", NAME_WITH_PHONE)
                .param("withBirthDate", NAME_WITH_BIRTHDATE)
                .param("limit", LIMIT)
                .query((rs, n) -> new Match(rs.getObject("id", UUID.class), rs.getString("patient_number"),
                        rs.getString("first_name"), rs.getString("last_name"),
                        rs.getDate("date_of_birth").toLocalDate(), rs.getString("district"),
                        rs.getString("phone"), rs.getString("status"),
                        rs.getBoolean("phone_match"), rs.getBoolean("dob_match")))
                .list();
    }
}
