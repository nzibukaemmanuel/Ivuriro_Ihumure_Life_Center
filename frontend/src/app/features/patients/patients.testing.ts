import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Patient, PatientSummary } from './patient.models';

/** Shared setup for the patient component specs: HTTP stubbed, routing empty, permissions chosen per test. */
export function configure(permissions: string[]): void {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: AuthService, useValue: { hasPermission: (p: string) => permissions.includes(p) } },
    ],
  });
}

export const SUMMARY: PatientSummary = {
  id: 'p1', patientNumber: 'IIL-000001', firstName: 'Grace', lastName: 'Akello', sex: 'FEMALE',
  dateOfBirth: '1990-05-17', ageYears: 36, phone: '+256700123456', district: 'Gulu', status: 'ACTIVE', registeredAt: '2026-12-01T08:00:00Z',
};

export const PATIENT: Patient = {
  ...SUMMARY, otherNames: 'Mary', dobEstimated: false, alternativePhone: null, email: null, nationalId: 'CM12345678ABCD',
  address: null, nextOfKinName: 'Jane Akello', nextOfKinRelationship: 'Sister', nextOfKinPhone: null, bloodGroup: 'O+',
  archivedAt: null, archiveReason: null, createdAt: '2026-12-01T08:00:00Z', version: 3,
};

export function page<T>(content: T[], pageNo = 0, totalPages = 1, total = content.length) {
  return { content, page: pageNo, size: 20, totalElements: total, totalPages };
}

/**
 * Every row action now lives in a kebab menu. Opens each row's menu in turn and returns the item with this label, leaving
 * that menu open so the test can click it; undefined when no row offers it.
 */
export function menuAction(fixture: ComponentFixture<unknown>, label: string): HTMLElement | undefined {
  const root = fixture.nativeElement as HTMLElement;
  for (const kebab of Array.from(root.querySelectorAll<HTMLElement>('button.kebab'))) {
    const wasOpen = kebab.getAttribute('aria-expanded') === 'true';
    if (!wasOpen) {
      kebab.click();
      fixture.detectChanges();
    }
    const item = Array.from(root.querySelectorAll<HTMLElement>('[role="menuitem"]')).find((i) => i.textContent?.trim() === label);
    if (item) return item;
    kebab.click();
    fixture.detectChanges();
  }
  return undefined;
}

/** The labels each row's menu offers, in row order (menus are closed again afterwards). */
export function menuLabels(fixture: ComponentFixture<unknown>): string[][] {
  const root = fixture.nativeElement as HTMLElement;
  return Array.from(root.querySelectorAll<HTMLElement>('button.kebab')).map((kebab) => {
    kebab.click();
    fixture.detectChanges();
    const labels = Array.from(root.querySelectorAll<HTMLElement>('[role="menuitem"]')).map((i) => i.textContent?.trim() ?? '');
    kebab.click();
    fixture.detectChanges();
    return labels;
  });
}
