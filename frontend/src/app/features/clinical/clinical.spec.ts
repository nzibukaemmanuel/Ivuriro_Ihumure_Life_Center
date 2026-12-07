import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AuthService } from '../../core/auth/auth.service';
import { configure, menuLabels } from '../patients/patients.testing';
import { Assessment, Consultation, Timeline, TimelineEntry, Visit } from './clinical.models';
import { ClinicalService } from './clinical.service';
import { ConsultationPanel } from './consultation-panel';
import { PatientTimeline } from './patient-timeline';
import { VisitsQueue } from './visits-queue';
import { VitalsPanel } from './vitals-panel';

const READING: Assessment = {
  id: 'a1', temperatureC: 38.4, pulseBpm: 96, systolicMmhg: 120, diastolicMmhg: 80, respiratoryRate: 18, oxygenPercent: 97,
  weightKg: 70, heightCm: 175, bmi: 22.9, painScore: 3, chiefComplaint: 'Fever', priority: 'URGENT', note: null,
  recordedAt: '2026-12-07T06:10:00Z', recordedBy: 'Agnes Nakato',
};
const VISIT: Visit = {
  id: 'v1', patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello' },
  provider: { id: 'doc1', fullName: 'DR. Fidele NZAYIKORERA' }, appointmentId: 'ap1', status: 'READY_FOR_DOCTOR',
  priority: 'URGENT', chiefComplaint: 'Fever', arrivedAt: '2026-12-07T06:00:00Z', latest: READING, history: [READING], version: 1,
};
const NOTE: Consultation = {
  id: 'c1', visitId: 'v1', status: 'DRAFT', patient: VISIT.patient, doctor: VISIT.provider, history: 'Fever 3 days',
  examination: null, plan: null, diagnoses: [], addenda: [], startedAt: '2026-12-07T06:20:00Z', completedAt: null, version: 4,
};

function asUser(permissions: string[], id: string) {
  configure(permissions);
  TestBed.overrideProvider(AuthService, { useValue: { hasPermission: (p: string) => permissions.includes(p), user: () => ({ id }) } });
}

describe('ClinicalService', () => {
  it('sends the version with every change to the note', () => {
    configure([]);
    const service = TestBed.inject(ClinicalService);
    const http = TestBed.inject(HttpTestingController);
    service.completeConsultation('v1', 7).subscribe();
    expect(http.expectOne('/api/v1/visits/v1/consultation/complete').request.body).toEqual({ version: 7 });
    service.addAddendum('v1', 'Lab result').subscribe();
    expect(http.expectOne('/api/v1/visits/v1/consultation/addenda').request.body).toEqual({ text: 'Lab result' });
    service.day('2026-12-07').subscribe();
    expect(http.expectOne((r) => r.url === '/api/v1/visits').request.params.get('date')).toBe('2026-12-07');
  });
});

describe('VisitsQueue', () => {
  let queueFixture: ComponentFixture<unknown>;
  function setup(permissions: string[], visits: Visit[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VisitsQueue);
    queueFixture = fixture;
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/visits').flush(visits);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('lists the patients with counts and a "Take vitals" action for nurses', () => {
    const el = setup(['CLINICAL_READ', 'TRIAGE_WRITE'], [{ ...VISIT, status: 'WAITING', latest: null, history: [] }]);
    expect(el.textContent).toContain('Grace Akello');
    expect(el.textContent).toContain('Waiting for vitals');
    expect(menuLabels(queueFixture)[0]).toEqual(['Take vitals']);
  });

  it('offers a doctor "See patient" once vitals are done', () => {
    const el = setup(['CLINICAL_READ'], [VISIT]);
    expect(menuLabels(queueFixture)[0]).toEqual(['See patient']);
  });

  it('says so when nobody has been checked in', () => {
    expect(setup(['CLINICAL_READ'], []).textContent).toContain('Nobody has been checked in today');
  });
});

