import { PillTone } from '../../shared/ui/status-pill';

export type LabStatus = 'ORDERED' | 'COLLECTED' | 'RESULTED' | 'VERIFIED' | 'CANCELLED';
export type LabPriority = 'ROUTINE' | 'URGENT';
export type LabFlag = 'NORMAL' | 'LOW' | 'HIGH' | 'ABNORMAL';

export interface LabTest {
  id: string;
  code: string;
  name: string;
  specimen: string;
  unit: string | null;
  referenceRange: string | null;
  numeric: boolean;
}

export interface LabResult {
  value: string;
  flag: LabFlag;
  comment: string | null;
  resultedAt: string;
  resultedBy: string | null;
}

/** {@code version} must be sent back with every change, so two people cannot overwrite each other. */
export interface LabOrder {
  id: string;
  visitId: string;
  patient: { id: string; patientNumber: string; fullName: string };
  test: LabTest;
  priority: LabPriority;
  clinicalNote: string | null;
  status: LabStatus;
  orderedAt: string;
  orderedBy: string | null;
  collectedAt: string | null;
  collectedBy: string | null;
  result: LabResult | null;
  verifiedAt: string | null;
  verifiedBy: string | null;
  cancelReason: string | null;
  version: number;
}

export const LAB_STATUS_LABELS: Record<LabStatus, string> = {
  ORDERED: 'Waiting for specimen',
  COLLECTED: 'Specimen collected',
  RESULTED: 'Needs verification',
  VERIFIED: 'Verified',
  CANCELLED: 'Cancelled',
};

export const LAB_STATUS_TONES: Record<LabStatus, PillTone> = {
  ORDERED: 'orange', COLLECTED: 'blue', RESULTED: 'blue', VERIFIED: 'green', CANCELLED: 'gray',
};

export function flagTone(flag: LabFlag): PillTone {
  return flag === 'NORMAL' ? 'green' : 'orange';
}

export function flagLabel(flag: LabFlag): string {
  return flag === 'NORMAL' ? 'Normal' : flag === 'LOW' ? 'Low' : flag === 'HIGH' ? 'High' : 'Abnormal';
}

/** The result as one readable line, such as "9.5 g/dL". */
export function resultText(order: LabOrder): string {
  if (!order.result) return '—';
  return order.test.numeric && order.test.unit ? `${order.result.value} ${order.test.unit}` : order.result.value;
}
