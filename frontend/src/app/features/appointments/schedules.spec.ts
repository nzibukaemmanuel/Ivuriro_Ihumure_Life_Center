import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Schedule } from './appointment.models';
import { DOCTOR, configure } from './appointments.testing';
import { Schedules } from './schedules';

const SCHEDULE: Schedule = {
  provider: DOCTOR,
  workingHours: [{ day: 'MONDAY', start: '08:00', end: '12:00', slotMinutes: 30 }],
  timeOff: [{ id: 't1', startsAt: '2026-12-24T05:00:00Z', endsAt: '2026-12-24T14:00:00Z', reason: 'Leave', affectedAppointments: null }],
};

describe('Schedules', () => {
  function setup(permissions: string[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Schedules);
    fixture.detectChanges();
    http.expectOne('/api/v1/providers').flush([DOCTOR]);
    fixture.detectChanges();
    http.expectOne('/api/v1/providers/d1/schedule').flush(SCHEDULE);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  it('lets people who may only read see the hours and time off, without editing controls', () => {
    const { el } = setup(['SCHEDULE_READ']);
    expect(el.textContent).toContain('Monday');
    expect(el.textContent).toContain('08:00–12:00');
    expect(el.textContent).toContain('Leave');
    expect(el.textContent).toContain('24 Dec'); // shown in clinic time
    expect(el.querySelector('input[type="time"]')).toBeNull();
    expect(el.querySelector('input[type="datetime-local"]')).toBeNull();
  });

  it('gives an administrator editable rows', () => {
    const { el } = setup(['SCHEDULE_READ', 'SCHEDULE_WRITE']);
    expect((el.querySelector('#start-0') as HTMLInputElement).value).toBe('08:00');
    expect((el.querySelector('#mins-0') as HTMLInputElement).value).toBe('30');
  });

  it('saves the rows as edited', () => {
    const { fixture, http, el } = setup(['SCHEDULE_READ', 'SCHEDULE_WRITE']);
    const end = el.querySelector('#end-0') as HTMLInputElement;
    end.value = '13:00';
    end.dispatchEvent(new Event('input'));
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const put = http.expectOne('/api/v1/providers/d1/working-hours');
    expect(put.request.body).toEqual({ blocks: [{ day: 'MONDAY', start: '08:00', end: '13:00', slotMinutes: 30 }] });
    put.flush({ ...SCHEDULE, workingHours: [{ day: 'MONDAY', start: '08:00', end: '13:00', slotMinutes: 30 }] });
    fixture.detectChanges();
    expect(el.textContent).toContain('Working hours saved.');
  });

  it('shows a server complaint under the row it is about', () => {
    const { fixture, http, el } = setup(['SCHEDULE_READ', 'SCHEDULE_WRITE']);
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/providers/d1/working-hours').flush(
      { code: 'VALIDATION_FAILED', message: 'Please check the highlighted fields.', violations: [{ field: 'blocks[0].end', message: 'Must be a whole number of visits.' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();
    expect(el.querySelector('.block .err')?.textContent).toContain('whole number of visits');
  });

  it('warns about booked appointments inside new time off, converting local times to UTC', () => {
    const { fixture, http, el } = setup(['SCHEDULE_READ', 'SCHEDULE_WRITE']);
    const set = (id: string, value: string) => {
      const input = el.querySelector(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    set('#off-start', '2026-12-28T08:00');
    set('#off-end', '2026-12-28T17:00');
    const form = el.querySelectorAll('form')[1] as HTMLFormElement;
    form.dispatchEvent(new Event('submit'));

    const post = http.expectOne('/api/v1/providers/d1/time-off');
    expect(post.request.body).toEqual({ startsAt: '2026-12-28T05:00:00.000Z', endsAt: '2026-12-28T14:00:00.000Z', reason: null });
    post.flush({ id: 't2', startsAt: '2026-12-28T05:00:00Z', endsAt: '2026-12-28T14:00:00Z', reason: null, affectedAppointments: 2 });
    http.expectOne('/api/v1/providers/d1/schedule').flush(SCHEDULE);
    fixture.detectChanges();
    expect(el.querySelector('.banner.warn')?.textContent).toContain('2 booked appointments fall inside');
  });

  it('removes time off', () => {
    const { fixture, http, el } = setup(['SCHEDULE_READ', 'SCHEDULE_WRITE']);
    const remove = [...el.querySelectorAll('.plain button')].find((b) => b.textContent?.includes('Remove')) as HTMLButtonElement;
    remove.click();
    http.expectOne('/api/v1/providers/d1/time-off/t1').flush(null);
    http.expectOne('/api/v1/providers/d1/schedule').flush({ ...SCHEDULE, timeOff: [] });
    fixture.detectChanges();
    expect(el.textContent).toContain('Time off removed.');
  });

  it('groups the hours by day, shows closed days, and totals the week', () => {
    const { el } = setup(['SCHEDULE_READ', 'SCHEDULE_WRITE']);
    expect(el.querySelectorAll('.day').length).toBe(7);
    expect(el.querySelectorAll('.day.closed').length).toBe(6);
    expect(el.textContent).toContain('1 working day · 4 hours a week');
    expect(el.querySelector('.day:not(.closed) .total')?.textContent).toContain('4h');
  });

  it('adds the afternoon after a morning, and copies Monday to Tuesday–Friday', () => {
    const { fixture, http, el } = setup(['SCHEDULE_READ', 'SCHEDULE_WRITE']);
    (el.querySelector('.day:not(.closed) .add-range') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect((el.querySelector('#start-1') as HTMLInputElement).value).toBe('14:00');
    expect((el.querySelector('#end-1') as HTMLInputElement).value).toBe('17:00');
    const copy = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Copy Monday')) as HTMLButtonElement;
    copy.click();
    fixture.detectChanges();
    expect(el.querySelectorAll('.day.closed').length).toBe(2);
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const put = http.expectOne('/api/v1/providers/d1/working-hours');
    expect(put.request.body.blocks.length).toBe(10);
    expect(put.request.body.blocks.filter((b: { day: string }) => b.day === 'FRIDAY').length).toBe(2);
  });

  it('removes a range, leaving the day closed', () => {
    const { fixture, el } = setup(['SCHEDULE_READ', 'SCHEDULE_WRITE']);
    (el.querySelector('.icon-btn') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el.querySelectorAll('.day.closed').length).toBe(7);
    expect(el.textContent).toContain('Not working any day of the week.');
  });
});
