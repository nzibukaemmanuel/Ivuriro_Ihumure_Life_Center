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

  it('greets the clinic doctor by name', () => {
    expect(render().querySelector('h1')?.textContent).toContain('Welcome back, DR. Fidele NZAYIKORERA');
  });

  it('shows the four headline cards with no invented figures or trends', () => {
    const el = render();
    const cards = el.querySelectorAll('article.stat');
    expect(cards).toHaveLength(4);
    expect(cards[0].textContent).toContain('Patients');
    expect(cards[0].querySelector('.value')?.textContent?.trim()).toBe('0');
    expect(el.querySelector('.change')).toBeNull();
    expect(el.querySelector('app-sparkline')).toBeNull();
  });

  it('shows empty states instead of sample appointments, patients and activity', () => {
    const el = render();
    expect(el.querySelector('.timeline')?.textContent).toContain('No appointments today.');
    expect(el.querySelector('tbody')?.textContent).toContain('No patients yet.');
    expect(el.querySelector('.activity')?.textContent).toContain('No recent activity.');
    expect(el.textContent).not.toMatch(/John Smith|Emily Davis|Sarah Johnson/);
  });

  it('lists only the clinic doctor, with no invented availability', () => {
    const el = render();
    const doctors = el.querySelectorAll('.doctors li');
    expect(doctors).toHaveLength(1);
    expect(doctors[0].textContent).toContain('DR. Fidele NZAYIKORERA');
    expect(el.querySelector('.doctors .avail')).toBeNull();
  });

  it('has an accessible name for every card section', () => {
    const el = render();
    el.querySelectorAll('section.card').forEach((s) => {
      const id = s.getAttribute('aria-labelledby');
      expect(id && el.querySelector('#' + id)).toBeTruthy();
    });
  });
});
