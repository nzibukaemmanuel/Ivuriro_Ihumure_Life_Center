import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { scalePoints, smoothPath } from './chart-path';

/** Tiny trend line used inside stat cards. Decorative: the figure beside it carries the meaning. */
@Component({
  selector: 'app-sparkline',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg viewBox="0 0 200 40" preserveAspectRatio="none" aria-hidden="true" focusable="false">
      <path [attr.d]="path()" fill="none" [attr.stroke]="color()" stroke-width="2"
            stroke-linecap="round" vector-effect="non-scaling-stroke" />
    </svg>
  `,
  styles: `
    :host { display: block; }
    svg { display: block; width: 100%; height: 36px; }
  `,
})
export class Sparkline {
  readonly values = input.required<readonly number[]>();
  readonly color = input('var(--c-primary)');

  protected readonly path = computed(() => {
    const v = this.values();
    return smoothPath(
      scalePoints(v, { left: 2, top: 4, width: 196, height: 32 }, { min: Math.min(...v), max: Math.max(...v) }),
    );
  });
}
