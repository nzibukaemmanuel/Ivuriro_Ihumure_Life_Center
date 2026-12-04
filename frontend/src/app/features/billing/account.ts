import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { Account, Entry, METHOD_LABELS, PaymentMethod, TYPE_LABELS, ugx } from './billing.models';
import { BillingService } from './billing.service';

const MAX_AMOUNT = 100_000_000;

/** One patient's account: what they owe, the full history, and (for the accountant) recording charges and payments. */
@Component({
  selector: 'app-account',
  imports: [ReactiveFormsModule, RouterLink, DatePipe, StatusPill, RowMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './account.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './billing.scss'],
})
export class AccountPage {
  private readonly billing = inject(BillingService);
  protected readonly auth = inject(AuthService);

  /** The patient id from the route. */
  readonly id = input.required<string>();

  protected readonly account = signal<Account | null>(null);
  protected readonly loading = signal(false);
  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly reversing = signal<string | null>(null);

  protected readonly canWrite = computed(() => this.auth.hasPermission('BILLING_WRITE'));
  protected readonly owes = computed(() => (this.account()?.balanceUgx ?? 0) > 0);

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
  });
  protected readonly paymentForm = new FormGroup({
    amount: new FormControl<number | null>(null, this.amountRules),
    method: new FormControl<PaymentMethod>('CASH', { nonNullable: true }),
    reference: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(60)] }),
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
    return this.canReverse(e) ? [{ label: 'Reverse entry', action: () => this.startReverse(e), danger: true, disabled: this.working() }] : [];
  }

  protected canReverse(e: Entry): boolean {
    return this.canWrite() && !e.reversed && e.type !== 'CHARGE_REVERSAL' && e.type !== 'PAYMENT_REVERSAL';
  }

  protected payInFull(): void {
    const balance = this.account()?.balanceUgx ?? 0;
    this.paymentForm.controls.amount.setValue(balance > 0 ? balance : null);
  }

  protected addCharge(): void {
    const { description, amount } = this.chargeForm.getRawValue();
    if (this.chargeForm.invalid || amount === null) {
      this.chargeForm.markAllAsTouched();
      return;
    }
    this.run(this.billing.addCharge(this.id(), description.trim(), amount), `Charge of ${ugx(amount)} added.`, () =>
      this.chargeForm.reset({ description: '', amount: null }),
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
}
