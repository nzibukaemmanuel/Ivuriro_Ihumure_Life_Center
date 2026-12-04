import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { PatientForm } from './patient-form';
import { PATIENT, configure } from './patients.testing';

describe('PatientForm', () => {
  function setup(id?: string) {
    configure(['PATIENT_WRITE']);
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(PatientForm);
    if (id) fixture.componentRef.setInput('id', id);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const type = (selector: string, value: string) => {
      const input = el.querySelector(selector) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    const submit = () => {
      (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
      fixture.detectChanges();
    };
    const fillRequired = () => {
      type('#firstName', '  Grace ');
      type('#lastName', 'Akello');
      type('#dateOfBirth', '1990-05-17');
    };
    return { fixture, http, el, navigate, type, submit, fillRequired };
  }

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('does not call the server until the required fields are filled, and says what is missing', () => {
    const { el, http, submit } = setup();
    submit();
    http.expectNone('/api/v1/patients');
    expect(el.textContent).toContain('First name is required');
    expect(el.textContent).toContain('Last name is required');
    expect(el.textContent).toContain('Enter the date of birth');
  });

  it('registers with trimmed text and empty optional fields as null, then opens the new patient', () => {
    const { http, navigate, submit, fillRequired, type } = setup();
    fillRequired();
    type('#phone', '0700 123 456');
    submit();

    const req = http.expectOne('/api/v1/patients');
    expect(req.request.body).toMatchObject({
      firstName: 'Grace', lastName: 'Akello', dateOfBirth: '1990-05-17', phone: '0700 123 456',
      otherNames: null, email: null, nationalId: null, confirmNotDuplicate: false,
    });
    req.flush({ ...PATIENT, id: 'new-id' });
    expect(navigate).toHaveBeenCalledWith(['/patients', 'new-id']);
  });

  it('shows possible duplicates and registers only after the user confirms it is someone else', () => {
    const { fixture, el, http, submit, fillRequired } = setup();
    fillRequired();
    submit();
    http.expectOne('/api/v1/patients').flush(
      {
        code: 'POSSIBLE_DUPLICATE',
        details: [{ id: 'old', patientNumber: 'IIL-000009', firstName: 'Gracia', lastName: 'Akelo', dateOfBirth: '1990-05-17',
          district: 'Gulu', maskedPhone: '+2567*****456', status: 'ACTIVE', reasons: ['PHONE_AND_NAME'] }],
      },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();

    const warning = el.querySelector('.dupes') as HTMLElement;
    expect(warning.textContent).toContain('may already be registered');
    expect(warning.textContent).toContain('Gracia Akelo');
    expect(warning.textContent).toContain('IIL-000009');
    expect(warning.textContent).toContain('+2567*****456');

    (warning.querySelector('button') as HTMLButtonElement).click();
    const again = http.expectOne('/api/v1/patients');
    expect(again.request.body.confirmNotDuplicate).toBe(true);
    again.flush(PATIENT);
  });

  it('drops the duplicate warning when the user changes anything, because the matches are now stale', () => {
    const { fixture, el, http, submit, fillRequired, type } = setup();
    fillRequired();
    submit();
    http.expectOne('/api/v1/patients').flush(
      { code: 'POSSIBLE_DUPLICATE', details: [{ id: 'old', patientNumber: 'IIL-1', firstName: 'A', lastName: 'B', dateOfBirth: '1990-01-01', district: null, maskedPhone: null, status: 'ACTIVE', reasons: [] }] },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    expect(el.querySelector('.dupes')).toBeTruthy();

    type('#lastName', 'Different');
    fixture.detectChanges();
    expect(el.querySelector('.dupes')).toBeNull();
  });

  it('shows the server finding under the field it belongs to', () => {
    const { fixture, el, http, submit, fillRequired, type } = setup();
    fillRequired();
    type('#phone', '123');
    submit();
    http.expectOne('/api/v1/patients').flush(
      { code: 'VALIDATION_FAILED', violations: [{ field: 'phone', message: 'Enter a Ugandan phone number such as 0700 123456.' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();

    const field = (el.querySelector('#phone') as HTMLElement).closest('.field') as HTMLElement;
    expect(field.textContent).toContain('Enter a Ugandan phone number');
    expect(el.querySelector('[role=alert]')?.textContent).toContain('Please correct the highlighted fields.');
  });

  it('edit mode loads the patient, saves with the version it loaded, and reports a stale save', () => {
    const { fixture, el, http, navigate, submit, type } = setup('p1');
    http.expectOne('/api/v1/patients/p1').flush(PATIENT);
    fixture.detectChanges();

    expect((el.querySelector('#firstName') as HTMLInputElement).value).toBe('Grace');
    expect((el.querySelector('#nationalId') as HTMLInputElement).value).toBe('CM12345678ABCD');
    expect(el.querySelector('h1')?.textContent).toContain('Edit patient');

    type('#district', 'Kampala');
    submit();
    const put = http.expectOne('/api/v1/patients/p1');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toMatchObject({ version: 3, district: 'Kampala', firstName: 'Grace' });
    put.flush({ code: 'CONCURRENT_UPDATE', message: 'The record was changed by someone else. Reload it and try again' },
      { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();

    expect(el.querySelector('[role=alert]')?.textContent).toContain('changed by someone else');
    expect(navigate).not.toHaveBeenCalled();
  });
});
