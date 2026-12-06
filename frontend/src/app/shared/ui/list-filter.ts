import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';

/** What the person typed or picked above a list. Dates are whole days, `YYYY-MM-DD`; an empty string means "any". */
export interface ListFilterValue {
  text: string;
  from: string;
  to: string;
}

export const EMPTY_FILTER: ListFilterValue = { text: '', from: '', to: '' };

/** The clinic's calendar day for a timestamp or date, as `YYYY-MM-DD` (what a date box holds). */
export function localDay(value: string | null | undefined): string {
  if (!value) return '';
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) return value;
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return '';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/**
 * Keeps the rows that match. Every word typed must appear somewhere in the row's text (any order, any case), and
 * the row's date, when a range is chosen, must fall inside it (both ends included). A row with no date does not
 * match a chosen range.
 */
export function filterRows<T>(rows: readonly T[], f: ListFilterValue, text: (row: T) => string, date?: (row: T) => string | null | undefined): T[] {
  const words = f.text.toLowerCase().split(/\s+/).filter(Boolean);
  const ranged = !!(f.from || f.to);
  return rows.filter((row) => {
    if (words.length) {
      const hay = text(row).toLowerCase();
      if (!words.every((w) => hay.includes(w))) return false;
    }
    if (ranged && date) {
      const day = localDay(date(row));
      if (!day) return false;
      if (f.from && day < f.from) return false;
      if (f.to && day > f.to) return false;
    }
    return true;
  });
}

/** Search box, optional date range and a Clear button for a list. Extra filters (such as a status) can be placed inside it. */
@Component({
  selector: 'app-list-filter',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="bar" role="search">
      <div class="field grow">
        <label [for]="id + '-q'">Search</label>
        <input [id]="id + '-q'" type="search" [placeholder]="placeholder()" autocomplete="off" [value]="text()"
          (input)="text.set($any($event.target).value); emit()" />
      </div>
      @if (dates()) {
        <div class="field">
          <label [for]="id + '-from'">{{ dateLabel() }} from</label>
          <input [id]="id + '-from'" type="date" [value]="from()" [max]="to() || null" (change)="from.set($any($event.target).value); emit()" />
        </div>
        <div class="field">
          <label [for]="id + '-to'">to</label>
          <input [id]="id + '-to'" type="date" [value]="to()" [min]="from() || null" (change)="to.set($any($event.target).value); emit()" />
        </div>
      }
      <ng-content />
      @if (exportable()) {
        <button type="button" class="btn small export" (click)="exported.emit()">
          <span class="material-symbols-outlined" aria-hidden="true">download</span>Export CSV
        </button>
      }
      @if (active()) {
        <button type="button" class="btn small clear" (click)="clear()">Clear</button>
      }
    </div>
  `,
  styles: `
    .bar { display: flex; flex-wrap: wrap; gap: 12px; align-items: flex-end; margin-bottom: 14px; }
    .field { display: flex; flex-direction: column; gap: 4px; }
    .field.grow { flex: 1 1 240px; }
    label { font-size: 12px; font-weight: 600; color: var(--c-text-2); }
    input { padding: 9px 11px; border: 1px solid var(--c-border); border-radius: 8px; font: inherit; background: var(--c-surface); color: var(--c-text); }
    input:focus-visible { outline: 2px solid var(--c-primary); outline-offset: 1px; }
    .export { display: inline-flex; align-items: center; gap: 4px; padding: 9px 12px; border: 1px solid var(--c-primary); border-radius: 8px; background: var(--c-primary-soft); color: var(--c-primary); font: inherit; font-weight: 600; cursor: pointer; }
    .export .material-symbols-outlined { font-size: 18px; }
    .clear { padding: 9px 12px; border: 1px solid var(--c-border); border-radius: 8px; background: var(--c-surface); color: var(--c-text); cursor: pointer; font: inherit; }
    .clear:hover { background: var(--c-hover); }
  `,
})
export class ListFilter {
  private static next = 0;
  protected readonly id = `lf${ListFilter.next++}`;

  readonly placeholder = input('Search');
  readonly dates = input(false);
  readonly dateLabel = input('Date');
  /** Shows an Export button; the page decides what goes in the file (usually exactly the rows on screen). */
  readonly exportable = input(false);
  readonly exported = output<void>();
  readonly changed = output<ListFilterValue>();

  protected readonly text = signal('');
  protected readonly from = signal('');
  protected readonly to = signal('');

  protected active(): boolean {
    return !!(this.text() || this.from() || this.to());
  }

  protected emit(): void {
    this.changed.emit({ text: this.text(), from: this.from(), to: this.to() });
  }

  /** Empties the search and the dates. */
  clear(): void {
    this.text.set('');
    this.from.set('');
    this.to.set('');
    this.emit();
  }
}
