/**
 * Radiosync API Contract — Mobile listener (passwordless + device-bound refresh)
 *
 * Rutas canónicas: `/mobile/...`. El backend también expone `/api/mobile/...`.
 */

// --- Auth & Identity (OTP + device_id) ---

export interface RegisterRequest {
  email: string;
  device_id: string;
}

export interface VerifyOtpRequest {
  email: string;
  otp: string;
  device_id: string;
}

export interface RefreshRequest {
  refresh_token: string;
  device_id: string;
}

export interface LogoutRequest {
  device_id: string;
}

export interface LogoutResponse {
  ok: boolean;
}

/** Tras verify_otp o refresh exitoso */
export interface AuthResponse {
  access_token: string;
  refresh_token: string;
  streams: StreamListItem[];
}

export interface RegisterResponse {
  otp_expires_in: number;
  message?: string;
  echo_otp?: string;
}

export interface StreamListItem {
  id: string;
  name: string;
}

// --- Session management (métricas; no afecta JWT) ---

export type PlayerState = 'STREAMING' | 'IDLE' | 'BUFFERING';

/** id de fila `streams`. */
export interface SessionStartRequest {
  stream_id: string;
  device_id: string;
}

/** Actualiza `last_heartbeat_at` de la sesión abierta (equivalente a last_seen del diagrama). */
export interface HeartbeatRequest {
  stream_id: string;
  device_id: string;
  /** Solo clientes legacy; el backend lo ignora. */
  state?: PlayerState;
}

export type SessionStopReason = 'USER_CLOSED' | 'SERVER_FORCED';

export interface SessionStopRequest {
  stream_id: string;
  device_id: string;
  reason: SessionStopReason;
}

export interface SessionSwitchRequest {
  from_id: string;
  to_id: string;
  device_id: string;
}

export interface SessionOkResponse {
  ok: boolean;
}

export interface SessionSwitchResponse extends SessionOkResponse {
  /** Ruta relativa con id de `streams` (mismo contrato que GET HLS). */
  hls_index_url: string;
}

// --- Real-time (contrato; transporte puede ser WS/SSE según producto) ---

export type ServerEventType = 'stream_off' | 'stream_on' | 'session_invalidated';

export interface ServerEvent {
  type: ServerEventType;
  payload: {
    channel?: string;
    message?: string;
  };
}

// --- API routes ---

export const API_ROUTES = {
  AUTH: {
    REGISTER: '/mobile/auth/register',
    VERIFY_OTP: '/mobile/auth/verify_otp',
    REFRESH: '/mobile/auth/refresh',
    LOGOUT: '/mobile/auth/logout',
  },
  SESSIONS: {
    START: '/mobile/sessions/start',
    STOP: '/mobile/sessions/stop',
    HEARTBEAT: '/mobile/sessions/heartbeat',
    SWITCH: '/mobile/sessions/switch',
  },
  /** Playlist maestra HLS (Bearer). */
  STREAMS_INDEX: (streamId: string) => `/mobile/streams/${streamId}/index.m3u8`,
  /** Segmento u otro archivo bajo el stream (p. ej. `segment_12.ts`). */
  STREAMS_MEDIA: (streamId: string, filename: string) =>
    `/mobile/streams/${streamId}/${filename}`,
  /** @deprecated Usar STREAMS_INDEX. */
  STREAMS: (id: string) => `/mobile/streams/${id}/index.m3u8`,
} as const;
