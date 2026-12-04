/** RFC 9457 problem details as returned by both backend services. */
export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  code?: string;
  errors?: { field: string; message: string }[];
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fieldErrors: { field: string; message: string }[];

  constructor(status: number, problem: ProblemDetail | null) {
    super(problem?.detail || problem?.title || `HTTP ${status}`);
    this.name = 'ApiError';
    this.status = status;
    this.code = problem?.code || (status === 0 ? 'network-error' : `http-${status}`);
    this.fieldErrors = problem?.errors ?? [];
  }

  get isConflict(): boolean {
    return this.status === 409;
  }
}

export class NetworkError extends ApiError {
  constructor(readonly baseUrl: string) {
    super(0, { code: 'network-error', detail: `Cannot reach ${baseUrl}` });
    this.name = 'NetworkError';
  }
}

/** Maps an error to an i18n key under "errors.*", falling back to the generic message. */
export function errorKey(error: unknown): string {
  if (error instanceof ApiError) {
    return `errors.${error.code}`;
  }
  return 'errors.unknown';
}
