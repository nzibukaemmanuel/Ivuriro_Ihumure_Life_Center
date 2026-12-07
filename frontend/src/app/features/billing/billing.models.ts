import { Page } from '../patients/patient.models';

export type EntryType = 'CHARGE' | 'PAYMENT' | 'CHARGE_REVERSAL' | 'PAYMENT_REVERSAL' | 'REFUND';
export type PaymentMethod = 'CASH' | 'MOBILE_MONEY' | 'BANK';

export interface Entry {
  id: string;
  type: EntryType;
  amountUgx: number;
  description: string | null;
  paymentMethod: PaymentMethod | null;
  reference: string | null;
  reversesId: string | null;
  reversed: boolean;
  recordedAt: string;
  recordedBy: string | null;
  visitId: string | null;
  receiptNumber: string | null;
  creditNoteNumber: string | null;
  /** True when the system raised this charge from the price list. */
  automatic: boolean;
}

export interface CashUpTaker { id: string | null; name: string | null; cashUgx: number; mobileMoneyUgx: number; bankUgx: number; totalUgx: number; paymentCount: number }
export interface CashUpPayment { receiptNumber: string; paidAt: string; patientNumber: string; patientName: string; method: PaymentMethod; reference: string | null; amountUgx: number; receivedBy: string | null; reversed: boolean }
export interface CashUp { date: string; cashUgx: number; mobileMoneyUgx: number; bankUgx: number; totalUgx: number; paymentCount: number; reversedUgx: number; refundedUgx: number; takers: CashUpTaker[]; payments: CashUpPayment[] }

export interface StatementLine { at: string; kind: string; description: string | null; number: string | null; chargeUgx: number; creditUgx: number; balanceUgx: number }
export interface Statement { clinic: ClinicInfo; patient: PatientRef; generatedAt: string; chargedUgx: number; paidUgx: number; balanceUgx: number; lines: StatementLine[]; truncated: boolean }

export type PriceKind = 'CONSULTATION' | 'LAB' | 'MEDICINE';

export interface Price {
  id: string;
  kind: PriceKind;
  refCode: string;
  label: string;
  unitLabel: string | null;
  priceUgx: number;
  updatedAt: string;
  updatedBy: string | null;
}

export interface PriceChange { oldUgx: number; newUgx: number; changedAt: string; changedBy: string | null }

export const PRICE_KIND_LABELS: Record<PriceKind, string> = { CONSULTATION: 'Consultation', LAB: 'Lab test', MEDICINE: 'Medicine (per unit)' };

export interface CreditNote {
  clinic: ClinicInfo;
  creditNoteNumber: string;
  issuedAt: string;
  amountUgx: number;
  reason: string;
  chargeDescription: string;
  chargeRecordedAt: string;
  invoiceNumber: string | null;
  patient: PatientRef;
  issuedBy: string | null;
}

export interface Account {
  patient: { id: string; patientNumber: string; fullName: string; archived: boolean };
  chargedUgx: number;
  paidUgx: number;
  balanceUgx: number;
  entries: Entry[];
  truncated: boolean;
}

export interface Debtor {
  patientId: string;
  patientNumber: string;
  fullName: string;
  chargedUgx: number;
  paidUgx: number;
  balanceUgx: number;
  oldestChargeAt: string | null;
  lastPaymentAt: string | null;
}

export interface Debtors extends Page<Debtor> {
  totalOwedUgx: number;
}

export const METHOD_LABELS: Record<PaymentMethod, string> = {
  CASH: 'Cash',
  MOBILE_MONEY: 'Mobile money',
  BANK: 'Bank',
};

export const TYPE_LABELS: Record<EntryType, string> = {
  CHARGE: 'Charge',
  PAYMENT: 'Payment',
  CHARGE_REVERSAL: 'Charge reversed',
  PAYMENT_REVERSAL: 'Payment reversed',
  REFUND: 'Refund',
};

/** Whole Uganda shillings, grouped for reading: 1250000 becomes "UGX 1,250,000". */
export function ugx(amount: number): string {
  return `UGX ${amount.toLocaleString('en-US')}`;
}

export interface ClinicInfo {
  name: string;
  address: string;
  phone: string;
}

export interface PatientRef {
  id: string;
  patientNumber: string;
  fullName: string;
  archived: boolean;
}

/** A payment receipt as the server builds it: the same figures every time it is printed. */
export interface Receipt {
  clinic: ClinicInfo;
  receiptNumber: string;
  paidAt: string;
  amountUgx: number;
  method: PaymentMethod;
  reference: string | null;
  patient: PatientRef;
  receivedBy: string | null;
  balanceAfterUgx: number;
  voided: boolean;
}

export interface InvoiceLine {
  description: string;
  amountUgx: number;
  reversed: boolean;
  recordedAt: string;
}

export interface Invoice {
  clinic: ClinicInfo;
  invoiceNumber: string;
  issuedAt: string;
  issuedBy: string | null;
  patient: PatientRef;
  visitId: string;
  visitDate: string | null;
  lines: InvoiceLine[];
  totalUgx: number;
  issuedTotalUgx: number;
}

/** A visit a charge can be put on. */
export interface VisitOption {
  id: string;
  arrivedAt: string;
  completed: boolean;
  invoiceNumber: string | null;
}
