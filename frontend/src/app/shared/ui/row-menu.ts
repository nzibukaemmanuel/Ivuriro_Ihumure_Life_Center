import { ChangeDetectionStrategy, Component, ElementRef, HostListener, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

/**
 * One entry in a row's action menu. Give {@code link} to navigate or {@code action} to run something. Callers build the
 * list from what the signed-in user may do, so a person with no permitted action gets no menu at all.
 */
export interface RowMenuItem {
  label: string;
  link?: readonly unknown[];
  action?: () => void;
  danger?: boolean;
  disabled?: boolean;
}

const MENU_WIDTH = 200;
const ROW_HEIGHT = 38;

/** The kebab (three dots) button at the end of a table row, opening a small menu of that row's actions. */
@Component({
  selector: 'app-row-menu',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (items().length > 0) {
      <button type="button" class="kebab" aria-haspopup="menu" [attr.aria-expanded]="open()" [attr.aria-label]="label()"
              (click)="toggle()">
        <span class="material-symbols-outlined" aria-hidden="true">more_vert</span>
      </button>
      @if (open()) {
        <div class="menu" role="menu" [style.top.px]="top()" [style.left.px]="left()" (keydown)="onKey($event)">
          @for (item of items(); track item.label) {
            @if (item.link) {
              <a role="menuitem" tabindex="-1" [routerLink]="item.link" [class.danger]="item.danger" (click)="close()">{{ item.label }}</a>
            } @else {
              <button type="button" role="menuitem" tabindex="-1" [disabled]="item.disabled" [class.danger]="item.danger"
                      (click)="choose(item)">{{ item.label }}</button>
            }
          }
        </div>
      }
    }
  `,
  styles: `
    :host { display: inline-block; }
    .kebab {
      display: inline-grid; place-items: center; width: 32px; height: 32px; border: 1px solid transparent; border-radius: 8px;
      background: transparent; color: var(--c-text-2); cursor: pointer;
    }
    .kebab:hover, .kebab[aria-expanded='true'] { background: var(--c-hover); color: var(--c-text); }
    .kebab:focus-visible { outline: 2px solid var(--c-primary); outline-offset: 1px; }
    .kebab .material-symbols-outlined { font-size: 20px; }
    .menu {
      position: fixed; z-index: 1000; width: 200px; padding: 4px; text-align: left; background: var(--c-surface, #fff); color: var(--c-text);
      border: 1px solid var(--c-border); border-radius: 10px; box-shadow: 0 8px 24px rgb(15 23 42 / 0.14);
    }
    .menu a, .menu button {
      display: block; width: 100%; padding: 9px 12px; border: 0; border-radius: 6px; background: transparent; color: var(--c-text);
      font: inherit; font-size: 13px; text-align: left; text-decoration: none; cursor: pointer; white-space: nowrap;
    }
    .menu a:hover, .menu button:hover:not(:disabled), .menu a:focus-visible, .menu button:focus-visible { background: var(--c-primary-soft); color: var(--c-text); outline: none; }
    .menu .danger { color: var(--c-red); }
    .menu button:disabled { opacity: 0.5; cursor: not-allowed; }
  `,
})
export class RowMenu {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly items = input.required<readonly RowMenuItem[]>();
  /** What the screen reader announces for the button, for example "Actions for Grace Akello". */
  readonly label = input('Actions');

  protected readonly open = signal(false);
  protected readonly top = signal(0);
  protected readonly left = signal(0);

  protected toggle(): void {
    if (this.open()) {
      this.close(true);
      return;
    }
    const button = this.host.nativeElement.querySelector('button.kebab') as HTMLElement;
    const rect = button.getBoundingClientRect();
    const height = this.items().length * ROW_HEIGHT + 10;
    const below = rect.bottom + 4;
    this.top.set(below + height > window.innerHeight ? Math.max(8, rect.top - height - 4) : below);
    this.left.set(Math.max(8, Math.min(rect.right - MENU_WIDTH, window.innerWidth - MENU_WIDTH - 8)));
    this.open.set(true);
    setTimeout(() => this.focusItem(0));
  }

  protected choose(item: RowMenuItem): void {
    this.close(true);
    item.action?.();
  }

  protected close(returnFocus = false): void {
    if (!this.open()) return;
    this.open.set(false);
    if (returnFocus) {
      (this.host.nativeElement.querySelector('button.kebab') as HTMLElement | null)?.focus();
    }
  }

  protected onKey(event: KeyboardEvent): void {
    const entries = this.entries();
    const at = entries.indexOf(document.activeElement as HTMLElement);
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.focusItem((at + 1) % entries.length);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.focusItem((at - 1 + entries.length) % entries.length);
    } else if (event.key === 'Tab') {
      this.close();
    }
  }

  @HostListener('document:click', ['$event'])
  protected outside(event: Event): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) this.close();
  }

  @HostListener('document:keydown.escape')
  protected escape(): void {
    this.close(true);
  }

  @HostListener('window:resize')
  @HostListener('window:scroll')
  protected moved(): void {
    this.close();
  }

  private entries(): HTMLElement[] {
    return [...this.host.nativeElement.querySelectorAll<HTMLElement>('[role="menuitem"]:not(:disabled)')];
  }

  private focusItem(index: number): void {
    this.entries()[index]?.focus();
  }
}
