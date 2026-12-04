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
}
