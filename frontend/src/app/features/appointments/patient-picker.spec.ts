import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SUMMARY, configure, page } from '../patients/patients.testing';
import { PatientPicker } from './patient-picker';

describe('PatientPicker', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  function setup() {
    configure(['PATIENT_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PatientPicker);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const type = (text: string) => {
      const input = el.querySelector('#patient-q') as HTMLInputElement;
      input.value = text;
      input.dispatchEvent(new Event('input'));
      vi.advanceTimersByTime(300);
    };
    return { fixture, http, el, type };
  }

  it('does not search for fewer than two letters', () => {
    const { http, type } = setup();
    type('g');
    http.expectNone((r) => r.url === '/api/v1/patients');
  });

  it('searches active patients after typing pauses and reports the one chosen', () => {
    const { fixture, http, el, type } = setup();
    const picked = vi.fn();
    fixture.componentInstance.picked.subscribe(picked);
    type('grace');
    const req = http.expectOne((r) => r.url === '/api/v1/patients');
    expect(req.request.params.get('search')).toBe('grace');
    expect(req.request.params.get('status')).toBe('ACTIVE');
    req.flush(page([SUMMARY]));
    fixture.detectChanges();

    (el.querySelector('.results button') as HTMLButtonElement).click();
    expect(picked).toHaveBeenCalledWith(SUMMARY);
  });

  it('tells the user to register the patient when nobody matches', () => {
    const { fixture, http, el, type } = setup();
    type('zzz');
    http.expectOne((r) => r.url === '/api/v1/patients').flush(page([]));
    fixture.detectChanges();
    expect(el.textContent).toContain('Register the patient first.');
  });
});
