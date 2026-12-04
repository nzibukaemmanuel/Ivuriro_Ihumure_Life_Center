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
    :host(.green)  { background: #e6f6ec; color: #15803d; }
    :host(.blue)   { background: #e8f0fe; color: #2f6fed; }
    :host(.orange) { background: #fff3e0; color: #c26a00; }
    :host(.gray)   { background: #eef0f4; color: #5b6578; }
  `,
})
export class StatusPill {
  readonly label = input.required<string>();
  readonly tone = input<PillTone>('gray');
}
