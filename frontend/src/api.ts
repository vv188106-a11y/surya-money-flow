const KEY = 'intrestflow.token';
export const getToken = () => { try { return sessionStorage.getItem(KEY); } catch { return null; } };
export const setToken = (t: string | null) => {
  try { t ? sessionStorage.setItem(KEY, t) : sessionStorage.removeItem(KEY); } catch { /* storage unavailable */ }
};

export class ApiError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

let onUnauthorized: () => void = () => {};
export const setUnauthorizedHandler = (fn: () => void) => { onUnauthorized = fn; };

export async function api<T>(path: string, params?: Record<string, string | number | boolean | undefined | null>, init?: RequestInit): Promise<T> {
  const qs = new URLSearchParams();
  Object.entries(params ?? {}).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== '') qs.set(k, String(v)); });
  const url = `/api${path}${qs.toString() ? `?${qs}` : ''}`;
  const token = getToken();
  const res = await fetch(url, {
    ...init,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}), ...(init?.headers ?? {}) },
  });
  if (res.status === 401) { onUnauthorized(); throw new ApiError(401, 'Your session has expired. Sign in again.'); }
  if (res.status === 403) throw new ApiError(403, 'Your role does not have access to financial analytics.');
  if (!res.ok) {
    let msg = `Request failed (${res.status})`;
    try { const j = await res.json(); if (j?.message) msg = j.message; else if (j?.error) msg = j.error; } catch { /* no body */ }
    throw new ApiError(res.status, msg);
  }
  return res.json() as Promise<T>;
}
