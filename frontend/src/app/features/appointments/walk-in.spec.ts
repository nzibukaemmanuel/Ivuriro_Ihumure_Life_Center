import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { Router } from '@angular/router';
import { SUMMARY } from '../patients/patients.testing';
import { APPOINTMENT, DOCTOR, configure } from './appointments.testing';
import { PatientPicker } from './patient-picker';
import { WalkIn } from './walk-in';

describe('WalkIn', () => {
  function setup() {
    configure(['APPOINTMENT_CHECKIN']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(WalkIn);
    fixture.detectChanges();
    http.expectOne('/api/v1/providers').flush([DOCTOR]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const add = () => [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Add walk-in')) as HTMLButtonElement;
    const fill = () => {
      fixture.debugElement.query(By.directive(PatientPicker)).componentInstance.picked.emit(SUMMARY);
      const select = el.querySelector('#provider') as HTMLSelectElement;
      select.value = 'd1';
      select.dispatchEvent(new Event('change'));
      fixture.detectChanges();
    };
    return { fixture, http, el, add, fill };
  }

  it('needs a patient and a doctor before it can be added', () => {
    const { fixture, add, fill } = setup();
    expect(add().disabled).toBe(true);
    fill();
    fixture.detectChanges();
    expect(add().disabled).toBe(false);
  });

  it('adds the walk-in and goes to today\'s list', () => {
    const { http, add, fill } = setup();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fill();
    add().click();
    const req = http.expectOne('/api/v1/appointments/walk-in');
    expect(req.request.body).toEqual({ patientId: 'p1', providerId: 'd1', reason: null });
    req.flush({ ...APPOINTMENT, source: 'WALK_IN', status: 'CHECKED_IN' });
    expect(navigate).toHaveBeenCalledWith(['/appointments'], { queryParams: { date: '2026-12-07' } });
  });

  it('explains when the doctor has no free time left today', () => {
    const { fixture, http, el, add, fill } = setup();
    fill();
    add().click();
    http.expectOne('/api/v1/appointments/walk-in').flush(
      { code: 'NO_SLOT_TODAY', message: 'This doctor has no free time left today.' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    expect(el.querySelector('.banner.error')?.textContent).toContain('no free time left today');
    expect(add().disabled).toBe(false); // can try another doctor
  });
});
