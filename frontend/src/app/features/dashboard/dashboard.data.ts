import {
  ActivityRow,
  AppointmentRow,
  DoctorRow,
  OverviewSummary,
  PatientRow,
  QuickAction,
  StatCardModel,
} from './dashboard.models';

/**
 * PLACEHOLDER DATA matching the approved dashboard design.
 * Not real clinic data: each block is replaced by an API call as its backend phase ships
 * (patients: Phase 3, appointments: Phase 4, reports: Phase 10).
 */

export const STATS: readonly StatCardModel[] = [
  {
    label: 'Patients', value: 1248, changePct: 12, icon: 'group', color: '#2f6fed', soft: '#e8f0fe',
    trend: [14, 16, 15, 18, 17, 21, 19, 22, 20, 24, 23, 27],
  },
  {
    label: 'Appointments', value: 356, changePct: 8, icon: 'calendar_month', color: '#16a34a', soft: '#e6f6ec',
    trend: [20, 22, 19, 24, 22, 25, 21, 26, 24, 28, 25, 29],
  },
  {
    label: 'Doctors', value: 28, changePct: 2, icon: 'person', color: '#8b5cf6', soft: '#f1eafe',
    trend: [18, 20, 17, 21, 19, 18, 22, 20, 23, 19, 21, 22],
  },
  {
    label: 'Reports', value: 842, changePct: 15, icon: 'description', color: '#f59e0b', soft: '#fff3e0',
    trend: [10, 12, 11, 14, 13, 16, 15, 17, 16, 19, 18, 21],
  },
];

export const TODAYS_APPOINTMENTS: readonly AppointmentRow[] = [
  { time: '09:00 AM', patient: 'John Smith', reason: 'General Consultation', status: 'Confirmed', color: '#2f6fed' },
  { time: '10:30 AM', patient: 'Emily Davis', reason: 'Follow-up Visit', status: 'Confirmed', color: '#16a34a' },
  { time: '11:30 AM', patient: 'Michael Brown', reason: 'Blood Test', status: 'Pending', color: '#0ea5e9' },
  { time: '02:00 PM', patient: 'Sarah Wilson', reason: 'Consultation', status: 'Confirmed', color: '#8b5cf6' },
  { time: '03:30 PM', patient: 'David Lee', reason: 'X-Ray', status: 'Pending', color: '#8b5cf6' },
];

export const OVERVIEW = {
  labels: ['May 10', 'May 11', 'May 12', 'May 13', 'May 14', 'May 15', 'May 16'],
  values: [30, 56, 45, 46, 74, 81, 74],
  summary: [
    { label: 'Total Appointments', value: 356, changePct: 8 },
    { label: 'Completed', value: 289, changePct: 10 },
    { label: 'Cancelled', value: 32, changePct: -5 },
    { label: 'No Show', value: 35, changePct: -3 },
  ] as readonly OverviewSummary[],
};

export const QUICK_ACTIONS: readonly QuickAction[] = [
  { title: 'New Patient', hint: 'Add a new patient to the system', icon: 'person_add', color: '#16a34a', soft: '#e6f6ec', link: '/patients' },
  { title: 'Schedule Appointment', hint: 'Book a new appointment', icon: 'event_available', color: '#2f6fed', soft: '#e8f0fe', link: '/appointments' },
  { title: 'Upload Report', hint: 'Upload patient report', icon: 'upload', color: '#8b5cf6', soft: '#f1eafe', link: '/reports' },
  { title: 'Prescription', hint: 'Create new prescription', icon: 'prescriptions', color: '#f59e0b', soft: '#fff3e0', link: '/pharmacy' },
];

export const RECENT_PATIENTS: readonly PatientRow[] = [
  { name: 'John Smith', age: 45, gender: 'Male', lastVisit: 'May 15, 2025', phone: '(555) 123-4567', status: 'Active' },
  { name: 'Emily Davis', age: 32, gender: 'Female', lastVisit: 'May 14, 2025', phone: '(555) 234-5678', status: 'Active' },
  { name: 'Michael Brown', age: 28, gender: 'Male', lastVisit: 'May 13, 2025', phone: '(555) 345-6789', status: 'Active' },
  { name: 'Sarah Wilson', age: 41, gender: 'Female', lastVisit: 'May 12, 2025', phone: '(555) 456-7890', status: 'Active' },
  { name: 'David Lee', age: 36, gender: 'Male', lastVisit: 'May 11, 2025', phone: '(555) 567-8901', status: 'Active' },
];

export const DOCTORS: readonly DoctorRow[] = [
  { name: 'Dr. Sarah Johnson', specialty: 'Cardiologist', status: 'Available', hours: '9:00 AM - 5:00 PM' },
  { name: 'Dr. Michael Chen', specialty: 'Neurologist', status: 'Available', hours: '10:00 AM - 6:00 PM' },
  { name: 'Dr. Emily Rodriguez', specialty: 'Pediatrician', status: 'Busy', hours: '9:00 AM - 1:00 PM' },
  { name: 'Dr. James Wilson', specialty: 'Orthopedic', status: 'Unavailable', hours: 'On Leave' },
  { name: 'Dr. Lisa Thompson', specialty: 'Dermatologist', status: 'Available', hours: '11:00 AM - 7:00 PM' },
];

export const ACTIVITY: readonly ActivityRow[] = [
  { icon: 'calendar_month', color: '#2f6fed', soft: '#e8f0fe', title: 'New appointment scheduled', detail: 'John Smith – May 16, 9:00 AM', ago: '2 min ago' },
  { icon: 'upload', color: '#8b5cf6', soft: '#f1eafe', title: 'Report uploaded', detail: 'Emily Davis – Blood Test', ago: '15 min ago' },
  { icon: 'person_add', color: '#16a34a', soft: '#e6f6ec', title: 'New patient registered', detail: 'Michael Brown', ago: '1 hr ago' },
  { icon: 'prescriptions', color: '#f59e0b', soft: '#fff3e0', title: 'Prescription created', detail: 'Sarah Wilson', ago: '2 hr ago' },
  { icon: 'attach_money', color: '#16a34a', soft: '#e6f6ec', title: 'Payment received', detail: 'Invoice #INV-2025-1248', ago: '3 hr ago' },
];
