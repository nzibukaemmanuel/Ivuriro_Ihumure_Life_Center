import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PatientConsent } from './patient-consent';
import { PatientSafety } from './patient-safety';
import { configure } from './patients.testing';

const ALLERGY = { id: 'a1', substance: 'Penicillin', reaction: 'Rash', severity: 'SEVERE', status: 'ACTIVE', notedOn: null, version: 4 };

describe('PatientSafety', () => {
  function setup(canWrite: boolean, allergies: unknown[] = [ALLERGY]) {
    configure([]);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PatientSafety);
    fixture.componentRef.setInput('patientId', 'p1');
    fixture.componentRef.setInput('canWrite', canWrite);
    fixture.detectChanges();
    http.expectOne('/api/v1/patients/p1/allergies').flush(allergies);
    http.expectOne('/api/v1/patients/p1/alerts').flush([]);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('lists allergies with severity, and offers no controls to read-only users', () => {
    const { el } = setup(false);
    expect(el.textContent).toContain('Penicillin');
    expect(el.textContent).toContain('Severe');
    expect(el.querySelector('form')).toBeNull();
    expect(el.querySelector('button')).toBeNull();
  });

  it('says so when nothing is recorded', () => {
    expect(setup(false, []).el.textContent).toContain('No allergies recorded.');
  });

  it('adds an allergy, then refreshes both lists', () => {
    const { fixture, http, el } = setup(true);
    (el.querySelector('#substance') as HTMLInputElement).value = ' Dust ';
    (el.querySelector('#substance') as HTMLInputElement).dispatchEvent(new Event('input'));
    (el.querySelector('form[aria-label="Add allergy"]') as HTMLFormElement).dispatchEvent(new Event('submit'));

    const post = http.expectOne('/api/v1/patients/p1/allergies');
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ substance: 'Dust', reaction: null, severity: 'MODERATE' });
    post.flush({});
    http.expectOne('/api/v1/patients/p1/allergies').flush([ALLERGY]);
    http.expectOne('/api/v1/patients/p1/alerts').flush([]);
    fixture.detectChanges();
  });

  it('will not add an allergy without a substance', () => {
    const { el, http } = setup(true);
    (el.querySelector('form[aria-label="Add allergy"]') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http.expectNone('/api/v1/patients/p1/allergies');
  });

  it('resolving an allergy sends the version it was loaded with', () => {
    const { el, http } = setup(true);
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Resolve') as HTMLButtonElement).click();
    const put = http.expectOne('/api/v1/patients/p1/allergies/a1');
    expect(put.request.body).toEqual({ version: 4, reaction: 'Rash', severity: 'SEVERE', status: 'RESOLVED' });
    put.flush({});
    http.expectOne('/api/v1/patients/p1/allergies').flush([]);
    http.expectOne('/api/v1/patients/p1/alerts').flush([]);
  });

  it('when someone else changed the allergy first, shows the message and reloads their version', () => {
    const { fixture, el, http } = setup(true);
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Resolve') as HTMLButtonElement).click();
    http.expectOne('/api/v1/patients/p1/allergies/a1').flush(
      { code: 'CONCURRENT_UPDATE', message: 'The record was changed by someone else. Reload it and try again' },
      { status: 409, statusText: 'Conflict' });
    http.expectOne('/api/v1/patients/p1/allergies').flush([{ ...ALLERGY, status: 'RESOLVED', version: 5 }]);
    http.expectOne('/api/v1/patients/p1/alerts').flush([]);
    fixture.detectChanges();
    expect(el.querySelector('[role=alert]')?.textContent).toContain('changed by someone else');
    expect(el.textContent).toContain('Reactivate');
  });
});

describe('PatientConsent', () => {
  function setup(canWrite: boolean, isMinor = false) {
    configure([]);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PatientConsent);
    fixture.componentRef.setInput('patientId', 'p1');
    fixture.componentRef.setInput('canWrite', canWrite);
    fixture.componentRef.setInput('isMinor', isMinor);
    fixture.detectChanges();
    http.expectOne('/api/v1/patients/p1/consents').flush({
      current: [
        { consentType: 'DATA_PROCESSING', status: 'GRANTED', givenBy: 'PATIENT', since: '2026-12-01T08:00:00Z' },
        { consentType: 'CROSS_BORDER_STORAGE', status: 'NOT_RECORDED', givenBy: null, since: null },
      ],
      history: [],
    });
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }
  afterEach(() => TestBed.inject(HttpTestingController).verify());
  const submit = (el: HTMLElement) => (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));

  it('shows each consent in plain words with its status', () => {
    const { el } = setup(false);
    expect(el.textContent).toContain('Use of personal data');
    expect(el.textContent).toContain('Storage outside Uganda');
    expect(el.textContent).toContain('Granted');
    expect(el.textContent).toContain('Not recorded');
    expect(el.querySelector('form')).toBeNull();
  });

  it('an adult consenting for themselves needs no note', () => {
    const { el, http } = setup(true);
    submit(el);
    const post = http.expectOne('/api/v1/patients/p1/consents');
    expect(post.request.body).toEqual({ consentType: 'DATA_PROCESSING', granted: true, givenBy: 'PATIENT', note: null });
    post.flush({ current: [], history: [] });
  });

  it('for a child the patient option is gone and someone must be named', () => {
    const { fixture, el, http } = setup(true, true);
    const options = Array.from(el.querySelectorAll('#givenBy option')).map((o) => (o as HTMLOptionElement).value);
    expect(options).not.toContain('PATIENT');

    submit(el);
    fixture.detectChanges();
    http.expectNone('/api/v1/patients/p1/consents');
    expect(el.querySelector('[role=alert]')?.textContent).toContain('Say who gave the consent');

    const note = el.querySelector('#note') as HTMLInputElement;
    note.value = 'Mother, Mary Akello';
    note.dispatchEvent(new Event('input'));
    submit(el);
    const post = http.expectOne('/api/v1/patients/p1/consents');
    expect(post.request.body).toMatchObject({ givenBy: 'GUARDIAN', note: 'Mother, Mary Akello' });
    post.flush({ current: [], history: [] });
  });

  it('withdrawing is sent as granted=false', () => {
    const { el, http } = setup(true);
    const decision = el.querySelector('#decision') as HTMLSelectElement;
    decision.value = 'WITHDRAW';
    decision.dispatchEvent(new Event('change'));
    submit(el);
    const post = http.expectOne('/api/v1/patients/p1/consents');
    expect(post.request.body.granted).toBe(false);
    post.flush({ current: [], history: [] });
  });
});
