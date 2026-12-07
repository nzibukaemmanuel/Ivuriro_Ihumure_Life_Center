export type UserStatus = 'ACTIVE' | 'DISABLED';

export interface UserAccount {
  id: string;
  email: string;
  fullName: string;
  status: UserStatus;
  mustChangePassword: boolean;
  locked: boolean;
  roles: string[];
  lastLoginAt: string | null;
  createdAt: string;
  version: number;
  staffNumber: string;
  phone: string | null;
  nationalId: string | null;
  jobTitle: string | null;
  department: string | null;
  professionalLicenseNumber: string | null;
}

/** Identification beyond name and email; every field is optional. */
export interface StaffDetails {
  phone: string | null;
  nationalId: string | null;
  jobTitle: string | null;
  department: string | null;
  professionalLicenseNumber: string | null;
}

export interface Role {
  code: string;
  name: string;
  description: string;
  permissions: string[];
}

export interface UserQuery {
  search: string;
  status: UserStatus | '';
  page: number;
  size: number;
  /** Created on or after / on or before this day (yyyy-mm-dd). */
  createdFrom?: string;
  createdTo?: string;
}
