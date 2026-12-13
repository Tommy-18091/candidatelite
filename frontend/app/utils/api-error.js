/**
 * Error thrown by the api service for any non-2xx response.
 * Mirrors the backend's {"error":{code,message,fields,requestId}} shape.
 */
export default class ApiError extends Error {
  constructor(status, body) {
    const error = body?.error ?? {};
    super(error.message ?? `Request failed (${status})`);
    this.name = 'ApiError';
    this.status = status;
    this.code = error.code ?? 'UNKNOWN';
    this.fields = error.fields ?? {};
    this.requestId = error.requestId;
  }
}
