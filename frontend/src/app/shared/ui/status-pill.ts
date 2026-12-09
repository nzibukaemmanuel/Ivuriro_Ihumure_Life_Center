import { ChangeDetectionStrategy, Component, input } from '@angular/core';

export type PillTone = 'green' | 'blue' | 'orange' | 'gray';

@Component({
  selector: 'app-status-pill',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `{{ label() }}`,
  host: { '[class]': "'pill ' + tone()" },
  styles: `
    :host {
      display: inline-block; padding: 3px 10px; border-radius: 6px; font-size: 11px;
      font-weight: 500; line-height: 1.4; white-space: nowrap;
    }
    :host(.green)  { background: var(--pill-green-bg); color: var(--pill-green-fg); }
    :host(.blue)   { background: var(--pill-blue-bg); color: var(--pill-blue-fg); }
    :host(.orange) { background: var(--pill-orange-bg); color: var(--pill-orange-fg); }
    :host(.gray)   { background: var(--pill-gray-bg); color: var(--pill-gray-fg); }
  `,
})
export class StatusPill {
  readonly label = input.required<string>();
  readonly tone = input<PillTone>('gray');
}
