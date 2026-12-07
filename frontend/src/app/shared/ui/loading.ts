import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** A spinner with a short sentence, shown where data is on its way: "Loading appointments…". */
@Component({
  selector: 'app-loading',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="loading" role="status">
      <span class="spinner" aria-hidden="true"></span>
      <span>{{ label() }}</span>
    </div>
  `,
  styles: `
    .loading { display: flex; align-items: center; justify-content: center; gap: 12px; padding: 32px 16px; color: var(--c-text-2); font-size: 14px; }
    .spinner { width: 20px; height: 20px; border-radius: 50%; border: 3px solid var(--c-border); border-top-color: var(--c-primary); animation: spin 0.8s linear infinite; }
    @keyframes spin { to { transform: rotate(360deg); } }
    @media (prefers-reduced-motion: reduce) { .spinner { animation-duration: 2.4s; } }
  `,
})
export class Loading {
  readonly label = input('Loading…');
}
