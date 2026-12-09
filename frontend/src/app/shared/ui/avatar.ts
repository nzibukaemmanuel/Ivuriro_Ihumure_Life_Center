import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

const TONES = ['blue', 'green', 'violet', 'amber', 'pink', 'sky'];

/** Initials avatar. Tone is derived from the name so the same person always gets the same colour. */
@Component({
  selector: 'app-avatar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `{{ initials() }}`,
  host: {
    '[style.width.px]': 'size()',
    '[style.height.px]': 'size()',
    '[style.font-size.px]': 'size() * 0.38',
    '[style.background]': 'soft()',
    '[style.color]': 'color()',
    '[class.square]': "shape() === 'square'",
    role: 'img',
    '[attr.aria-label]': 'name()',
  },
  styles: `
    :host {
      display: inline-flex; align-items: center; justify-content: center;
      border-radius: 50%; font-weight: 600; flex: none; letter-spacing: 0.02em;
    }
    :host(.square) { border-radius: 6px; }
  `,
})
export class Avatar {
  readonly name = input.required<string>();
  readonly size = input(32);
  readonly shape = input<'circle' | 'square'>('circle');

  protected readonly initials = computed(() =>
    this.name()
      .replace(/^(Dr|Mr|Mrs|Ms)\.?\s+/i, '')
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((p) => p[0].toUpperCase())
      .join(''),
  );

  protected readonly tone = computed(() => {
    let hash = 0;
    for (const ch of this.name()) hash = (hash * 31 + ch.charCodeAt(0)) >>> 0;
    return TONES[hash % TONES.length];
  });

  protected readonly color = computed(() => `var(--tone-${this.tone()})`);
  protected readonly soft = computed(() => `var(--tone-${this.tone()}-soft)`);
}
