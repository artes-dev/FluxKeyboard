export interface Env {
  FLUX_DB: D1Database;
  FLUX_KV: KVNamespace;
  MAX_PAYLOAD_BYTES?: string;
  MAX_REVISIONS_PER_WORKSPACE?: string;
  SERVICE_VERSION?: string;
}

export interface AuthContext {
  workspaceId: string;
  authHash: string;
  deviceId: string;
  deviceName: string;
  platform: string;
}

export interface WorkspaceRow {
  workspace_id: string;
  auth_hash: string;
  current_revision: number;
  active_setup_id: string | null;
  encrypted: number;
  checksum: string;
  updated_at: number;
  created_at: number;
}

export interface RevisionRow {
  workspace_id: string;
  revision: number;
  checksum: string;
  device_id: string;
  device_name: string;
  summary: string;
  encrypted: number;
  size_bytes: number;
  created_at: number;
}

export interface DeviceRow {
  workspace_id: string;
  device_id: string;
  device_name: string;
  platform: string;
  last_seen_at: number;
  last_revision: number;
}

export interface PutBundleRequest {
  baseRevision: number;
  force?: boolean;
  encrypted: boolean;
  activeSetupId?: string | null;
  summary?: string;
  /**
   * Either plain JSON SyncBundle object (when encrypted=false)
   * or an encrypted envelope object { alg, iv, ciphertext } (when encrypted=true).
   */
  bundle: unknown;
}

export interface StoredKvSnapshot {
  revision: number;
  checksum: string;
  encrypted: boolean;
  activeSetupId: string | null;
  updatedAt: number;
  deviceId: string;
  deviceName: string;
  summary: string;
  bundle: unknown;
}

export class HttpError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly details?: Record<string, unknown>,
  ) {
    super(message);
    this.name = "HttpError";
  }
}
