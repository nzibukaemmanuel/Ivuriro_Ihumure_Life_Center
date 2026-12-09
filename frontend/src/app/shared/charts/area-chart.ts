import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { scalePoints, smoothPath } from './chart-path';

const W = 400;
const H = 190;
const PLOT = { left: 34, top: 8, width: 350, height: 150 };

/** Single-series smooth area chart with a labelled y axis and category x axis. */
@Component({
  selector: 'app-area-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg [attr.viewBox]="'0 0 ' + w + ' ' + h" role="img" [attr.aria-label]="label()">
      <defs>
        <linearGradient id="area-fill" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" class="fill-stop" stop-opacity="0.22" />
          <stop offset="1" class="fill-stop" stop-opacity="0.02" />
        </linearGradient>
      </defs>
      @for (t of ticks(); track t.value) {
        <line [attr.x1]="plot.left" [attr.x2]="plot.left + plot.width" [attr.y1]="t.y" [attr.y2]="t.y"
              class="grid" stroke-dasharray="3 3" />
        <text [attr.x]="plot.left - 8" [attr.y]="t.y + 3" text-anchor="end" class="tick">{{ t.value }}</text>
      }
      <path [attr.d]="areaPath()" fill="url(#area-fill)" />
      <path [attr.d]="linePath()" fill="none" class="line" stroke-width="2" stroke-linecap="round" />
      @for (p of xLabels(); track p.text) {
        <text [attr.x]="p.x" [attr.y]="h - 4" text-anchor="middle" class="tick">{{ p.text }}</text>
      }
    </svg>
  `,
  styles: `
    :host { display: block; }
    svg { display: block; width: 100%; height: auto; }
    .tick { font-size: 10px; fill: var(--c-text-2); font-family: inherit; }
    .grid { stroke: var(--c-border); }
    .line { stroke: var(--c-primary); }
    .fill-stop { stop-color: var(--c-primary); }
  `,
})
export class AreaChart {
  readonly labels = input.required<readonly string[]>();
  readonly values = input.required<readonly number[]>();
  readonly max = input(100);
  readonly step = input(25);
  readonly label = input('Line chart');

  protected readonly w = W;
  protected readonly h = H;
  protected readonly plot = PLOT;

  private readonly points = computed(() =>
    scalePoints(this.values(), PLOT, { min: 0, max: this.max() }),
  );

  protected readonly linePath = computed(() => smoothPath(this.points()));

  protected readonly areaPath = computed(() => {
    const pts = this.points();
    if (pts.length === 0) return '';
    const base = PLOT.top + PLOT.height;
    return `${this.linePath()} L${pts[pts.length - 1].x.toFixed(2)},${base} L${pts[0].x.toFixed(2)},${base} Z`;
  });

  protected readonly ticks = computed(() => {
    const out: { value: number; y: number }[] = [];
    for (let v = 0; v <= this.max(); v += this.step()) {
      out.push({ value: v, y: PLOT.top + PLOT.height - (v / this.max()) * PLOT.height });
    }
    return out;
  });

  protected readonly xLabels = computed(() =>
    scalePoints(this.labels().map(() => 0), PLOT, { min: 0, max: 1 }).map((p, i) => ({
      x: p.x,
      text: this.labels()[i],
    })),
  );
}
