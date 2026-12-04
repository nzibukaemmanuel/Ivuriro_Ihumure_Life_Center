import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PatientDetail } from './patient-detail';
import { PATIENT, configure } from './patients.testing';

describe('PatientDetail', () => {
  function setup(permissions: string[], patient = PATIENT, allergies: unknown[] = [], alerts: unknown[] = []) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PatientDetail);
    fixture.componentRef.setInput('id', 'p1');
    fixture.detectChanges();
    http.expectOne('/api/v1/patients/p1').flush(patient);
    fixture.detectChanges();
    http.expectOne('/api/v1/patients/p1/allergies').flush(allergies);
    http.expectOne('/api/v1/patients/p1/alerts').flush(alerts);
    http.expectOne('/api/v1/patients/p1/consents').flush({ current: [], history: [] });
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }
  const buttons = (el: HTMLElement) => Array.from(el.querySelectorAll('.head-actions a, .head-actions button')).map((b) => b.textContent?.trim());

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('shows who the patient is and their details', () => {
    const { el } = setup(['PATIENT_READ']);
    expect(el.querySelector('h1')?.textContent).toContain('Grace Mary Akello');
    expect(el.querySelector('.ident p')?.textContent).toContain('IIL-000001');
    expect(el.textContent).toContain('CM12345678ABCD');
    expect(el.textContent).toContain('Jane Akello (Sister)');
    expect(el.textContent).toContain('17 May 1990');
  });

  it('puts severe allergies and active alerts in a warning at the top, and leaves out minor or switched-off ones', () => {
    const { el } = setup(
      ['PATIENT_READ'], PATIENT,
      [
        { id: 'a1', substance: 'Penicillin', reaction: null, severity: 'LIFE_THREATENING', status: 'ACTIVE', notedOn: null, version: 0 },
        { id: 'a2', substance: 'Dust', reaction: null, severity: 'MILD', status: 'ACTIVE', notedOn: null, version: 0 },
        { id: 'a3', substance: 'Peanuts', reaction: null, severity: 'SEVERE', status: 'RESOLVED', notedOn: null, version: 0 },
      ],
      [
        { id: 'l1', category: 'SAFETY', message: 'Fall risk', active: true, version: 0 },
        { id: 'l2', category: 'CLINICAL', message: 'Old note', active: false, version: 0 },
      ],
    );
    const warning = el.querySelector('.warnings') as HTMLElement;
    expect(warning.textContent).toContain('Allergy: Penicillin (life-threatening)');
    expect(warning.textContent).toContain('Fall risk');
    expect(warning.textContent).not.toContain('Dust');
    expect(warning.textContent).not.toContain('Peanuts');
    expect(warning.textContent).not.toContain('Old note');
  });

  it('shows no warning banner when there is nothing to warn about', () => {
    expect(setup(['PATIENT_READ']).el.querySelector('.warnings')).toBeNull();
  });

  it('offers only the actions the person is allowed to take', () => {
    expect(buttons(setup(['PATIENT_READ']).el)).toEqual(['Back to list']);
    TestBed.resetTestingModule();
    expect(buttons(setup(['PATIENT_READ', 'PATIENT_WRITE']).el)).toEqual(['Back to list', 'Edit']);
    TestBed.resetTestingModule();
    expect(buttons(setup(['PATIENT_READ', 'PATIENT_ARCHIVE']).el)).toEqual(['Back to list', 'Archive']);
  });

  it('hides the allergy and consent forms from people who cannot change them', () => {
    const readOnly = setup(['PATIENT_READ']);
    expect(readOnly.el.querySelector('form[aria-label="Add allergy"]')).toBeNull();
    expect(readOnly.el.querySelector('form[aria-label="Record consent"]')).toBeNull();
    TestBed.resetTestingModule();

    const nurse = setup(['PATIENT_READ', 'ALLERGY_WRITE', 'CONSENT_WRITE']);
    expect(nurse.el.querySelector('form[aria-label="Add allergy"]')).toBeTruthy();
    expect(nurse.el.querySelector('form[aria-label="Record consent"]')).toBeTruthy();
  });

  it('archiving needs a reason, sends it, and then shows the record as archived with a restore button', () => {
    const { fixture, http, el } = setup(['PATIENT_READ', 'PATIENT_ARCHIVE']);
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Archive') as HTMLButtonElement).click();
    fixture.detectChanges();

    (el.querySelector('form.archive') as HTMLFormElement).dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone('/api/v1/patients/p1/archive');
    expect(el.querySelector('form.archive')?.textContent).toContain('A reason is required.');

    const input = el.querySelector('#reason') as HTMLInputElement;
    input.value = 'Duplicate of IIL-000012';
    input.dispatchEvent(new Event('input'));
    (el.querySelector('form.archive') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/patients/p1/archive');
    expect(req.request.body).toEqual({ reason: 'Duplicate of IIL-000012' });
    req.flush({ ...PATIENT, status: 'ARCHIVED', archiveReason: 'Duplicate of IIL-000012', archivedAt: '2026-12-04T10:00:00Z' });
    fixture.detectChanges();

    expect(el.textContent).toContain('archived and read-only: Duplicate of IIL-000012');
    expect(buttons(el)).toEqual(['Back to list', 'Restore']);
    expect(el.querySelector('form.archive')).toBeNull();
  });

  it('an archived record cannot be edited or have allergies changed, even by a clinician', () => {
    const archived = { ...PATIENT, status: 'ARCHIVED' as const, archiveReason: 'Duplicate' };
    const { el } = setup(['PATIENT_READ', 'PATIENT_WRITE', 'ALLERGY_WRITE'], archived);
    expect(buttons(el)).toEqual(['Back to list']);
    expect(el.querySelector('form[aria-label="Add allergy"]')).toBeNull();
  });

  it('shows a friendly message when the patient cannot be loaded', () => {
    configure(['PATIENT_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PatientDetail);
    fixture.componentRef.setInput('id', 'missing');
    fixture.detectChanges();
    http.expectOne('/api/v1/patients/missing').flush({ message: 'Patient not found' }, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent).toContain('Patient not found');
  });
});
