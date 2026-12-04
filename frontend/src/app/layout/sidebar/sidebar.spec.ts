import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { NAV_ITEMS } from '../nav-items';
import { Sidebar } from './sidebar';

describe('Sidebar', () => {
  function render(): HTMLElement {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Sidebar);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('lists every navigation item in order', () => {
    const labels = Array.from(render().querySelectorAll('nav .label')).map((e) => e.textContent?.trim());
    expect(labels).toEqual(NAV_ITEMS.map((i) => i.label));
  });

  it('shows the unread badge on Messages only', () => {
    const badges = render().querySelectorAll('nav .badge');
    expect(badges).toHaveLength(1);
    expect(badges[0].textContent?.trim()).toBe('6');
  });

  it('shows the support card', () => {
    const el = render();
    expect(el.querySelector('.support')?.textContent).toContain('24/7 Support');
    expect(el.querySelector('.support button')?.textContent).toContain('Contact Support');
  });
});
