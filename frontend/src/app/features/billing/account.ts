import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows } from '../../shared/ui/list-filter';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { Account, Entry, METHOD_LABELS, PaymentMethod, TYPE_LABELS, VisitOption, ugx } from './billing.models';
import { BillingService } from './billing.service';

const MAX_AMOUNT = 100_000_000;

/** One patient's account: what they owe, the full history, and (for the accountant) recording charges and payments. */
@Component({
  selector: 'app-account',
  imports: [Loading, ListFilter, ReactiveFormsModule, RouterLink, DatePipe, StatusPill, RowMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './account.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './billing.scss'],
})
export class AccountPage {
  private readonly billing = inject(BillingService);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);

  /** The patient id from the route. */
  readonly id = input.required<string>();

  protected readonly account = signal<Account | null>(null);
  protected readonly filter = signal<ListFilterValue>(EMPTY_FILTER);
  protected readonly entryType = signal<'' | 'CHARGE' | 'PAYMENT'>('');
  protected readonly shown = computed(() =>
    filterRows(this.account()?.entries ?? [], this.filter(), (e) => `${e.description ?? ''} ${e.reference ?? ''} ${e.receiptNumber ?? ''} ${e.recordedBy ?? ''} ${e.type}`, (e) => e.recordedAt)
      .filter((e) => !this.entryType() || e.type === this.entryType()));
  protected readonly visits = signal<VisitOption[]>([]);
  protected readonly loading = signal(false);
  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly reversing = signal<string | null>(null);

  protected readonly canWrite = computed(() => this.auth.hasPermission('BILLING_WRITE'));
  /** The Accountant and the Administrator may take payments, including each instalment of a bill. */
  protected readonly canPay = computed(() => this.canWrite() || this.auth.hasPermission('PAYMENT_WRITE'));
  protected readonly paidPercent = computed(() => {
    const a = this.account();
    return a && a.chargedUgx > 0 ? Math.min(100, Math.round((a.paidUgx / a.chargedUgx) * 100)) : 0;
  });
  protected readonly paymentCount = computed(() => (this.account()?.entries ?? []).filter((e) => e.type === 'PAYMENT' && !e.reversed).length);
  protected readonly owes = computed(() => (this.account()?.balanceUgx ?? 0) > 0);
  /** What the patient has paid beyond what they owe (a cancelled charge that was already paid); it can be refunded. */
  protected readonly credit = computed(() => Math.max(0, -(this.account()?.balanceUgx ?? 0)));

  protected readonly methods: { value: PaymentMethod; label: string }[] = (Object.keys(METHOD_LABELS) as PaymentMethod[]).map(
    (value) => ({ value, label: METHOD_LABELS[value] }),
  );
  protected readonly ugx = ugx;
  protected readonly typeLabel = (t: Entry['type']) => TYPE_LABELS[t];
  protected readonly methodLabel = (m: PaymentMethod) => METHOD_LABELS[m];

  private readonly amountRules = [Validators.required, Validators.min(1), Validators.max(MAX_AMOUNT)];
  protected readonly chargeForm = new FormGroup({
    description: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    amount: new FormControl<number | null>(null, this.amountRules),
    visitId: new FormControl('', { nonNullable: true }),
  });
  protected readonly paymentForm = new FormGroup({
    amount: new FormControl<number | null>(null, this.amountRules),
    method: new FormControl<PaymentMethod>('CASH', { nonNullable: true }),
    reference: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(60)] }),
  });
  protected readonly refundForm = new FormGroup({
    amount: new FormControl<number | null>(null, this.amountRules),
    method: new FormControl<PaymentMethod>('CASH', { nonNullable: true }),
    reference: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(60)] }),
    reason: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
  });
  protected readonly reason = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] });

  constructor() {
    effect(() => {
      this.id();
      this.load();
    });
  }

  protected load(): void {
    this.loading.set(true);
    this.billing.visits(this.id()).subscribe({ next: (v) => this.visits.set(v), error: () => this.visits.set([]) });
    this.billing.account(this.id()).subscribe({
      next: (a) => {
        this.account.set(a);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load this account.'));
      },
    });
  }

  protected needsReference(): boolean {
    return this.paymentForm.controls.method.value !== 'CASH';
  }

  protected menu(e: Entry): RowMenuItem[] {
    const items: RowMenuItem[] = [];
    if (e.type === 'PAYMENT') {
      items.push({ label: 'Print receipt', action: () => void this.router.navigate(['/billing/receipts', e.id]) });
    }
    if (e.type === 'CHARGE_REVERSAL' && e.creditNoteNumber) {
      items.push({ label: 'Print credit note', action: () => void this.router.navigate(['/billing/credit-notes', e.id]) });
    }
    if (e.type === 'CHARGE' && e.visitId) {
      const invoiced = this.visits().find((v) => v.id === e.visitId)?.invoiceNumber;
      if (invoiced) {
        items.push({ label: 'View invoice', action: () => void this.router.navigate(['/billing/invoices', e.visitId]) });
      } else if (this.canWrite()) {
        items.push({ label: 'Issue invoice', action: () => this.issueInvoice(e.visitId!), disabled: this.working() });
      }
    }
    if (this.canReverse(e)) {
      items.push({ label: 'Reverse entry', action: () => this.startReverse(e), danger: true, disabled: this.working() });
    }
    return items;
  }

  protected visitLabel(v: VisitOption): string {
    const day = new Date(v.arrivedAt).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
    return v.invoiceNumber ? `${day} (invoiced ${v.invoiceNumber})` : day;
  }

  protected openVisits(): VisitOption[] {
    return this.visits().filter((v) => !v.invoiceNumber);
  }

  protected issueInvoice(visitId: string): void {
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.billing.issueInvoice(visitId).subscribe({
      next: () => {
        this.working.set(false);
        void this.router.navigate(['/billing/invoices', visitId]);
      },
      error: (e: unknown) => {
        this.working.set(false);
        this.error.set(describeError(e));
      },
    });
  }

  protected canReverse(e: Entry): boolean {
    return this.canWrite() && !e.reversed && e.type !== 'CHARGE_REVERSAL' && e.type !== 'PAYMENT_REVERSAL' && e.type !== 'REFUND';
  }

  protected payInFull(): void {
    const balance = this.account()?.balanceUgx ?? 0;
    this.paymentForm.controls.amount.setValue(balance > 0 ? balance : null);
  }

  protected addCharge(): void {
    const { description, amount, visitId } = this.chargeForm.getRawValue();
    if (this.chargeForm.invalid || amount === null) {
      this.chargeForm.markAllAsTouched();
      return;
    }
    this.run(this.billing.addCharge(this.id(), description.trim(), amount, visitId || null), `Charge of ${ugx(amount)} added.`, () =>
      this.chargeForm.reset({ description: '', amount: null, visitId: '' }),
    );
  }

  protected recordPayment(): void {
    const { amount, method, reference } = this.paymentForm.getRawValue();
    if (this.paymentForm.invalid || amount === null) {
      this.paymentForm.markAllAsTouched();
      return;
    }
    if (method !== 'CASH' && !reference.trim()) {
      this.paymentForm.controls.reference.markAsTouched();
      return;
    }
    this.run(
      this.billing.recordPayment(this.id(), amount, method, reference.trim() || null),
      `Payment of ${ugx(amount)} recorded.`,
      () => this.paymentForm.reset({ amount: null, method: 'CASH', reference: '' }),
    );
  }

  protected refundAll(): void {
    this.refundForm.controls.amount.setValue(this.credit() > 0 ? this.credit() : null);
  }

  protected recordRefund(): void {
    const { amount, method, reference, reason } = this.refundForm.getRawValue();
    if (this.refundForm.invalid || amount === null) {
      this.refundForm.markAllAsTouched();
      return;
    }
    if (method !== 'CASH' && !reference.trim()) {
      this.refundForm.controls.reference.markAsTouched();
      return;
    }
    this.run(
      this.billing.refund(this.id(), amount, method, reference.trim() || null, reason.trim()),
      `Refund of ${ugx(amount)} recorded.`,
      () => this.refundForm.reset({ amount: null, method: 'CASH', reference: '', reason: '' }),
    );
  }

  protected startReverse(e: Entry): void {
    this.reason.reset('');
    this.reversing.set(e.id);
  }

  protected confirmReverse(e: Entry): void {
    if (this.reason.invalid) {
      this.reason.markAsTouched();
      return;
    }
    this.run(this.billing.reverse(e.id, this.reason.value.trim()), `${TYPE_LABELS[e.type]} of ${ugx(e.amountUgx)} reversed.`, () =>
      this.reversing.set(null),
    );
  }

  private run(call: Observable<Entry>, success: string, done: () => void): void {
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    call.subscribe({
      next: () => {
        this.working.set(false);
        done();
        this.notice.set(success);
        this.load();
      },
      error: (e: unknown) => {
        this.working.set(false);
        this.error.set(describeError(e));
      },
    });
  }
  /** Saves the history now on screen (after any search, type or dates) as a spreadsheet. */
  protected exportRows(format: ExportFormat): void {
    const a = this.account();
    void downloadTable(format, exportName('account-' + (a?.patient.patientNumber ?? 'patient')), ['When', 'Type', 'Description', 'Method', 'Reference', 'Receipt', 'Amount (UGX)', 'Reversed', 'Recorded by'],
      this.shown().map((e) => [stamp(e.recordedAt), TYPE_LABELS[e.type], e.description, e.paymentMethod ? METHOD_LABELS[e.paymentMethod] : '', e.reference, e.receiptNumber, e.amountUgx, e.reversed ? 'Yes' : '', e.recordedBy]), 'patient-account');
  }
}