describe('VitalsPanel', () => {
  function setup(canWrite: boolean, visit: Visit = VISIT) {
    configure([]);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VitalsPanel);
    fixture.componentRef.setInput('visit', visit);
    fixture.componentRef.setInput('canWrite', canWrite);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const panel = fixture.componentInstance as unknown as { form: { patchValue: (v: object) => void } };
    const submit = () => { (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit')); fixture.detectChanges(); };
    return { fixture, http, el, panel, submit };
  }

  it('shows the latest readings and BMI, and no form to someone who cannot record', () => {
    const { el } = setup(false);
    expect(el.textContent).toContain('38.4 °C');
    expect(el.textContent).toContain('120/80');
    expect(el.textContent).toContain('22.9');
    expect(el.querySelector('form')).toBeNull();
  });

  it('refuses to save with nothing measured, or with half a blood pressure, without calling the server', () => {
    const { http, el, panel, submit } = setup(true, { ...VISIT, latest: null, history: [] });
    panel.form.patchValue({ chiefComplaint: 'Cough' });
    submit();
    expect(el.textContent).toContain('Record at least one measurement');
    panel.form.patchValue({ systolicMmhg: 120 });
    submit();
    expect(el.textContent).toContain('Blood pressure needs both numbers');
    panel.form.patchValue({ diastolicMmhg: 130 });
    submit();
    expect(el.textContent).toContain('top blood pressure number must be higher');
    http.expectNone('/api/v1/visits/v1/assessments');
  });

  it('flags a value outside the possible range', () => {
    const { http, el, panel, submit } = setup(true, { ...VISIT, latest: null, history: [] });
    panel.form.patchValue({ chiefComplaint: 'Fever', temperatureC: 83 });
    submit();
    expect(el.textContent).toContain('30 to 45');
    http.expectNone('/api/v1/visits/v1/assessments');
  });

  it('saves a reading and reports the refreshed visit', () => {
    const { fixture, http, panel, submit } = setup(true, { ...VISIT, latest: null, history: [] });
    let emitted: Visit | null = null;
    fixture.componentInstance.saved.subscribe((v) => (emitted = v));
    panel.form.patchValue({ chiefComplaint: 'Fever', temperatureC: 38.4, pulseBpm: 96, priority: 'URGENT' });
    submit();
    const req = http.expectOne('/api/v1/visits/v1/assessments');
    expect(req.request.body).toMatchObject({ temperatureC: 38.4, pulseBpm: 96, systolicMmhg: null, chiefComplaint: 'Fever', priority: 'URGENT' });
    req.flush(VISIT);
    expect(emitted).not.toBeNull();
  });
});

describe('ConsultationPanel', () => {
  function setup(permissions: string[], userId: string, visit: Visit, note: Consultation | null) {
    asUser(permissions, userId);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ConsultationPanel);
    fixture.componentRef.setInput('visit', visit);
    fixture.detectChanges();
    const load = http.expectOne('/api/v1/visits/v1/consultation');
    if (note) load.flush(note); else load.flush({ message: 'none' }, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    return { fixture, http, el, button };
  }

  it("offers the visit's own doctor a Start button once vitals are done", () => {
    const { el, button } = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', VISIT, null);
    expect(button('Start consultation')).toBeDefined();
    expect(el.textContent).toContain('vitals');
  });

  it('does not offer Start to another doctor, or before vitals are taken', () => {
    expect(setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'someone-else', VISIT, null).button('Start consultation')).toBeUndefined();
    TestBed.resetTestingModule();
    const waiting = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', { ...VISIT, status: 'WAITING' }, null);
    expect(waiting.button('Start consultation')).toBeUndefined();
    expect(waiting.el.textContent).toContain('Waiting for the nurse');
  });

  it('starts the note when asked', () => {
    const { fixture, http, button, el } = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', VISIT, null);
    button('Start consultation')!.click();
    http.expectOne('/api/v1/visits/v1/consultation/start').flush(NOTE);
    fixture.detectChanges();
    expect(el.querySelector('textarea#c-history')).not.toBeNull();
    expect(el.textContent).toContain('Consultation started');
  });

  it('gives a nurse a read-only view of a draft', () => {
    const { el } = setup(['CLINICAL_READ'], 'nurse1', { ...VISIT, status: 'IN_CONSULTATION' }, NOTE);
    expect(el.querySelector('form')).toBeNull();
    expect(el.textContent).toContain('Fever 3 days');
  });

  it('saves the draft with the version it loaded', () => {
    const { fixture, http, button } = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', { ...VISIT, status: 'IN_CONSULTATION' }, NOTE);
    const panel = fixture.componentInstance as unknown as { form: { patchValue: (v: object) => void }; addDiagnosis: (d: object) => void };
    panel.form.patchValue({ plan: 'Artemether-lumefantrine' });
    panel.addDiagnosis({ icd10Code: 'b50.9', description: 'Malaria', primary: true });
    fixture.detectChanges();
    button('Save draft')!.click();
    const req = http.expectOne('/api/v1/visits/v1/consultation');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({
      version: 4, history: 'Fever 3 days', examination: '', plan: 'Artemether-lumefantrine',
      diagnoses: [{ icd10Code: 'B50.9', description: 'Malaria', primary: true }],
    });
    req.flush({ ...NOTE, version: 5 });
  });

  it('asks for confirmation, then saves and completes with the newest version', () => {
    const { fixture, http, button, el } = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', { ...VISIT, status: 'IN_CONSULTATION' }, NOTE);
    fixture.detectChanges();
    button('Complete note')!.click();
    fixture.detectChanges();
    expect(el.textContent).toContain('can no longer be edited');
    http.expectNone('/api/v1/visits/v1/consultation/complete');

    button('Yes, complete it')!.click();
    http.expectOne((r) => r.method === 'PUT').flush({ ...NOTE, version: 5 });
    const done = http.expectOne('/api/v1/visits/v1/consultation/complete');
    expect(done.request.body).toEqual({ version: 5 });
    done.flush({ ...NOTE, status: 'COMPLETED', version: 6, completedAt: '2026-12-07T06:40:00Z' });
    fixture.detectChanges();
    expect(el.querySelector('form')).toBeNull();
    expect(el.textContent).toContain('Add an addendum');
  });

  it('sends the fee the doctor typed for this patient, and refuses a fee that is not a number', () => {
    const { fixture, http, button, el } = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', { ...VISIT, status: 'IN_CONSULTATION' }, NOTE);
    fixture.detectChanges();
    button('Complete note')!.click();
    fixture.detectChanges();
    const fee = el.querySelector('#c-fee') as HTMLInputElement;
    fee.value = '3o000';
    fee.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(el.textContent).toContain('whole number of shillings');
    expect(button('Yes, complete it')!.disabled).toBe(true);
    fee.value = '30000';
    fee.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button('Yes, complete it')!.click();
    http.expectOne((r) => r.method === 'PUT').flush({ ...NOTE, version: 5 });
    expect(http.expectOne('/api/v1/visits/v1/consultation/complete').request.body).toEqual({ version: 5, feeUgx: 30000 });
  });

  it('shows the server reason when completing is refused', () => {
    const { fixture, http, button, el } = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', { ...VISIT, status: 'IN_CONSULTATION' }, NOTE);
    button('Complete note')!.click();
    fixture.detectChanges();
    button('Yes, complete it')!.click();
    http.expectOne((r) => r.method === 'PUT').flush({ ...NOTE, version: 5 });
    http.expectOne('/api/v1/visits/v1/consultation/complete').flush(
      { code: 'VALIDATION_FAILED', message: 'x', violations: [{ field: 'diagnoses', message: 'Add at least one diagnosis before completing the note' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Add at least one diagnosis');
  });

  it('reloads the note when someone else changed it first', () => {
    const { fixture, http, button, el } = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', { ...VISIT, status: 'IN_CONSULTATION' }, NOTE);
    button('Save draft')!.click();
    http.expectOne((r) => r.method === 'PUT').flush({ code: 'CONCURRENT_UPDATE', message: 'stale' }, { status: 409, statusText: 'Conflict' });
    http.expectOne((r) => r.method === 'GET' && r.url.endsWith('/consultation')).flush({ ...NOTE, version: 9 });
    fixture.detectChanges();
    expect(el.textContent).toContain('Someone else changed this note');
  });

  it('shows a completed note with its addenda and lets only the doctor add one', () => {
    const done: Consultation = {
      ...NOTE, status: 'COMPLETED', plan: 'Rest', diagnoses: [{ icd10Code: 'B50.9', description: 'Malaria', primary: true }],
      addenda: [{ id: 'x1', body: 'Slide positive', addedAt: '2026-12-07T08:00:00Z', addedBy: 'DR. Fidele NZAYIKORERA' }],
      completedAt: '2026-12-07T06:40:00Z',
    };
    const { fixture, http, el, button } = setup(['CLINICAL_READ', 'CONSULT_WRITE'], 'doc1', { ...VISIT, status: 'COMPLETED' }, done);
    expect(el.textContent).toContain('Slide positive');
    expect(el.textContent).toContain('B50.9');
    (el.querySelector('#c-add') as HTMLTextAreaElement).value = 'Follow-up in two weeks';
    (el.querySelector('#c-add') as HTMLTextAreaElement).dispatchEvent(new Event('input'));
    button('Add addendum')!.click();
    expect(http.expectOne('/api/v1/visits/v1/consultation/addenda').request.body).toEqual({ text: 'Follow-up in two weeks' });
    fixture.detectChanges();
  });
});

describe('PatientTimeline', () => {
  function setup(body: Timeline | { status: number }) {
    configure(['CLINICAL_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PatientTimeline);
    fixture.componentRef.setInput('patientId', 'p1');
    fixture.detectChanges();
    const req = http.expectOne('/api/v1/patients/p1/timeline');
    if ('status' in body) req.flush({ message: 'x' }, { status: body.status, statusText: 'Error' });
    else req.flush(body);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  const ENTRY: TimelineEntry = {
    visitId: 'v1', arrivedAt: '2026-12-01T08:00:00Z', doctor: { id: 'd1', fullName: 'Dr Sarah Atim' }, status: 'COMPLETED',
    priority: 'URGENT', chiefComplaint: 'Fever', vitals: { temperatureC: 38.9, pulseBpm: 104, systolicMmhg: 118, diastolicMmhg: 76,
      oxygenPercent: 97, weightKg: 62.5 }, noteStatus: 'COMPLETED',
    diagnoses: [{ icd10Code: 'B50.9', description: 'Malaria', primary: true }], addendaCount: 1,
  };

  it('shows each visit with its doctor, vitals and diagnoses, linking to the visit', () => {
    const el = setup({ patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello' }, visitCount: 1,
      lastVisitAt: ENTRY.arrivedAt, visits: [ENTRY], truncated: false });
    const text = el.textContent ?? '';
    expect(text).toContain('Fever');
    expect(text).toContain('Dr Sarah Atim');
    expect(text).toContain('Note completed');
    expect(text).toContain('1 addendum');
    expect(text).toContain('BP 118/76');
    expect(text).toContain('B50.9 · Malaria');
    expect(text).toContain('Urgent');
    expect(el.querySelector('a')?.getAttribute('href')).toBe('/visits/v1');
  });

  it('says so when the patient has had no visits', () => {
    const el = setup({ patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello' }, visitCount: 0,
      lastVisitAt: null, visits: [], truncated: false });
    expect(el.textContent).toContain('No visits yet');
  });

  it('shows a draft as in progress without any diagnosis', () => {
    const el = setup({ patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello' }, visitCount: 1,
      lastVisitAt: ENTRY.arrivedAt, visits: [{ ...ENTRY, noteStatus: 'DRAFT', diagnoses: [], addendaCount: 0 }], truncated: false });
    expect(el.textContent).toContain('Note in progress');
    expect(el.textContent).not.toContain('Malaria');
  });

  it('shows the problem when the history cannot be loaded', () => {
    const el = setup({ status: 500 });
    expect(el.querySelector('[role="alert"]')).not.toBeNull();
  });
});
