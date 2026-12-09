import { ChangeDetectionStrategy, Component, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';

/** A password box with a button that shows or hides what was typed. Hidden by default. */
@Component({
  selector: 'app-password-input',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wrap">
      <input [id]="inputId()" [type]="visible() ? 'text' : 'password'" [formControl]="control()"
        [attr.autocomplete]="autocomplete()" [attr.aria-describedby]="describedBy() || null" />
      <button type="button" class="toggle" [attr.aria-label]="visible() ? 'Hide password' : 'Show password'"
        [attr.aria-pressed]="visible()" (click)="visible.set(!visible())">
        <span class="material-symbols-outlined" aria-hidden="true">{{ visible() ? 'visibility_off' : 'visibility' }}</span>
      </button>
    </div>
  `,
  styles: `
    .wrap { position: relative; display: flex; }
    input { flex: 1; min-width: 0; padding: 11px 44px 11px 12px; border: 1px solid var(--c-border-strong, #7a869c); border-radius: 10px; font: inherit;
      background: var(--c-surface, #fff); color: var(--c-text, inherit); }
    input:focus-visible { outline: 2px solid var(--c-primary-text, #1d4fd8); outline-offset: 1px; }
    .toggle { position: absolute; right: 4px; top: 50%; transform: translateY(-50%); display: grid; place-items: center; width: 36px; height: 36px;
      border: 0; border-radius: 8px; background: transparent; color: var(--c-text-2, #64748b); cursor: pointer; }
    .toggle:hover { background: var(--c-hover, #f1f5f9); }
    .toggle:focus-visible { outline: 2px solid var(--c-primary-text, #1d4fd8); outline-offset: 1px; }
    .material-symbols-outlined { font-size: 20px; }
  `,
})
export class PasswordInput {
  readonly inputId = input.required<string>();
  readonly control = input.required<FormControl<string>>();
  readonly autocomplete = input('current-password');
  readonly describedBy = input('');

  protected readonly visible = signal(false);
}
