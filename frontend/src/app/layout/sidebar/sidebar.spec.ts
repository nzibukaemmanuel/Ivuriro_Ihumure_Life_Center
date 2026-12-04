import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { MessageService } from '../../core/messages/message.service';
import { NAV_ITEMS } from '../nav-items';
import { Sidebar } from './sidebar';

describe('Sidebar', () => {
  function render(permissions: string[] = []): HTMLElement {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { hasPermission: (p: string) => permissions.includes(p) } }],
    });
    const fixture = TestBed.createComponent(Sidebar);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('lists every navigation item in order', () => {
    const labels = Array.from(render().querySelectorAll('nav .label')).map((e) => e.textContent?.trim());
    expect(labels).toEqual(NAV_ITEMS.filter((i) => !i.permission).map((i) => i.label));
  });

  it('shows Staff only to people who may read user accounts', () => {
    const labels = (permissions: string[]) => Array.from(render(permissions).querySelectorAll('nav .label')).map((e) => e.textContent?.trim());
    expect(labels([])).not.toContain('Staff');
    TestBed.resetTestingModule();
    expect(labels(['USER_READ'])).toContain('Staff');
  });

  it('shows no badge on Messages when nothing is unread', () => {
    expect(render().querySelectorAll('nav .badge')).toHaveLength(0);
  });

  it('shows the real unread message count on Messages only', () => {
    const el = render();
    TestBed.inject(MessageService).unread.set(3);
    const fixture = TestBed.createComponent(Sidebar);
    fixture.detectChanges();
    const badges = (fixture.nativeElement as HTMLElement).querySelectorAll('nav .badge');
    expect(badges).toHaveLength(1);
    expect(badges[0].textContent?.trim()).toBe('3');
    expect(el).toBeTruthy();
  });

  it('shows the support card', () => {
    const el = render();
    expect(el.querySelector('.support')?.textContent).toContain('24/7 Support');
    expect(el.querySelector('.support a.contact')?.textContent).toContain('Contact Support');
    expect(el.querySelector('.support a.contact')?.getAttribute('href')).toBe('https://wa.me/250789813848');
    expect(el.querySelector('.support')?.textContent).toContain('(+250) 789813848');
  });
});
