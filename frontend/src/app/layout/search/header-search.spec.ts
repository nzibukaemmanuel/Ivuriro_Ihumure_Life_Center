import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { configure } from '../../features/patients/patients.testing';
import { HeaderSearch } from './header-search';

const GRACE = { id: 'p1', patientNumber: 'IIL-000001', firstName: 'Grace', lastName: 'Akello', sex: 'FEMALE', dateOfBirth: '1990-05-17', ageYears: 36, phone: '+256700123456', district: 'Gulu', status: 'ACTIVE' };

describe('HeaderSearch', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  function setup(permissions: string[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(HeaderSearch);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const type = (text: string) => {
      const input = el.querySelector('input') as HTMLInputElement;
      input.value = text;
      input.dispatchEvent(new Event('input'));
      vi.advanceTimersByTime(300);
    };
    return { fixture, http, el, type };
  }

  it('looks up patients and shows them as links', () => {
    const { fixture, http, el, type } = setup(['PATIENT_READ']);
    type('grace');
    const req = http.expectOne((r) => r.url === '/api/v1/patients');
    expect(req.request.params.get('search')).toBe('grace');
    req.flush({ content: [GRACE], page: 0, size: 5, totalElements: 1, totalPages: 1 });
    fixture.detectChanges();
    expect(el.querySelector('.results')?.textContent).toContain('Grace Akello');
    expect(el.querySelector('.results a')?.getAttribute('href')).toBe('/patients/p1');
  });

  it('does not search for fewer than two characters', () => {
    const { http, type } = setup(['PATIENT_READ']);
    type('g');
    http.expectNone((r) => r.url === '/api/v1/patients');
  });

  it('does not search patients for someone who may not read them, but still offers screens', () => {
    const { fixture, http, el, type } = setup([]);
    type('appoint');
    http.expectNone((r) => r.url === '/api/v1/patients');
    fixture.detectChanges();
    expect(el.querySelector('.results')?.textContent).toContain('Appointments');
  });

  it('says so when nothing matches', () => {
    const { fixture, http, el, type } = setup(['PATIENT_READ']);
    type('zzzz');
    http.expectOne((r) => r.url === '/api/v1/patients').flush({ content: [], page: 0, size: 5, totalElements: 0, totalPages: 0 });
    fixture.detectChanges();
    expect(el.querySelector('.results .none')?.textContent).toContain('Nothing found');
  });

  it('Enter opens the only matching patient', () => {
    const { fixture, http, el, type } = setup(['PATIENT_READ']);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    type('grace');
    http.expectOne((r) => r.url === '/api/v1/patients').flush({ content: [GRACE], page: 0, size: 5, totalElements: 1, totalPages: 1 });
    fixture.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    expect(navigate).toHaveBeenCalledWith(['/patients', 'p1']);
  });
});
