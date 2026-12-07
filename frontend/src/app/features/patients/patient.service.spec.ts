import { HttpErrorResponse } from '@angular/common/http';
import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PatientInput } from './patient.models';
import { PatientService, describeError } from './patient.service';
import { configure } from './patients.testing';

const INPUT: PatientInput = {
  firstName: 'Grace', lastName: 'Akello', otherNames: null, sex: 'FEMALE', dateOfBirth: '1990-05-17', dobEstimated: false,
  phone: null, alternativePhone: null, email: null, nationalId: null, district: null, address: null,
  nextOfKinName: null, nextOfKinRelationship: null, nextOfKinPhone: null, bloodGroup: null,
};

describe('PatientService', () => {
  let http: HttpTestingController;
  let service: PatientService;

  beforeEach(() => {
    configure([]);
    http = TestBed.inject(HttpTestingController);
    service = TestBed.inject(PatientService);
  });
  afterEach(() => http.verify());

  it('search sends trimmed text, status and paging, and omits empty text', () => {
    service.search({ search: '  akello ', status: 'ACTIVE', page: 2, size: 20 }).subscribe();
    const r = http.expectOne((req) => req.url === '/api/v1/patients');
    expect(r.request.params.get('search')).toBe('akello');
    expect(r.request.params.get('status')).toBe('ACTIVE');
    expect(r.request.params.get('page')).toBe('2');
    r.flush({});

    service.search({ search: '   ', status: 'ARCHIVED', page: 0, size: 20 }).subscribe();
    const empty = http.expectOne((req) => req.url === '/api/v1/patients');
    expect(empty.request.params.has('search')).toBe(false);
    empty.flush({});
  });

  it('register carries the duplicate confirmation, update carries the version', () => {
    service.register(INPUT, false).subscribe();
    service.register(INPUT, true).subscribe();
    const [plain, confirmed] = http.match('/api/v1/patients');
    expect(plain.request.body).toMatchObject({ firstName: 'Grace', confirmNotDuplicate: false });
    expect(confirmed.request.body.confirmNotDuplicate).toBe(true);
    plain.flush({});
    confirmed.flush({});

    service.update('p1', 7, INPUT).subscribe();
    const put = http.expectOne('/api/v1/patients/p1');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body.version).toBe(7);
    put.flush({});
  });

  it('allergy and consent calls hit the nested endpoints with the right bodies', () => {
    service.updateAllergy('p1', { id: 'a1', substance: 'X', reaction: 'Rash', severity: 'SEVERE', status: 'ACTIVE', notedOn: null, version: 2 }, 'RESOLVED').subscribe();
    const a = http.expectOne('/api/v1/patients/p1/allergies/a1');
    expect(a.request.body).toEqual({ version: 2, reaction: 'Rash', severity: 'SEVERE', status: 'RESOLVED' });
    a.flush({});

    service.recordConsent('p1', { consentType: 'DATA_PROCESSING', granted: true, givenBy: 'GUARDIAN', note: 'Mother' }).subscribe();
    const c = http.expectOne('/api/v1/patients/p1/consents');
    expect(c.request.method).toBe('POST');
    expect(c.request.body.givenBy).toBe('GUARDIAN');
    c.flush({});
  });

  describe('describeError', () => {
    const err = (status: number, error: unknown = null) => new HttpErrorResponse({ status, error });

    it('uses the server message for client errors and joins field problems', () => {
      expect(describeError(err(409, { message: 'Already archived' }))).toBe('Already archived');
      expect(describeError(err(400, { violations: [{ field: 'a', message: 'One.' }, { field: 'b', message: 'Two.' }] }))).toBe('One. Two.');
    });

    it('explains a bare "Not Found" instead of showing it, but keeps specific not-found messages', () => {
      expect(describeError(err(404, { message: 'Not Found' }))).toContain('Refresh the page');
      expect(describeError(err(404))).toContain('Refresh the page');
      expect(describeError(err(404, { message: 'Patient not found' }))).toBe('Patient not found');
    });

    it('never shows raw server errors, only friendly text', () => {
      expect(describeError(err(500, { message: 'NullPointerException at com.clinic' }))).toBe('Something went wrong. Please try again.');
      expect(describeError(err(0))).toContain('Cannot reach the server');
      expect(describeError(err(403))).toContain('permission');
      expect(describeError(new Error('boom'), 'Custom')).toBe('Custom');
    });
  });
});
