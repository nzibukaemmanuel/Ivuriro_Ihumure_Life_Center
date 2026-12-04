import {
  addDays, clinicDate, clinicInstant, clinicInstantFromInput, clinicTime, isDateString, longDate, shortDate, todayInClinic,
} from './clinic-time';

describe('clinic time', () => {
  it('shows times in Kampala time whatever the browser zone is', () => {
    expect(clinicTime('2026-12-07T05:30:00Z')).toBe('08:30');
    expect(clinicTime('2026-12-07T20:59:00Z')).toBe('23:59');
    expect(clinicTime('2026-12-07T21:00:00Z')).toBe('00:00'); // midnight is 00:00, never 24:00
  });

  it('puts an instant on the clinic day, not the UTC day', () => {
    expect(clinicDate('2026-12-06T21:30:00Z')).toBe('2026-12-07'); // 00:30 Monday in Kampala
    expect(clinicDate('2026-12-07T20:59:00Z')).toBe('2026-12-07');
    expect(clinicDate('2026-12-07T21:00:00Z')).toBe('2026-12-08');
    expect(todayInClinic(new Date('2026-12-07T22:00:00Z'))).toBe('2026-12-08');
  });

  it('does calendar arithmetic without zone surprises', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
    expect(addDays('2026-03-01', -1)).toBe('2026-02-28');
    expect(addDays('2028-02-28', 1)).toBe('2028-02-29');
    expect(addDays('2026-12-07', 0)).toBe('2026-12-07');
  });

  it('formats dates for people', () => {
    expect(longDate('2026-12-07')).toBe('Mon, 7 Dec 2026');
    expect(shortDate('2026-12-07')).toBe('Mon 7 Dec');
  });

  it('turns clinic-local input into the UTC instant the API expects', () => {
    expect(clinicInstant('2026-12-07', '08:30')).toBe('2026-12-07T05:30:00.000Z');
    expect(clinicInstantFromInput('2026-12-07T00:30')).toBe('2026-12-06T21:30:00.000Z');
    expect(clinicInstantFromInput('2026-12-07T08:30:15')).toBe('2026-12-07T05:30:15.000Z');
  });

  it('recognises well-formed dates only', () => {
    expect(isDateString('2026-12-07')).toBe(true);
    for (const bad of ['', null, undefined, 'tomorrow', '07/12/2026', '2026-13-40', '2026-12-7']) {
      expect(isDateString(bad as string | null | undefined)).toBe(false);
    }
  });
});
