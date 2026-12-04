import { Appointment, Queue } from './appointment.models';

export { configure } from '../patients/patients.testing';

export const DOCTOR = { id: 'd1', fullName: 'Dr. Fidele Nzayikorera' };

/** An appointment at 09:00-09:30 Kampala time on 2026-12-07 (06:00Z), scheduled and not yet arrived. */
export const APPOINTMENT: Appointment = {
  id: 'a1',
  patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello' },
  provider: DOCTOR,
  startsAt: '2026-12-07T06:00:00Z',
  endsAt: '2026-12-07T06:30:00Z',
  status: 'SCHEDULED',
  source: 'BOOKED',
  reason: 'Fever for three days',
  checkedInAt: null,
  version: 2,
};

export function queue(entries: Appointment[], date = '2026-12-07'): Queue {
  const counts = { SCHEDULED: 0, CHECKED_IN: 0, COMPLETED: 0, CANCELLED: 0, NO_SHOW: 0 };
  entries.forEach((e) => counts[e.status]++);
  return { date, counts, entries, truncated: false };
}
