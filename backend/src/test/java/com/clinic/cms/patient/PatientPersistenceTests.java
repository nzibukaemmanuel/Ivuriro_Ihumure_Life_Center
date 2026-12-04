package com.clinic.cms.patient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.patient.domain.AlertCategory;
import com.clinic.cms.patient.domain.AllergySeverity;
import com.clinic.cms.patient.domain.AllergyStatus;
import com.clinic.cms.patient.domain.ConsentGivenBy;
import com.clinic.cms.patient.domain.ConsentType;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientAlert;
import com.clinic.cms.patient.domain.PatientAllergy;
import com.clinic.cms.patient.domain.PatientConsent;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.PatientStatus;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientAlertRepository;
import com.clinic.cms.patient.infrastructure.PatientAllergyRepository;
import com.clinic.cms.patient.infrastructure.PatientConsentRepository;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.domain.Permission;
import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.infrastructure.RoleRepository;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class PatientPersistenceTests {

    @Autowired PatientRepository patients;
    @Autowired PatientAllergyRepository allergies;
    @Autowired PatientAlertRepository alerts;
    @Autowired PatientConsentRepository consents;
    @Autowired RoleRepository roles;
    @Autowired JdbcClient jdbc;
    @jakarta.persistence.PersistenceContext jakarta.persistence.EntityManager em;

    private static PatientDetails details(String first, String last, String nin) {
        return new PatientDetails(first, last, null, Sex.FEMALE, LocalDate.of(1990, 5, 17), false,
                "+256700000001", null, null, nin, "Kampala", null, null, null, null, null);
    }

    private Patient saved(String first, String last, String nin) {
        return patients.saveAndFlush(new Patient(details(first, last, nin), null));
    }

    @Test
    void databaseAssignsAReadablePatientNumberAndTimestamps() {
        Patient a = saved("Grace", "Akello", null);
        Patient b = saved("Peter", "Okello", null);

        assertThat(a.getPatientNumber()).matches("IIL-\\d{6}");
        assertThat(b.getPatientNumber()).matches("IIL-\\d{6}").isNotEqualTo(a.getPatientNumber());
        assertThat(a.getCreatedAt()).isNotNull();
        assertThat(a.getStatus()).isEqualTo(PatientStatus.ACTIVE);
    }

    @Test
    void textIsTrimmedBlankBecomesNullAndNationalIdIsStoredInUpperCase() {
        Patient p = patients.saveAndFlush(new Patient(new PatientDetails("  Grace ", " Akello", "   ", Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, " +256700000001 ", "", " Grace@Example.COM ", " cm12345678abcd ",
                null, null, null, null, null, "o+"), null));

        assertThat(p.getFirstName()).isEqualTo("Grace");
        assertThat(p.getOtherNames()).isNull();
        assertThat(p.getAlternativePhone()).isNull();
        assertThat(p.getPhone()).isEqualTo("+256700000001");
        assertThat(p.getEmail()).isEqualTo("grace@example.com");
        assertThat(p.getNationalId()).isEqualTo("CM12345678ABCD");
        assertThat(p.getBloodGroup()).isEqualTo("O+");
    }

    @Test
    void oneNationalIdBelongsToOnePatient() {
        saved("Grace", "Akello", "CM12345678ABCD");
        assertThatThrownBy(() -> saved("Another", "Person", "CM12345678ABCD"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void manyPatientsMayHaveNoNationalId() {
        saved("Child", "One", null);
        saved("Child", "Two", null);
        assertThat(patients.count()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void archiveAndRestoreKeepTheRowAndStayConsistent() {
        Patient p = saved("Grace", "Akello", null);
        UUID actor = UUID.randomUUID();

        p.archive(actor);
        patients.saveAndFlush(p);
        assertThat(p.isArchived()).isTrue();
        assertThat(p.getArchivedAt()).isNotNull();
        assertThat(p.getArchivedBy()).isEqualTo(actor);

        p.restore(actor);
        patients.saveAndFlush(p);
        assertThat(p.isArchived()).isFalse();
        assertThat(p.getArchivedAt()).isNull();
    }

    @Test
    void databaseRefusesInconsistentArchiveState() {
        Patient p = saved("Grace", "Akello", null);
        assertThatThrownBy(() -> jdbc.sql("update patients set status = 'ARCHIVED' where id = :id")
                .param("id", p.getId()).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void allergiesAreKeptAndMarkedResolvedNeverDeleted() {
        Patient p = saved("Grace", "Akello", null);
        PatientAllergy a = allergies.saveAndFlush(new PatientAllergy(p.getId(), " Penicillin ", "Rash",
                AllergySeverity.SEVERE, LocalDate.of(2024, 1, 2), null));
        assertThat(a.getSubstance()).isEqualTo("Penicillin");
        assertThat(a.getStatus()).isEqualTo(AllergyStatus.ACTIVE);

        a.update("Rash", AllergySeverity.SEVERE, AllergyStatus.ENTERED_IN_ERROR, null);
        allergies.saveAndFlush(a);

        assertThat(allergies.findByPatientIdOrderByCreatedAtDesc(p.getId()))
                .singleElement().extracting(PatientAllergy::getStatus).isEqualTo(AllergyStatus.ENTERED_IN_ERROR);
    }

    @Test
    void alertsCanBeSwitchedOff() {
        Patient p = saved("Grace", "Akello", null);
        PatientAlert alert = alerts.saveAndFlush(new PatientAlert(p.getId(), AlertCategory.SAFETY, "Fall risk", null));
        alert.update("Fall risk", false, null);
        alerts.saveAndFlush(alert);

        assertThat(alerts.findByPatientIdOrderByCreatedAtDesc(p.getId()))
                .singleElement().extracting(PatientAlert::isActive).isEqualTo(false);
    }

    @Test
    void consentIsAHistoryTheDatabaseWillNotRewrite() {
        Patient p = saved("Grace", "Akello", null);
        PatientConsent c = consents.saveAndFlush(new PatientConsent(p.getId(), ConsentType.CROSS_BORDER_STORAGE,
                true, ConsentGivenBy.GUARDIAN, "Mother signed", null));
        assertThat(c.getRecordedAt()).isNotNull();

        String id = c.getId().toString();
        assertThat(refusedWith("update patient_consents set granted = false where id = cast('" + id + "' as uuid)")).contains("append-only");
        assertThat(refusedWith("delete from patient_consents where id = cast('" + id + "' as uuid)")).contains("append-only");
        assertThat(refusedWith("truncate table patient_consents")).contains("append-only");
    }

    @Test
    void migrationGrantsLeastPrivilegePatientPermissions() {
        assertThat(permissionsOf("ADMINISTRATOR")).contains("PATIENT_READ", "PATIENT_ARCHIVE")
                .doesNotContain("PATIENT_WRITE", "ALLERGY_WRITE", "CONSENT_WRITE");
        assertThat(permissionsOf("RECEPTIONIST")).contains("PATIENT_READ", "PATIENT_WRITE", "CONSENT_WRITE")
                .doesNotContain("ALLERGY_WRITE", "PATIENT_ARCHIVE");
        assertThat(permissionsOf("NURSE")).contains("PATIENT_READ", "ALLERGY_WRITE")
                .doesNotContain("PATIENT_ARCHIVE");
        assertThat(permissionsOf("DOCTOR")).contains("PATIENT_READ", "ALLERGY_WRITE")
                .doesNotContain("PATIENT_ARCHIVE", "CONSENT_WRITE");
    }

    /** Runs a statement that must fail, rolling back to a savepoint so the surrounding test transaction survives. */
    private String refusedWith(String sql) {
        return em.unwrap(org.hibernate.Session.class).doReturningWork(conn -> {
            java.sql.Savepoint sp = conn.setSavepoint();
            try (java.sql.Statement st = conn.createStatement()) {
                st.execute(sql);
                return "NOT REFUSED";
            } catch (java.sql.SQLException e) {
                conn.rollback(sp);
                return e.getMessage();
            }
        });
    }

    private java.util.Set<String> permissionsOf(String role) {
        Role r = roles.findByCode(role).orElseThrow();
        return r.getPermissions().stream().map(Permission::getCode).collect(java.util.stream.Collectors.toSet());
    }
}
