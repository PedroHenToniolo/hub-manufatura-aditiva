// Cliente da API: JSON, cabeçalho anti-CSRF e erros padronizados.

export class ApiError extends Error {
  constructor(status, code, message, fields = {}, requestId = null) {
    super(message);
    this.status = status;
    this.code = code;
    this.fields = fields;
    this.requestId = requestId;
  }
}

export async function api(path, { method = 'GET', body, form } = {}) {
  const headers = { Accept: 'application/json' };
  if (method !== 'GET') headers['X-Requested-With'] = 'hub';
  let payload;
  if (form) {
    payload = form;
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  let res;
  try {
    res = await fetch(path, { method, headers, body: payload, credentials: 'same-origin' });
  } catch {
    throw new ApiError(0, 'NETWORK', 'Não foi possível conectar ao servidor. Verifique sua conexão e tente novamente.');
  }
  if (res.status === 204) return null;
  const data = await res.json().catch(() => null);
  if (!res.ok) {
    const e = (data && data.error) || {};
    throw new ApiError(res.status, e.code || 'HTTP_' + res.status,
      e.message || `O servidor respondeu com erro ${res.status}. Tente de novo em instantes.`, e.fields || {}, e.requestId);
  }
  return data;
}

export const get = (path) => api(path);
export const post = (path, body = {}) => api(path, { method: 'POST', body });
export const put = (path, body = {}) => api(path, { method: 'PUT', body });
export const del = (path) => api(path, { method: 'DELETE' });

export function upload(path, file, fields = {}) {
  const form = new FormData();
  Object.entries(fields).forEach(([k, v]) => { if (v) form.append(k, v); });
  form.append('file', file);
  return api(path, { method: 'POST', form });
}

/** Monta query string ignorando valores vazios. */
export function query(params) {
  const q = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== '' && v !== false) q.set(k, v); });
  const s = q.toString();
  return s ? '?' + s : '';
}
