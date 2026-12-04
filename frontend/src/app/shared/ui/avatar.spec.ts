import { TestBed } from '@angular/core/testing';
import { Avatar } from './avatar';

function render(name: string): HTMLElement {
  const fixture = TestBed.createComponent(Avatar);
  fixture.componentRef.setInput('name', name);
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('Avatar', () => {
  it('shows two initials and ignores titles like Dr.', () => {
    expect(render('Dr. Sarah Johnson').textContent?.trim()).toBe('SJ');
    expect(render('Michael').textContent?.trim()).toBe('M');
  });

  it('gives the same colour to the same name', () => {
    expect(render('Emily Davis').style.color).toBe(render('Emily Davis').style.color);
  });

  it('exposes the full name to assistive technology', () => {
    expect(render('Emily Davis').getAttribute('aria-label')).toBe('Emily Davis');
  });
});
