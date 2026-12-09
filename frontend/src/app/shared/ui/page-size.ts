import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { PAGE_SIZES } from '../../core/paging';

/** "Rows per page" choice shown beside a table's Previous and Next buttons. */
@Component({
  selector: 'app-page-size',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <label class="page-size">
      <span>Rows per page</span>
      <select [value]="value()" (change)="chosen.emit(+$any($event.target).value)">
        @for (n of sizes; track n) { <option [value]="n" [selected]="n === value()">{{ n }}</option> }
      </select>
    </label>
  `,
  styles: `
    .page-size { display: inline-flex; align-items: center; gap: 8px; font-size: 13px; color: var(--c-text-2); }
    select { height: 32px; padding: 0 8px; border: 1px solid var(--c-border-strong); border-radius: 8px; background: var(--c-surface); color: var(--c-text); font: inherit; font-size: 13px; }
  `,
})
export class PageSizeSelect {
  readonly value = input.required<number>();
  readonly chosen = output<number>();
  protected readonly sizes = PAGE_SIZES;
}
