import { TestBed } from '@angular/core/testing';
import { Header } from '../../layout/header/header';
import { ThemeService } from './theme.service';

describe('ThemeService', () => {
  beforeEach(() => {
    localStorage.removeItem('ihumure.theme');
    document.documentElement.removeAttribute('data-theme');
  });

  it('starts light when nothing is saved and the computer does not ask for dark', () => {
    const service = TestBed.inject(ThemeService);
    TestBed.tick();
    expect(service.theme()).toBe('light');
    expect(document.documentElement.getAttribute('data-theme')).toBe('light');
  });

  it('switches, applies the theme to the page and remembers it', () => {
    const service = TestBed.inject(ThemeService);
    service.toggle();
    TestBed.tick();
    expect(document.documentElement.getAttribute('data-theme')).toBe('dark');
    expect(localStorage.getItem('ihumure.theme')).toBe('dark');
    service.toggle();
    TestBed.tick();
    expect(document.documentElement.getAttribute('data-theme')).toBe('light');
    expect(localStorage.getItem('ihumure.theme')).toBe('light');
  });

  it('uses what was saved on this device', () => {
    localStorage.setItem('ihumure.theme', 'dark');
    expect(TestBed.inject(ThemeService).theme()).toBe('dark');
  });

  it('ignores a saved value it does not know', () => {
    localStorage.setItem('ihumure.theme', 'purple');
    expect(TestBed.inject(ThemeService).theme()).toBe('light');
  });
});

describe('Theme button in the header', () => {
  it('labels itself for what it will do and flips the theme', () => {
    localStorage.removeItem('ihumure.theme');
    const fixture = TestBed.createComponent(Header);
    fixture.componentRef.setInput('user', { name: 'Rita', role: 'Receptionist' });
    fixture.detectChanges();
    const button = () => fixture.nativeElement.querySelector('button.theme-toggle') as HTMLButtonElement;
    expect(button().getAttribute('aria-label')).toBe('Switch to dark theme');
    expect(button().getAttribute('aria-pressed')).toBe('false');
    button().click();
    fixture.detectChanges();
    expect(button().getAttribute('aria-label')).toBe('Switch to light theme');
    expect(button().getAttribute('aria-pressed')).toBe('true');
    expect(TestBed.inject(ThemeService).theme()).toBe('dark');
  });
});
