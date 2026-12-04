import {
  ActivityRow,
  AppointmentRow,
  DoctorRow,
  OverviewSummary,
  PatientRow,
  QuickAction,
  StatCardModel,
} from './dashboard.models';

export const DOCTOR_NAME = 'DR. Fidele NZAYIKORERA';

/**
 * No demo figures: every block starts empty and is filled by an API call as its backend phase ships
 * (patients: Phase 3, appointments: Phase 4, reports: Phase 10). The doctor below is the clinic's own doctor.
 */

export const STATS: readonly StatCardModel[] = [
  { label: 'Patients', value: 0, changePct: null, icon: 'group', color: '#2f6fed', soft: '#e8f0fe', trend: [] },
  { label: 'Appointments', value: 0, changePct: null, icon: 'calendar_month', color: '#16a34a', soft: '#e6f6ec', trend: [] },
  { label: 'Doctors', value: 1, changePct: null, icon: 'person', color: '#8b5cf6', soft: '#f1eafe', trend: [] },
  { label: 'Reports', value: 0, changePct: null, icon: 'description', color: '#f59e0b', soft: '#fff3e0', trend: [] },
];

export const TODAYS_APPOINTMENTS: readonly AppointmentRow[] = [];

export const OVERVIEW = {
  labels: [] as readonly string[],
  values: [] as readonly number[],
  summary: [] as readonly OverviewSummary[],
};

export const QUICK_ACTIONS: readonly QuickAction[] = [
  { title: 'New Patient', hint: 'Add a new patient to the system', icon: 'person_add', color: '#16a34a', soft: '#e6f6ec', link: '/patients/new' },
  { title: 'Schedule Appointment', hint: 'Book a new appointment', icon: 'event_available', color: '#2f6fed', soft: '#e8f0fe', link: '/appointments/new' },
  { title: 'Upload Report', hint: 'Upload patient report', icon: 'upload', color: '#8b5cf6', soft: '#f1eafe', link: '/reports' },
  { title: 'Prescription', hint: 'Create new prescription', icon: 'prescriptions', color: '#f59e0b', soft: '#fff3e0', link: '/pharmacy' },
];

export const RECENT_PATIENTS: readonly PatientRow[] = [];

export const DOCTORS: readonly DoctorRow[] = [
  { name: DOCTOR_NAME },
];

export const ACTIVITY: readonly ActivityRow[] = [];
