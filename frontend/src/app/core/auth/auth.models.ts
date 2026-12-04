export interface CurrentUser {
  id: string;
  email: string;
  fullName: string;
  mustChangePassword: boolean;
  roles: string[];
  permissions: string[];
}

export interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresAt: string;
  mustChangePassword: boolean;
}
