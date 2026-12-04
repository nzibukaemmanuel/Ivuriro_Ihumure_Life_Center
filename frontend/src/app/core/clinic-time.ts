/**
 * The clinic keeps Uganda time (Africa/Kampala, UTC+3, no daylight saving) whatever the browser's own zone is, so
 * a receptionist travelling or a laptop set to another zone still sees the same appointment times. Dates are
 * handled as "yyyy-MM-dd" strings and never as local-zone Date objects, which is where off-by-one-day bugs start.
 */
export const CLINIC_TZ = 'Africa/Kampala';
const OFFSET = '+03:00';

const time = new Intl.DateTimeFormat('en-GB', { timeZone: CLINIC_TZ, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
const day = new Intl.DateTimeFormat('en-CA', { timeZone: CLINIC_TZ, year: 'numeric', month: '2-digit', day: '2-digit' });
const longDay = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'UTC', weekday: 'short', day: 'numeric', month: 'short', year: 'numeric',
});
const shortDay = new Intl.DateTimeFormat('en-GB', { timeZone: 'UTC', weekday: 'short', day: 'numeric', month: 'short' });

/** "08:30" in clinic time. */
export function clinicTime(iso: string | Date): string {
  return time.format(new Date(iso));
}

/** The clinic-local calendar date, "2026-12-07". */
export function clinicDate(iso: string | Date): string {
  return day.format(new Date(iso));
}

export function todayInClinic(now: Date = new Date()): string {
  return clinicDate(now);
}

/** Calendar arithmetic on "yyyy-MM-dd" strings, done in UTC so the browser zone cannot interfere. */
export function addDays(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

/** "Mon, 7 Dec 2026". */
export function longDate(date: string): string {
  return longDay.format(new Date(`${date}T00:00:00Z`));
}

/** "Mon 7 Dec". */
export function shortDate(date: string): string {
  return shortDay.format(new Date(`${date}T00:00:00Z`));
}

/** Turns clinic-local "2026-12-07" and "08:30" into the UTC instant the API expects. */
export function clinicInstant(date: string, hhmm: string): string {
  return new Date(`${date}T${hhmm}:00${OFFSET}`).toISOString();
}

/** Turns a datetime-local input value ("2026-12-07T08:30") into a UTC instant, reading it as clinic time. */
export function clinicInstantFromInput(value: string): string {
  const withSeconds = value.length === 16 ? `${value}:00` : value;
  return new Date(`${withSeconds}${OFFSET}`).toISOString();
}

export function isDateString(value: string | null | undefined): value is string {
  return !!value && /^\d{4}-\d{2}-\d{2}$/.test(value) && !Number.isNaN(Date.parse(`${value}T00:00:00Z`));
}
