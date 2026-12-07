import { Routes } from '@angular/router';
import { authGuard, guestGuard, permissionGuard, sessionGuard } from './core/auth/auth.guards';
import { Shell } from './layout/shell/shell';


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
      { path: 'appointments', title: 'Appointments', loadComponent: () => import('./features/appointments/appointments-queue').then((m) => m.AppointmentsQueue) },
      { path: 'appointments/new', title: 'Book appointment', loadComponent: () => import('./features/appointments/appointment-book').then((m) => m.AppointmentBook) },
      { path: 'appointments/walk-in', title: 'Walk-in', loadComponent: () => import('./features/appointments/walk-in').then((m) => m.WalkIn) },
      { path: 'appointments/:id/reschedule', title: 'Reschedule appointment', loadComponent: () => import('./features/appointments/appointment-book').then((m) => m.AppointmentBook) },
      { path: 'doctors', title: 'Doctors', loadComponent: () => import('./features/appointments/schedules').then((m) => m.Schedules) },
      { path: 'users', title: 'Staff accounts', canActivate: [permissionGuard('USER_READ')], loadComponent: () => import('./features/users/users-list').then((m) => m.UsersList) },
      { path: 'users/new', title: 'Add staff member', canActivate: [permissionGuard('USER_WRITE')], loadComponent: () => import('./features/users/user-form').then((m) => m.UserForm) },
      { path: 'users/:id/edit', title: 'Edit staff member', canActivate: [permissionGuard('USER_WRITE')], loadComponent: () => import('./features/users/user-form').then((m) => m.UserForm) },
      { path: 'visits', title: 'Clinic queue', canActivate: [permissionGuard('CLINICAL_READ')], loadComponent: () => import('./features/clinical/visits-queue').then((m) => m.VisitsQueue) },
      { path: 'visits/:id', title: 'Visit', canActivate: [permissionGuard('CLINICAL_READ')], loadComponent: () => import('./features/clinical/visit-page').then((m) => m.VisitPage) },
      { path: 'reports', title: 'Reports', canActivate: [permissionGuard('REPORT_READ')], loadComponent: () => import('./features/reports/reports-page').then((m) => m.ReportsPage) },
      { path: 'billing', title: 'Billing', canActivate: [permissionGuard('BILLING_READ')], loadComponent: () => import('./features/billing/debtors').then((m) => m.DebtorsPage) },
      { path: 'billing/cash-up', title: 'Cash-up', canActivate: [permissionGuard('BILLING_READ')], loadComponent: () => import('./features/billing/cash-up').then((m) => m.CashUpPage) },
      { path: 'billing/statements/:patientId', title: 'Statement', canActivate: [permissionGuard('BILLING_READ')], loadComponent: () => import('./features/billing/statement-page').then((m) => m.StatementPage) },
      { path: 'billing/prices', title: 'Price list', canActivate: [permissionGuard('PRICE_READ')], loadComponent: () => import('./features/billing/price-list').then((m) => m.PriceList) },
      { path: 'billing/credit-notes/:id', title: 'Credit note', canActivate: [permissionGuard('BILLING_READ')], loadComponent: () => import('./features/billing/credit-note-page').then((m) => m.CreditNotePage) },
      { path: 'billing/receipts/:id', title: 'Receipt', canActivate: [permissionGuard('BILLING_READ')], loadComponent: () => import('./features/billing/receipt-page').then((m) => m.ReceiptPage) },
      { path: 'billing/invoices/:visitId', title: 'Invoice', canActivate: [permissionGuard('BILLING_READ')], loadComponent: () => import('./features/billing/invoice-page').then((m) => m.InvoicePage) },
      { path: 'billing/patients/:id', title: 'Patient account', canActivate: [permissionGuard('BILLING_READ')], loadComponent: () => import('./features/billing/account').then((m) => m.AccountPage) },
      { path: 'pharmacy', title: 'Pharmacy', canActivate: [permissionGuard('PHARMACY_READ')], loadComponent: () => import('./features/pharmacy/pharmacy-worklist').then((m) => m.PharmacyWorklist) },
      { path: 'pharmacy/stock', title: 'Medicine stock', canActivate: [permissionGuard('PHARMACY_READ')], loadComponent: () => import('./features/pharmacy/stock-page').then((m) => m.StockPage) },
      { path: 'laboratory', title: 'Laboratory', canActivate: [permissionGuard('LAB_READ')], loadComponent: () => import('./features/laboratory/lab-worklist').then((m) => m.LabWorklist) },
      { path: 'messages', title: 'Messages', loadComponent: () => import('./features/messages/messages-page').then((m) => m.MessagesPage) },
      { path: 'settings', title: 'My account', loadComponent: () => import('./features/account/account-settings').then((m) => m.AccountSettings) },
      { path: 'privacy', title: 'Privacy Policy', loadComponent: () => import('./features/info/info-pages').then((m) => m.PrivacyPage) },
      { path: 'terms', title: 'Terms of Service', loadComponent: () => import('./features/info/info-pages').then((m) => m.TermsPage) },
      { path: 'help', title: 'Help', loadComponent: () => import('./features/info/info-pages').then((m) => m.HelpPage) },
      { path: '**', redirectTo: 'dashboard' },
    ],
  },
];
