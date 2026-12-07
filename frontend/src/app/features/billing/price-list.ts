import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows } from '../../shared/ui/list-filter';
import { describeError } from '../patients/patient.service';
import { PRICE_KIND_LABELS, Price, PriceChange, ugx } from './billing.models';
import { BillingService } from './billing.service';

/**
 * What a consultation, each lab test and each medicine cost, in UGX. The system uses these prices to charge a visit
 * automatically; setting a price to 0 stops the automatic charge for that item. Only the Accountant can change them.
 */
@Component({
  selector: 'app-price-list',
  imports: [Loading, RouterLink, DatePipe, ListFilter],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './price-list.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './billing.scss'],
})
export class PriceList {
  private readonly billing = inject(BillingService);
  private readonly auth = inject(AuthService);

  protected readonly prices = signal<Price[]>([]);
  protected readonly filter = signal<ListFilterValue>(EMPTY_FILTER);
  protected readonly kind = signal<'ALL' | Price['kind']>('ALL');
  /** Prices typed but not yet saved, by price id. */
  protected readonly drafts = signal<Record<string, string>>({});
  /** The item whose past changes are open, and what was loaded for it. */
  protected readonly historyOf = signal<string | null>(null);
  protected readonly history = signal<PriceChange[] | null>(null);
  protected readonly savingId = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly loading = signal(true);
  protected readonly canEdit = computed(() => this.auth.hasPermission('PRICE_WRITE'));
  protected readonly ugx = ugx;
  protected readonly kinds = Object.entries(PRICE_KIND_LABELS) as [Price['kind'], string][];
  protected readonly kindLabel = (k: Price['kind']) => PRICE_KIND_LABELS[k];

  /** Only the prices nobody has set yet (still the starting default). */
  protected readonly onlyUnconfirmed = signal(false);
  /** How many prices still carry the starting default and so need the clinic's real figure. */
  protected readonly unconfirmed = computed(() => this.prices().filter((p) => !p.updatedBy).length);

  protected readonly shown = computed(() => {
    const k = this.kind();
    const open = this.onlyUnconfirmed();
    const rows = this.prices().filter((p) => (k === 'ALL' || p.kind === k) && (!open || !p.updatedBy));
    return filterRows(rows, this.filter(), (p) => `${p.label} ${p.refCode} ${PRICE_KIND_LABELS[p.kind]}`, (p) => p.updatedAt);
  });

  constructor() {
    this.billing.prices().subscribe({
      next: (rows) => {
        this.prices.set(rows);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the price list.'));
      },
    });
  }

  protected draftOf(p: Price): string {
    return this.drafts()[p.id] ?? String(p.priceUgx);
  }

  protected edit(p: Price, value: string): void {
    this.drafts.update((d) => ({ ...d, [p.id]: value }));
  }

  /** A price can be saved when it was edited, or confirmed as it stands when it is still the starting default. */
  protected changed(p: Price): boolean {
    return this.draftOf(p).trim() !== String(p.priceUgx) || !p.updatedBy;
  }

  protected saveLabel(p: Price): string {
    return this.draftOf(p).trim() === String(p.priceUgx) && !p.updatedBy ? 'Confirm' : 'Save';
  }

  protected save(p: Price): void {
    const text = this.draftOf(p).trim();
    const value = Number(text);
    if (!/^\d+$/.test(text) || !Number.isSafeInteger(value)) {
      this.error.set('Enter the price as a whole number of shillings, for example 15000.');
      return;
    }
    this.error.set(null);
    this.notice.set(null);
    this.savingId.set(p.id);
    this.billing.setPrice(p.id, value).subscribe({
      next: (saved) => {
        this.prices.update((rows) => rows.map((r) => (r.id === saved.id ? saved : r)));
        this.drafts.update(({ [p.id]: _gone, ...rest }) => rest);
        this.savingId.set(null);
        this.notice.set(`${saved.label} is now ${ugx(saved.priceUgx)}.`);
      },
      error: (e: unknown) => {
        this.savingId.set(null);
        this.error.set(describeError(e, 'Could not save this price.'));
      },
    });
  }

  protected toggleHistory(p: Price): void {
    if (this.historyOf() === p.id) {
      this.historyOf.set(null);
      return;
    }
    this.historyOf.set(p.id);
    this.history.set(null);
    this.billing.priceHistory(p.id).subscribe({
      next: (rows) => this.history.set(rows),
      error: (e: unknown) => {
        this.historyOf.set(null);
        this.error.set(describeError(e, 'Could not load the history.'));
      },
    });
  }

  protected exportRows(format: ExportFormat): void {
    void downloadTable(format, exportName('price-list'), ['Type', 'Code', 'Item', 'Unit', 'Price (UGX)', 'Last changed'],
      this.shown().map((p) => [PRICE_KIND_LABELS[p.kind], p.refCode, p.label, p.unitLabel, p.priceUgx, stamp(p.updatedAt)]));
  }
}
