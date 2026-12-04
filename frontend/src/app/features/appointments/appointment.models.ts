export type AppointmentStatus = 'SCHEDULED' | 'CHECKED_IN' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';
export type AppointmentSource = 'BOOKED' | 'WALK_IN';
export type Weekday = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

export const WEEKDAYS: readonly Weekday[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];

export interface Provider {
  id: string;
  fullName: string;
}

export interface PatientRef {
  id: string;
  patientNumber: string;
  fullName: string;
}

export interface Appointment {
  id: string;
  patient: PatientRef;
  provider: Provider;
  startsAt: string;
  endsAt: string;
  status: AppointmentStatus;
  source: AppointmentSource;
  reason: string | null;
  checkedInAt: string | null;
  version: number;
}

export interface Queue {
  date: string;
  counts: Record<AppointmentStatus, number>;
  entries: Appointment[];
  truncated: boolean;
}

export interface Slot {
  start: string;
  end: string;
}

export interface DayAvailability {
  date: string;
  slots: Slot[];
}

export interface Availability {
  provider: Provider;
  days: DayAvailability[];
}

export interface WorkingBlock {
  day: Weekday;
  start: string;
  end: string;
  slotMinutes: number;
}

export interface TimeOff {
  id: string;
  startsAt: string;
  endsAt: string;
  reason: string | null;
  /** Booked appointments inside the period; only present in the response to adding it. */
  affectedAppointments: number | null;
}

export interface Schedule {
  provider: Provider;
  workingHours: WorkingBlock[];
  timeOff: TimeOff[];
}
