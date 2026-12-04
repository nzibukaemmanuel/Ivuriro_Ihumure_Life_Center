import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Dashboard } from './dashboard';

describe('Dashboard', () => {
  function render(): HTMLElement {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Dashboard);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('greets the user', () => {
    expect(render().querySelector('h1')?.textContent).toContain('Welcome back, Dr. Sarah Johnson');
  });

  it('shows the four headline figures with formatted numbers', () => {
    const el = render();
    const cards = el.querySelectorAll('article.stat');
    expect(cards).toHaveLength(4);
    expect(cards[0].textContent).toContain('1,248');
    expect(cards[0].textContent).toContain('+12%');
  });

  it('lists appointments, patients, doctors and activity', () => {
    const el = render();
    expect(el.querySelectorAll('.timeline li')).toHaveLength(5);
    expect(el.querySelectorAll('tbody tr')).toHaveLength(5);
    expect(el.querySelectorAll('.doctors li')).toHaveLength(5);
    expect(el.querySelectorAll('.activity li')).toHaveLength(5);
  });

  it('colours rising figures green and falling figures red, as in the design', () => {
    const el = render();
    const changes = Array.from(el.querySelectorAll('.summary dd span'));
    expect(changes.map((c) => c.className)).toEqual(['good', 'good', 'bad', 'bad']);
  });

  it('has an accessible name for every card section', () => {
    const el = render();
    el.querySelectorAll('section.card').forEach((s) => {
      const id = s.getAttribute('aria-labelledby');
      expect(id && el.querySelector('#' + id)).toBeTruthy();
    });
  });
});
