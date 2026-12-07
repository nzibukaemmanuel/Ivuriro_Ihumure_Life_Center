export interface NavItem {
  label: string;
  path: string;
  icon: string; // Material Symbols Outlined name
  badge?: number;
  /** Shown only to people holding this permission. */
  permission?: string;
}

/** Sidebar entries, in display order. Later phases attach permission checks here. */
export const NAV_ITEMS: readonly NavItem[] = [
  { label: 'Dashboard', path: '/dashboard', icon: 'dashboard' },
  { label: 'Patients', path: '/patients', icon: 'group' },
  { label: 'Appointments', path: '/appointments', icon: 'calendar_month' },
  { label: 'Doctors', path: '/doctors', icon: 'person' },
  { label: 'Clinic queue', path: '/visits', icon: 'stethoscope', permission: 'CLINICAL_READ' },
  { label: 'Reports', path: '/reports', icon: 'description', permission: 'REPORT_READ' },
  { label: 'Billing', path: '/billing', icon: 'paid', permission: 'BILLING_READ' },
  { label: 'Pharmacy', path: '/pharmacy', icon: 'sell', permission: 'PHARMACY_READ' },
  { label: 'Laboratory', path: '/laboratory', icon: 'science', permission: 'LAB_READ' },
  { label: 'Messages', path: '/messages', icon: 'chat_bubble' },
  { label: 'Staff', path: '/users', icon: 'badge', permission: 'USER_READ' },
  { label: 'Audit log', path: '/audit', icon: 'history', permission: 'AUDIT_READ' },
  { label: 'System status', path: '/system', icon: 'monitor_heart', permission: 'AUDIT_READ' },
  { label: 'Settings', path: '/settings', icon: 'settings' },
];
