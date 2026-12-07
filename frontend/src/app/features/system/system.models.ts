export interface SystemAlert {
  level: 'CRITICAL' | 'WARN';
  code: string;
  message: string;
}

export interface SystemStatus {
  checkedAt: string;
  schemaVersion: string;
  lastBackup: { at: string; ageHours: number; sizeBytes: number; offsite: boolean } | null;
  last24Hours: { failedSignIns: number; failedSignInsLastHour: number; accountsLocked: number; sessionReuse: number; dataExports: number };
  activeStaff: number;
  alerts: SystemAlert[];
}
