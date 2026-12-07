import { ChangeDetectionStrategy, Component, ElementRef, HostListener, inject, input, output, signal } from '@angular/core';
import { EXPORT_FORMATS, ExportFormat } from '../export';

/** One Export button that opens a short list: Excel, PDF or CSV. */
@Component({
  selector: 'app-export-menu',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="wrap">
      <button type="button" class="btn small export" aria-haspopup="menu" [attr.aria-expanded]="open()" [disabled]="disabled()" (click)="open.set(!open())">
        <span class="material-symbols-outlined" aria-hidden="true">download</span>Export
        <span class="material-symbols-outlined caret" aria-hidden="true">expand_more</span>
      </button>
      @if (open()) {
        <ul class="menu" role="menu">
          @for (f of formats; track f.value) {
            <li role="none">
              <button type="button" role="menuitem" (click)="pick(f.value)">
                <span class="material-symbols-outlined" aria-hidden="true">{{ f.icon }}</span>{{ f.label }}
              </button>
            </li>
          }
        </ul>
      }
    </span>
  `,
  styles: `
    .wrap { position: relative; display: inline-block; }
    .export { display: inline-flex; align-items: center; gap: 4px; padding: 9px 12px; border: 1px solid var(--c-primary); border-radius: 8px; background: var(--c-primary-soft); color: var(--c-primary); font: inherit; font-weight: 600; cursor: pointer; }
    .export .material-symbols-outlined { font-size: 18px; }
    .caret { font-size: 18px; margin-left: 2px; }
    .menu { position: absolute; right: 0; top: calc(100% + 4px); z-index: 20; min-width: 170px; margin: 0; padding: 4px; list-style: none;
      background: var(--c-surface); border: 1px solid var(--c-border); border-radius: 8px; box-shadow: 0 6px 20px rgb(15 23 42 / 0.15); }
    .menu button { display: flex; align-items: center; gap: 8px; width: 100%; padding: 8px 10px; border: 0; border-radius: 6px;
      background: transparent; color: inherit; font: inherit; font-size: 13px; text-align: left; cursor: pointer; }
    .menu button:hover, .menu button:focus-visible { background: var(--c-hover); }
    .menu .material-symbols-outlined { font-size: 18px; color: var(--c-primary); }
  `,
})
export class ExportMenu {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly disabled = input(false);
  readonly chosen = output<ExportFormat>();

  protected readonly formats = EXPORT_FORMATS;
  protected readonly open = signal(false);

  protected pick(format: ExportFormat): void {
    this.open.set(false);
    this.chosen.emit(format);
  }

  @HostListener('document:click', ['$event'])
  protected away(event: Event): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) this.open.set(false);
  }

  @HostListener('document:keydown.escape')
  protected escape(): void {
    this.open.set(false);
  }
}
