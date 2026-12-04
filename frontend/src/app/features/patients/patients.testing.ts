import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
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
  dateOfBirth: '1990-05-17', ageYears: 36, phone: '+256700123456', district: 'Gulu', status: 'ACTIVE',
};

export const PATIENT: Patient = {
  ...SUMMARY, otherNames: 'Mary', dobEstimated: false, alternativePhone: null, email: null, nationalId: 'CM12345678ABCD',
  address: null, nextOfKinName: 'Jane Akello', nextOfKinRelationship: 'Sister', nextOfKinPhone: null, bloodGroup: 'O+',
  archivedAt: null, archiveReason: null, createdAt: '2026-12-01T08:00:00Z', version: 3,
};

export function page<T>(content: T[], pageNo = 0, totalPages = 1, total = content.length) {
  return { content, page: pageNo, size: 20, totalElements: total, totalPages };
}
