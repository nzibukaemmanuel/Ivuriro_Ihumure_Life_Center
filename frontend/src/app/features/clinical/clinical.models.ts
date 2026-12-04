export type VisitStatus = 'WAITING' | 'READY_FOR_DOCTOR' | 'IN_CONSULTATION' | 'COMPLETED';
export type Priority = 'EMERGENCY' | 'URGENT' | 'ROUTINE';

export interface Assessment {
  id: string;
  temperatureC: number | null;
  pulseBpm: number | null;
  systolicMmhg: number | null;
  diastolicMmhg: number | null;
  respiratoryRate: number | null;
  oxygenPercent: number | null;
  weightKg: number | null;
  heightCm: number | null;
  bmi: number | null;
  painScore: number | null;
  chiefComplaint: string;
  priority: Priority;
  note: string | null;
  recordedAt: string;
  recordedBy: string | null;
}

export interface Visit {
  id: string;
  patient: { id: string; patientNumber: string; fullName: string };
  provider: { id: string; fullName: string };
  appointmentId: string;
  status: VisitStatus;
  priority: Priority;
  chiefComplaint: string | null;
  arrivedAt: string;
  latest: Assessment | null;
  history: Assessment[];
  version: number;
}

export interface AssessmentInput {
  temperatureC: number | null;
  pulseBpm: number | null;
  systolicMmhg: number | null;
  diastolicMmhg: number | null;
  respiratoryRate: number | null;
  oxygenPercent: number | null;
  weightKg: number | null;
  heightCm: number | null;
  painScore: number | null;
  chiefComplaint: string;
  priority: Priority;
  note: string | null;
}

export interface Diagnosis {
  icd10Code: string | null;
  description: string;
  primary: boolean;
}

export interface Addendum {
  id: string;
  body: string;
  addedAt: string;
  addedBy: string | null;
}

export interface Consultation {
  id: string;
  visitId: string;
  status: 'DRAFT' | 'COMPLETED';
  patient: { id: string; patientNumber: string; fullName: string };
  doctor: { id: string; fullName: string };
  history: string | null;
  examination: string | null;
  plan: string | null;
  diagnoses: Diagnosis[];
  addenda: Addendum[];
  startedAt: string;
  completedAt: string | null;
  version: number;
}

export interface ConsultationDraft {
  version: number;
  history: string;
  examination: string;
  plan: string;
  diagnoses: Diagnosis[];
}

export const STATUS_LABELS: Record<VisitStatus, string> = {
  WAITING: 'Waiting for vitals',
  READY_FOR_DOCTOR: 'Ready for doctor',
  IN_CONSULTATION: 'With the doctor',
  COMPLETED: 'Finished',
};

export const PRIORITY_LABELS: Record<Priority, string> = {
  EMERGENCY: 'Emergency',
  URGENT: 'Urgent',
  ROUTINE: 'Routine',
};
