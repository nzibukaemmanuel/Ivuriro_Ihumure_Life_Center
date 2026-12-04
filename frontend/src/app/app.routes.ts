import { Routes } from '@angular/router';
import { authGuard, guestGuard, sessionGuard } from './core/auth/auth.guards';
import { Shell } from './layout/shell/shell';

const placeholder = () => import('./features/placeholder/placeholder').then((m) => m.Placeholder);

export const routes: Routes = [
  {
    path: 'login',
    title: 'Sign in',
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/login').then((m) => m.Login),
  },
  {
    path: 'change-password',
    title: 'Change password',
    canActivate: [sessionGuard],
    loadComponent: () => import('./features/auth/change-password').then((m) => m.ChangePassword),
  },
  {
    path: '',
    component: Shell,
    canActivate: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      {
        path: 'dashboard',
        title: 'Dashboard',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
      },
      { path: 'patients', title: 'Patients', loadComponent: () => import('./features/patients/patients-list').then((m) => m.PatientsList) },
      { path: 'patients/new', title: 'Register patient', loadComponent: () => import('./features/patients/patient-form').then((m) => m.PatientForm) },
      { path: 'patients/:id', title: 'Patient', loadComponent: () => import('./features/patients/patient-detail').then((m) => m.PatientDetail) },
      { path: 'patients/:id/edit', title: 'Edit patient', loadComponent: () => import('./features/patients/patient-form').then((m) => m.PatientForm) },
      { path: 'appointments', title: 'Appointments', loadComponent: placeholder, data: { title: 'Appointments', phase: 'Phase 4' } },
      { path: 'doctors', title: 'Doctors', loadComponent: placeholder, data: { title: 'Doctors', phase: 'Phase 4' } },
      { path: 'reports', title: 'Reports', loadComponent: placeholder, data: { title: 'Reports', phase: 'Phase 10' } },
      { path: 'billing', title: 'Billing', loadComponent: placeholder, data: { title: 'Billing', phase: 'Phase 9' } },
      { path: 'pharmacy', title: 'Pharmacy', loadComponent: placeholder, data: { title: 'Pharmacy', phase: 'Phase 8' } },
      { path: 'laboratory', title: 'Laboratory', loadComponent: placeholder, data: { title: 'Laboratory', phase: 'Phase 7' } },
      { path: 'messages', title: 'Messages', loadComponent: placeholder, data: { title: 'Messages', phase: 'Phase 10' } },
      { path: 'settings', title: 'Settings', loadComponent: placeholder, data: { title: 'Settings', phase: 'Phase 2' } },
      { path: 'privacy', title: 'Privacy Policy', loadComponent: placeholder, data: { title: 'Privacy Policy', phase: 'Phase 11' } },
      { path: 'terms', title: 'Terms of Service', loadComponent: placeholder, data: { title: 'Terms of Service', phase: 'Phase 11' } },
      { path: 'help', title: 'Help', loadComponent: placeholder, data: { title: 'Help', phase: 'Phase 11' } },
      { path: '**', redirectTo: 'dashboard' },
    ],
  },
];
