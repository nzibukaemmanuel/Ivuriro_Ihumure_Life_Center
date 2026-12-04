import { PillTone } from '../../shared/ui/status-pill';

export interface Drug {
  id: string;
  code: string;
  name: string;
  form: string;
  strength: string | null;
  unit: string;
  reorderLevel: number;
  /** Stock that has not expired. */
  onHand: number;
  /** Stock still on the shelf past its expiry date. */
  expired: number;
  nextExpiry: string | null;
  low: boolean;
}

export interface Batch {
  id: string;
  batchNumber: string;
  expiryDate: string;
  quantityReceived: number;
  quantityOnHand: number;
  supplier: string | null;
  receivedAt: string;
  receivedBy: string | null;
  expired: boolean;
}

export type ItemStatus = 'PENDING' | 'DISPENSED' | 'CANCELLED';
export type PrescriptionStatus = 'PENDING' | 'PARTIAL' | 'DISPENSED' | 'CANCELLED';

export interface PrescriptionItem {
  id: string;
  drug: { id: string; code: string; name: string; form: string; strength: string | null; unit: string };
  dose: string;
  frequency: string;
  durationDays: number;
  quantity: number;
  instructions: string | null;
  status: ItemStatus;
  dispensedAt: string | null;
  dispensedBy: string | null;
  batches: { batchNumber: string; expiryDate: string; quantity: number }[];
}

export interface Prescription {
  id: string;
  visitId: string;
  patient: { id: string; patientNumber: string; fullName: string };
  prescribedBy: string | null;
  createdAt: string;
  notes: string | null;
  status: PrescriptionStatus;
  cancelReason: string | null;
  items: PrescriptionItem[];
  allergyWarnings: string[];
}

export interface ItemInput {
  drugId: string;
  dose: string;
  frequency: string;
  durationDays: number;
  quantity: number;
  instructions: string | null;
}

export const RX_STATUS_LABELS: Record<PrescriptionStatus, string> = {
  PENDING: 'To dispense', PARTIAL: 'Partly dispensed', DISPENSED: 'Dispensed', CANCELLED: 'Cancelled',
};

export const ITEM_STATUS_LABELS: Record<ItemStatus, string> = {
  PENDING: 'To dispense', DISPENSED: 'Dispensed', CANCELLED: 'Cancelled',
};

export const ITEM_STATUS_TONES: Record<ItemStatus, PillTone> = { PENDING: 'orange', DISPENSED: 'green', CANCELLED: 'gray' };

export const RX_STATUS_TONES: Record<PrescriptionStatus, PillTone> = {
  PENDING: 'orange', PARTIAL: 'blue', DISPENSED: 'green', CANCELLED: 'gray',
};

/** "Paracetamol 500 mg" */
export function drugLabel(d: { name: string; strength: string | null }): string {
  return d.strength ? `${d.name} ${d.strength}` : d.name;
}

/** "1 tablet, three times a day for 5 days" */
export function directions(i: PrescriptionItem): string {
  return `${i.dose}, ${i.frequency.toLowerCase()} for ${i.durationDays} ${i.durationDays === 1 ? 'day' : 'days'}`;
}
