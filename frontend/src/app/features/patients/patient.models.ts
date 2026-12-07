export type Sex = 'MALE' | 'FEMALE' | 'OTHER';
export type PatientStatus = 'ACTIVE' | 'ARCHIVED';
export type Severity = 'MILD' | 'MODERATE' | 'SEVERE' | 'LIFE_THREATENING';
export type AllergyStatus = 'ACTIVE' | 'RESOLVED' | 'ENTERED_IN_ERROR';
export type AlertCategory = 'CLINICAL' | 'ADMINISTRATIVE' | 'SAFETY';
export type ConsentType = 'DATA_PROCESSING' | 'CROSS_BORDER_STORAGE';
export type ConsentGivenBy = 'PATIENT' | 'GUARDIAN' | 'REPRESENTATIVE';

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface PatientSummary {
  id: string;
  patientNumber: string;
  firstName: string;
  lastName: string;
  sex: Sex;
  dateOfBirth: string;
  ageYears: number;
  phone: string | null;
  district: string | null;
  status: PatientStatus;
  /** When the patient was registered. */
  registeredAt?: string;
}

/** The editable fields, as the form and the API both use them. */
export interface PatientInput {
  firstName: string;
  lastName: string;
  otherNames: string | null;
  sex: Sex;
  dateOfBirth: string;
  dobEstimated: boolean;
  phone: string | null;
  alternativePhone: string | null;
  email: string | null;
  nationalId: string | null;
  district: string | null;
  address: string | null;
  nextOfKinName: string | null;
  nextOfKinRelationship: string | null;
  nextOfKinPhone: string | null;
  bloodGroup: string | null;
}

export interface Patient extends PatientInput {
  id: string;
  patientNumber: string;
  ageYears: number;
  status: PatientStatus;
  archivedAt: string | null;
  archiveReason: string | null;
  createdAt: string;
  version: number;
}

export interface DuplicateCandidate {
  id: string;
  patientNumber: string;
  firstName: string;
  lastName: string;
  dateOfBirth: string;
  district: string | null;
  maskedPhone: string | null;
  status: PatientStatus;
  reasons: ('PHONE_AND_NAME' | 'BIRTHDATE_AND_NAME')[];
}

export interface Allergy {
  id: string;
  substance: string;
  reaction: string | null;
  severity: Severity;
  status: AllergyStatus;
  notedOn: string | null;
  version: number;
}

export interface Alert {
  id: string;
  category: AlertCategory;
  message: string;
  active: boolean;
  version: number;
}

export interface ConsentStatusEntry {
  consentType: ConsentType;
  status: 'GRANTED' | 'WITHDRAWN' | 'DECLINED' | 'NOT_RECORDED';
  givenBy: ConsentGivenBy | null;
  since: string | null;
}

export interface ConsentEntry {
  id: string;
  consentType: ConsentType;
  granted: boolean;
  givenBy: ConsentGivenBy;
  note: string | null;
  recordedAt: string;
}

export interface ConsentSummary {
  current: ConsentStatusEntry[];
  history: ConsentEntry[];
}

export interface PatientQuery {
  search: string;
  status: PatientStatus;
  page: number;
  size: number;
  /** Registered on or after / on or before this day (yyyy-mm-dd). */
  registeredFrom?: string;
  registeredTo?: string;
}
