import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { Shell } from './shell';

describe('Shell', () => {
  function setup() {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const fixture = TestBed.createComponent(Shell);
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  it('renders sidebar, header, main region and footer', () => {
    const { el } = setup();
    expect(el.querySelector('app-sidebar')).toBeTruthy();
    expect(el.querySelector('app-header')).toBeTruthy();
    expect(el.querySelector('main#main')).toBeTruthy();
    expect(el.querySelector('footer')?.textContent).toContain('IHUMURE LIFE CENTER');
  });

  it('toggles the sidebar from the header menu button', () => {
    const { fixture, el } = setup();
    const aside = el.querySelector('aside.sidebar') as HTMLElement;
    const wasOpen = aside.classList.contains('open');

    (el.querySelector('button.menu') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(aside.classList.contains('open')).toBe(!wasOpen);
  });

  it('offers a skip link for keyboard users', () => {
    const { el } = setup();
    expect(el.querySelector('a.skip-link')?.getAttribute('href')).toBe('#main');
  });
});
