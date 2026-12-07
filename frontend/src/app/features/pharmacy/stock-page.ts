import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows } from '../../shared/ui/list-filter';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { Batch, Drug, drugLabel } from './pharmacy.models';
import { PharmacyService } from './pharmacy.service';

/** What is in stock, batch by batch with expiry dates. Pharmacists receive stock and correct counts here. */
@Component({
  selector: 'app-stock-page',
  imports: [ReactiveFormsModule, DatePipe, RouterLink, StatusPill, RowMenu, ListFilter],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './stock-page.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './pharmacy.scss'],
})
export class StockPage {
  private readonly pharmacy = inject(PharmacyService);
  protected readonly auth = inject(AuthService);

  protected readonly drugs = signal<Drug[] | null>(null);
  protected readonly filter = signal<ListFilterValue>(EMPTY_FILTER);
  /** Only low-stock, expired or all medicines. */
  protected readonly stockView = signal<'all' | 'low' | 'expiring'>('all');
  protected readonly shown = computed(() =>
    filterRows(this.drugs() ?? [], this.filter(), (d) => `${d.name} ${d.code} ${d.form} ${d.strength ?? ''}`, (d) => d.nextExpiry)
      .filter((d) => this.stockView() === 'all' || (this.stockView() === 'low' ? d.onHand <= d.reorderLevel : d.expired > 0)));
  protected readonly open = signal<string | null>(null);
  protected readonly batches = signal<Batch[]>([]);
  protected readonly receiving = signal(false);
  protected readonly adjusting = signal<string | null>(null);
  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);

  protected readonly drug = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly batchNumber = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(40)] });
  protected readonly expiry = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly quantity = new FormControl<number | null>(null, { validators: [Validators.required, Validators.min(1), Validators.max(100000)] });
  protected readonly supplier = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(100)] });
  protected readonly delta = new FormControl<number | null>(null, { validators: [Validators.required] });
  protected readonly reason = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] });

  protected readonly label = drugLabel;
  protected readonly canStock = () => this.auth.hasPermission('PHARMACY_STOCK');

  constructor() {
    this.load();
  }

  protected load(): void {
    this.pharmacy.drugs().subscribe({
      next: (list) => this.drugs.set(list),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the stock.')),
    });
  }

  protected toggle(d: Drug): void {
    if (this.open() === d.id) {
      this.open.set(null);
      return;
    }
    this.open.set(d.id);
    this.adjusting.set(null);
    this.loadBatches(d.id);
  }

  private loadBatches(drugId: string): void {
    this.pharmacy.batches(drugId).subscribe({
      next: (list) => this.batches.set(list),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the batches.')),
    });
  }

  protected drugMenu(d: Drug): RowMenuItem[] {
    const items: RowMenuItem[] = [{ label: this.open() === d.id ? 'Hide batches' : 'Show batches', action: () => this.toggle(d) }];
    if (this.canStock()) {
      items.push({ label: 'Receive stock', action: () => this.startReceive(d) });
    }
    return items;
  }

  protected batchMenu(b: Batch): RowMenuItem[] {
    return this.canStock() ? [{ label: 'Adjust quantity', action: () => this.startAdjust(b), disabled: this.working() }] : [];
  }

  protected startReceive(d: Drug | null): void {
    this.drug.reset(d?.id ?? '');
    this.batchNumber.reset('');
    this.expiry.reset('');
    this.quantity.reset(null);
    this.supplier.reset('');
    this.receiving.set(true);
  }

  protected submitReceive(): void {
    const invalid = [this.drug, this.batchNumber, this.expiry, this.quantity, this.supplier].some((c) => c.invalid);
    if (invalid) {
      [this.drug, this.batchNumber, this.expiry, this.quantity].forEach((c) => c.markAsTouched());
      return;
    }
    this.run(this.pharmacy.receive(this.drug.value, this.batchNumber.value.trim(), this.expiry.value, this.quantity.value!,
      this.supplier.value.trim() || null), 'Stock received.', () => {
      this.receiving.set(false);
      if (this.open()) this.loadBatches(this.open()!);
    });
  }

  protected startAdjust(b: Batch): void {
    this.delta.reset(null);
    this.reason.reset('');
    this.adjusting.set(b.id);
  }

  protected submitAdjust(b: Batch): void {
    if (this.delta.invalid || this.delta.value === 0 || this.reason.invalid) {
      this.delta.markAsTouched();
      this.reason.markAsTouched();
      return;
    }
    this.run(this.pharmacy.adjust(b.id, this.delta.value!, this.reason.value.trim()), `Batch ${b.batchNumber} adjusted.`, () => {
      this.adjusting.set(null);
      if (this.open()) this.loadBatches(this.open()!);
    });
  }

  private run(call: Observable<Batch>, success: string, after: () => void): void {
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    call.subscribe({
      next: () => {
        this.working.set(false);
        this.notice.set(success);
        after();
        this.load();
      },
      error: (e: unknown) => {
        this.working.set(false);
        this.error.set(describeError(e, 'That did not work.'));
      },
    });
  }
  /** Saves the rows now on screen (after any search, view or dates) as a spreadsheet. */
  protected exportRows(format: ExportFormat): void {
    void downloadTable(format, exportName('stock'), ['Code', 'Medicine', 'Form', 'Strength', 'On hand', 'Expired', 'Reorder level', 'Next expiry'],
      this.shown().map((d) => [d.code, d.name, d.form, d.strength, d.onHand, d.expired, d.reorderLevel, d.nextExpiry]));
  }
}
