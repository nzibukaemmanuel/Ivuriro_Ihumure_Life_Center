import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RowMenu, RowMenuItem } from './row-menu';

@Component({
  imports: [RowMenu],
  template: `<app-row-menu [items]="items()" label="Actions for Grace" /><p id="outside">elsewhere</p>`,
})
class Host {
  readonly items = signal<RowMenuItem[]>([]);
}

describe('RowMenu', () => {
  function setup(items: RowMenuItem[]) {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.items.set(items);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const kebab = () => el.querySelector('button.kebab') as HTMLButtonElement | null;
    const menu = () => el.querySelector('[role="menu"]');
    return { fixture, el, kebab, menu };
  }

  it('renders nothing when the user may do nothing with the row', () => {
    const { kebab } = setup([]);
    expect(kebab()).toBeNull();
  });

  it('opens on click and lists links and actions', () => {
    const { fixture, el, kebab, menu } = setup([{ label: 'Open', link: ['/patients', 'p1'] }, { label: 'Remove', action: () => undefined, danger: true }]);
    expect(kebab()!.getAttribute('aria-label')).toBe('Actions for Grace');
    expect(menu()).toBeNull();
    kebab()!.click();
    fixture.detectChanges();
    expect(kebab()!.getAttribute('aria-expanded')).toBe('true');
    const items = Array.from(el.querySelectorAll('[role="menuitem"]'));
    expect(items.map((i) => i.textContent?.trim())).toEqual(['Open', 'Remove']);
    expect(items[0].getAttribute('href')).toBe('/patients/p1');
  });

  it('runs the chosen action and closes', () => {
    let ran = 0;
    const { fixture, el, menu, kebab } = setup([{ label: 'Do it', action: () => ran++ }]);
    kebab()!.click();
    fixture.detectChanges();
    (el.querySelector('[role="menuitem"]') as HTMLElement).click();
    fixture.detectChanges();
    expect(ran).toBe(1);
    expect(menu()).toBeNull();
  });

  it('does not run a disabled action', () => {
    let ran = 0;
    const { fixture, el, kebab } = setup([{ label: 'Wait', action: () => ran++, disabled: true }]);
    kebab()!.click();
    fixture.detectChanges();
    (el.querySelector('[role="menuitem"]') as HTMLElement).click();
    expect(ran).toBe(0);
  });

  it('closes on Escape and on a click elsewhere', () => {
    const { fixture, el, kebab, menu } = setup([{ label: 'A', action: () => undefined }]);
    kebab()!.click();
    fixture.detectChanges();
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    fixture.detectChanges();
    expect(menu()).toBeNull();

    kebab()!.click();
    fixture.detectChanges();
    expect(menu()).not.toBeNull();
    (el.querySelector('#outside') as HTMLElement).click();
    fixture.detectChanges();
    expect(menu()).toBeNull();
  });
});
