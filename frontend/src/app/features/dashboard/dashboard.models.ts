import { PillTone } from '../../shared/ui/status-pill';

export interface StatCardModel {
  label: string;
  value: number;
  changePct: number | null; // null = nothing to compare yet
  icon: string;
  color: string; // accent for icon and sparkline
  soft: string; // icon background
  trend: readonly number[];
}

export interface AppointmentRow {
  time: string;
  patient: string;
  reason: string;
  status: 'Confirmed' | 'Pending';
  color: string;
}

export interface OverviewSummary {
  label: string;
  value: number;
  changePct: number; // negative = down
}

export interface QuickAction {
  title: string;
  hint: string;
  icon: string;
  color: string;
  soft: string;
  link: string;
}

export interface PatientRow {
  name: string;
  age: number;
  gender: string;
  lastVisit: string;
  phone: string;
  status: string;
}

export interface DoctorRow {
  name: string;
  specialty?: string;
  status?: 'Available' | 'Busy' | 'Unavailable';
  hours?: string;
}

export interface ActivityRow {
  icon: string;
  color: string;
  soft: string;
  title: string;
  detail: string;
  ago: string;
}

export const DOCTOR_TONE: Record<NonNullable<DoctorRow['status']>, PillTone> = {
  Available: 'green',
  Busy: 'orange',
  Unavailable: 'gray',
};
