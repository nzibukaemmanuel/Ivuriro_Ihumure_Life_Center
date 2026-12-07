export interface AuditEntry {
  id: string;
  occurredAt: string;
  actorId: string | null;
  /** The staff member's current name; null for the system and for accounts that no longer exist. */
  actorName: string | null;
  action: string;
  entityType: string | null;
  entityId: string | null;
  ipAddress: string | null;
  details: Record<string, unknown> | null;
}

export interface AuditFilterOptions {
  actions: string[];
  entityTypes: string[];
  actors: { id: string; name: string }[];
}

/** Dates are clinic-local "yyyy-MM-dd"; `to` is the last day to include. */
export interface AuditQuery {
  actorId?: string;
  action?: string;
  entityType?: string;
  from?: string;
  to?: string;
  page: number;
  size: number;
}
