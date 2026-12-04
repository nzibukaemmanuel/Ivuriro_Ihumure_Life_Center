import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

/** Stand-in page for sections whose backend phase has not shipped yet. */
@Component({
  selector: 'app-placeholder',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="empty">
      <span class="material-symbols-outlined">construction</span>
      <h1>{{ title }}</h1>
      <p>This section is planned for {{ phase }}.</p>
    </section>
  `,
  styles: `
    .empty {
      display: grid; justify-items: center; gap: 8px; padding: 72px 16px;
      border: 1px dashed var(--c-border); border-radius: 10px; background: var(--c-surface);
      color: var(--c-text-2); text-align: center;
    }
    .material-symbols-outlined { font-size: 40px; color: var(--c-primary); }
    h1 { margin: 0; font-size: 20px; color: var(--c-text); }
    p { margin: 0; font-size: 13px; }
  `,
})
export class Placeholder {
  private readonly data = inject(ActivatedRoute).snapshot.data;
  protected readonly title: string = this.data['title'] ?? 'Coming soon';
  protected readonly phase: string = this.data['phase'] ?? 'a later phase';
}
