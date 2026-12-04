/**
 * Proposed choices for a staff member's department and job title. They are suggestions for a small Ugandan
 * clinic: edit the lists here to match the clinic. The server stores whatever text it is given, so an account
 * that already holds a value not in these lists keeps it (the form adds it to the dropdown when editing).
 */
export const DEPARTMENTS: readonly string[] = [
  'Administration',
  'Child Health and Immunisation',
  'Dental',
  'Finance and Billing',
  'Laboratory',
  'Maternity and Antenatal',
  'Nursing',
  'Outpatient (OPD)',
  'Pharmacy',
  'Radiology and Imaging',
  'Records and Front Desk',
];

export const JOB_TITLES: readonly string[] = [
  'Clinic Administrator',
  'Medical Officer',
  'Clinical Officer',
  'Specialist Doctor',
  'Dentist',
  'Registered Nurse',
  'Enrolled Nurse',
  'Nurse-Midwife',
  'Pharmacist',
  'Pharmacy Technician',
  'Laboratory Technologist',
  'Laboratory Technician',
  'Radiographer',
  'Receptionist',
  'Records Officer',
  'Accounts Officer',
  'Cashier',
  'IT Support Officer',
];

/** The list with the account's current value added when it is not one of the proposed choices. */
export function withCurrent(list: readonly string[], current: string): readonly string[] {
  return current && !list.includes(current) ? [...list, current] : list;
}
