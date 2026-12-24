// The answers of the services, as their Java records define them

export interface Page<T> { content: T[]; page: number; size: number; totalElements: number }

export interface CustomerSummary { customerNumber: string; fullName: string; branch: string; vip: boolean; pan: string }
export interface AccountSummary { accountNumber: string; type: string; status: string; balance: number }
export interface CustomerDetail extends CustomerSummary {
  email: string; aadhaar: string; phone: string; accounts: AccountSummary[];
}
export interface CustomerPii {
  customerNumber: string; fullName: string; email: string; aadhaar: string; pan: string; phone: string;
}
export interface Transfer {
  reference: string; fromAccount: string; toAccount: string; amount: number; status: string;
  initiatedBy: string; reviewedBy: string | null; note: string | null;
  createdAt: string; completedAt: string | null; replayed: boolean;
}

export interface Signal { rule: string; points: number; description: string; occurredAt: string }
export interface Incident {
  id: number; employee: string; status: 'OPEN' | 'RESOLVED'; severity: 'HIGH' | 'CRITICAL'; peakScore: number;
  openedAt: string; updatedAt: string; verdict: string | null; note: string | null;
  resolvedBy: string | null; resolvedAt: string | null;
}
export interface IncidentDetail { incident: Incident; employeeBlocked: boolean; signals: Signal[] }
export interface EmployeeRisk { employee: string; score: number; blocked: boolean; signals: Signal[] }
export interface BlockedUser { employee: string; blockedBy: string; reason: string; blockedAt: string }

export interface Alert {
  id: string; severity: string; reference: string; title: string; employee: string;
  details: string[]; link: string; time: string;
}

export interface AuditEntry {
  sequence: number; eventId: string; source: string; occurredAt: string; recordedAt: string;
  correlationId: string | null; clientIp: string | null; actor: string; action: string;
  resourceType: string | null; resourceId: string | null; branch: string | null; outcome: string;
  details: Record<string, unknown> | null; previousHash: string; hash: string;
}
export interface ChainReport {
  valid: boolean; entriesChecked: number; problem: string | null; brokenAtSequence: number | null;
  headSequence: number; headHash: string; verifiedAt: string;
}

export interface LogEvent {
  eventId: string; timestamp: string; actor: string; action: string; resourceId: string | null;
  branch: string | null; outcome: string;
}
export interface LogAnswer {
  question: string; interpretation: string; answer: string | null;
  filters: Record<string, unknown>;
  result: { total: number; byEmployee: Record<string, number>; byAction: Record<string, number>; events: LogEvent[] };
}

export interface Violation {
  id: number; rule: string; severity: string; employee: string; subject: string; description: string;
  foundAt: string; resolvedAt: string | null;
}
export interface CheckRun {
  id: number; startedBy: string; finishedAt: string; employeesChecked: number; newViolations: number;
  resolved: number; openViolations: number;
}

export interface AccessRequest {
  id: number; employee: string; role: string; reason: string; branches: string[];
  status: 'PENDING' | 'APPROVED' | 'REJECTED'; requestedAt: string; decidedBy: string | null;
  decisionNote: string | null; decidedAt: string | null; active: boolean;
}
export interface AccessReview {
  id: number; name: string; startedBy: string; startedAt: string; dueAt: string; items: number; undecided: number;
}
export interface ReviewItem {
  id: number; employee: string; role: string; branches: string[]; conflictsWith: string[];
  decision: 'KEEP' | 'REVOKE' | null; note: string | null; decidedBy: string | null; decidedAt: string | null;
}
