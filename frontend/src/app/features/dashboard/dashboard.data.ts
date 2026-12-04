import { AppointmentStatus } from '../appointments/appointment.models';
import { PillTone } from '../../shared/ui/status-pill';
import { QuickAction } from './dashboard.models';

/** Shortcuts, each shown only to people who hold the permission the destination needs. */
export const QUICK_ACTIONS: readonly QuickAction[] = [
  { title: 'New Patient', hint: 'Register a new patient', icon: 'person_add', color: '#16a34a', soft: '#e6f6ec', link: '/patients/new', permission: 'PATIENT_WRITE' },
  { title: 'Schedule Appointment', hint: 'Book a new appointment', icon: 'event_available', color: '#2f6fed', soft: '#e8f0fe', link: '/appointments/new', permission: 'APPOINTMENT_WRITE' },
  { title: 'Clinic Queue', hint: 'See who is waiting', icon: 'stethoscope', color: '#0ea5e9', soft: '#e0f2fe', link: '/visits', permission: 'CLINICAL_READ' },
  { title: 'Laboratory', hint: 'Tests to collect and verify', icon: 'science', color: '#8b5cf6', soft: '#f1eafe', link: '/laboratory', permission: 'LAB_READ' },
  { title: 'Pharmacy', hint: 'Medicines to dispense', icon: 'sell', color: '#f59e0b', soft: '#fff3e0', link: '/pharmacy', permission: 'PHARMACY_READ' },
  { title: 'Billing', hint: 'Accounts and payments', icon: 'paid', color: '#16a34a', soft: '#e6f6ec', link: '/billing', permission: 'BILLING_READ' },
  { title: 'Reports', hint: 'Figures for a period', icon: 'description', color: '#f59e0b', soft: '#fff3e0', link: '/reports', permission: 'REPORT_READ' },
];

export const APPOINTMENT_LABELS: Record<AppointmentStatus, string> = {
  SCHEDULED: 'Scheduled', CHECKED_IN: 'Checked in', COMPLETED: 'Completed', CANCELLED: 'Cancelled', NO_SHOW: 'No-show',
};

export const APPOINTMENT_TONES: Record<AppointmentStatus, PillTone> = {
  SCHEDULED: 'blue', CHECKED_IN: 'orange', COMPLETED: 'green', CANCELLED: 'gray', NO_SHOW: 'gray',
};
