import { sha256Hex, timingSafeEqualHex } from "./auth";
import {
  AuthContext,
  DeviceRow,
  Env,
  HttpError,
  PutBundleRequest,
  RevisionRow,
  StoredKvSnapshot,
  WorkspaceRow,
} from "./types";

const DEFAULT_MAX_PAYLOAD_BYTES = 2 * 1024 * 1024; // 2 MiB
const DEFAULT_MAX_REVISIONS = 25;

function latestKey(workspaceId: string): string {
  return `ws:${workspaceId}:latest`;
}

function revisionKey(workspaceId: string, revision: number): string {
  return `ws:${workspaceId}:rev:${revision}`;
}

function maxPayloadBytes(env: Env): number {
  const parsed = Number(env.MAX_PAYLOAD_BYTES ?? DEFAULT_MAX_PAYLOAD_BYTES);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : DEFAULT_MAX_PAYLOAD_BYTES;
}

function maxRevisions(env: Env): number {
  const parsed = Number(env.MAX_REVISIONS_PER_WORKSPACE ?? DEFAULT_MAX_REVISIONS);
  return Number.isFinite(parsed) && parsed >= 1 ? Math.min(parsed, 100) : DEFAULT_MAX_REVISIONS;
}

async function getWorkspace(env: Env, workspaceId: string): Promise<WorkspaceRow | null> {
  return env.FLUX_DB.prepare(
    `SELECT workspace_id, auth_hash, current_revision, active_setup_id, encrypted, checksum, updated_at, created_at
     FROM workspaces WHERE workspace_id = ?`,
  )
    .bind(workspaceId)
    .first<WorkspaceRow>();
}

function assertAuthorized(workspace: WorkspaceRow, auth: AuthContext): void {
  if (!timingSafeEqualHex(workspace.auth_hash, auth.authHash)) {
    throw new HttpError(401, "UNAUTHORIZED", "Invalid Sync Key for this workspace.");
  }
}

async function touchDevice(env: Env, auth: AuthContext, revision: number, now: number): Promise<void> {
  await env.FLUX_DB.prepare(
    `INSERT INTO devices (workspace_id, device_id, device_name, platform, last_seen_at, last_revision)
     VALUES (?, ?, ?, ?, ?, ?)
     ON CONFLICT(workspace_id, device_id) DO UPDATE SET
       device_name = excluded.device_name,
       platform = excluded.platform,
       last_seen_at = excluded.last_seen_at,
       last_revision = excluded.last_revision`,
  )
    .bind(auth.workspaceId, auth.deviceId, auth.deviceName, auth.platform, now, revision)
    .run();
}

export async function getSyncStatus(env: Env, auth: AuthContext) {
  const workspace = await getWorkspace(env, auth.workspaceId);
  if (!workspace) {
    return {
      exists: false,
      workspaceId: auth.workspaceId,
      revision: 0,
      checksum: "",
      activeSetupId: null,
      encrypted: false,
      updatedAt: 0,
      deviceCount: 0,
    };
  }

  assertAuthorized(workspace, auth);

  const countRow = await env.FLUX_DB.prepare(
    `SELECT COUNT(*) AS cnt FROM devices WHERE workspace_id = ?`,
  )
    .bind(auth.workspaceId)
    .first<{ cnt: number }>();

  return {
    exists: true,
    workspaceId: workspace.workspace_id,
    revision: workspace.current_revision,
    checksum: workspace.checksum,
    activeSetupId: workspace.active_setup_id,
    encrypted: workspace.encrypted === 1,
    updatedAt: workspace.updated_at,
    deviceCount: Number(countRow?.cnt ?? 0),
  };
}

export async function getLatestBundle(
  env: Env,
  auth: AuthContext,
  ifNoneMatch: string | null,
): Promise<{ notModified: true; etag: string } | { notModified: false; etag: string; snapshot: StoredKvSnapshot }> {
  const workspace = await getWorkspace(env, auth.workspaceId);
  if (!workspace) {
    throw new HttpError(404, "WORKSPACE_NOT_FOUND", "No synced data exists yet for this Sync Key.");
  }

  assertAuthorized(workspace, auth);

  const etag = `"rev-${workspace.current_revision}-${workspace.checksum.slice(0, 16)}"`;
  if (ifNoneMatch && ifNoneMatch.trim() === etag) {
    return { notModified: true, etag };
  }

  const raw = await env.FLUX_KV.get(latestKey(auth.workspaceId), "text");
  if (!raw) {
    throw new HttpError(500, "SNAPSHOT_MISSING", "Latest snapshot missing in KV store.");
  }

  const snapshot = JSON.parse(raw) as StoredKvSnapshot;
  await touchDevice(env, auth, workspace.current_revision, Date.now());

  return { notModified: false, etag, snapshot };
}

export async function putBundle(env: Env, auth: AuthContext, rawBody: string) {
  const limit = maxPayloadBytes(env);
  const byteLength = new TextEncoder().encode(rawBody).byteLength;
  if (byteLength > limit) {
    throw new HttpError(
      413,
      "PAYLOAD_TOO_LARGE",
      `Sync bundle exceeds maximum allowed size (${limit} bytes).`,
    );
  }

  let parsed: PutBundleRequest;
  try {
    parsed = JSON.parse(rawBody) as PutBundleRequest;
  } catch {
    throw new HttpError(400, "INVALID_JSON", "Request body must be valid JSON.");
  }

  if (parsed.bundle === undefined || parsed.bundle === null) {
    throw new HttpError(400, "MISSING_BUNDLE", "Field 'bundle' is required.");
  }

  const baseRevision = Number(parsed.baseRevision ?? 0);
  if (!Number.isInteger(baseRevision) || baseRevision < 0) {
    throw new HttpError(400, "INVALID_BASE_REVISION", "Field 'baseRevision' must be a non-negative integer.");
  }

  const force = Boolean(parsed.force);
  const encrypted = Boolean(parsed.encrypted);
  const activeSetupId = typeof parsed.activeSetupId === "string" ? parsed.activeSetupId.slice(0, 128) : null;
  const summary = typeof parsed.summary === "string" ? parsed.summary.trim().slice(0, 200) : "Profile sync";

  const canonicalBundle = JSON.stringify(parsed.bundle);
  const bundleSize = new TextEncoder().encode(canonicalBundle).byteLength;
  const checksum = await sha256Hex(canonicalBundle);
  const now = Date.now();

  const existing = await getWorkspace(env, auth.workspaceId);

  if (existing) {
    assertAuthorized(existing, auth);

    if (!force && baseRevision !== existing.current_revision) {
      const latestRaw = await env.FLUX_KV.get(latestKey(auth.workspaceId), "text");
      const serverSnapshot = latestRaw ? (JSON.parse(latestRaw) as StoredKvSnapshot) : null;
      throw new HttpError(
        409,
        "REVISION_CONFLICT",
        `Conflict: client baseRevision (${baseRevision}) does not match server revision (${existing.current_revision}).`,
        {
          serverRevision: existing.current_revision,
          serverChecksum: existing.checksum,
          serverUpdatedAt: existing.updated_at,
          serverEncrypted: existing.encrypted === 1,
          serverSnapshot,
        },
      );
    }

    // Deduplicate identical uploads when revision matches and checksum unchanged
    if (!force && existing.checksum === checksum && existing.encrypted === (encrypted ? 1 : 0)) {
      await touchDevice(env, auth, existing.current_revision, now);
      return {
        revision: existing.current_revision,
        checksum: existing.checksum,
        updatedAt: existing.updated_at,
        unchanged: true,
        etag: `"rev-${existing.current_revision}-${existing.checksum.slice(0, 16)}"`,
      };
    }
  }

  const nextRevision = (existing?.current_revision ?? 0) + 1;

  const snapshot: StoredKvSnapshot = {
    revision: nextRevision,
    checksum,
    encrypted,
    activeSetupId,
    updatedAt: now,
    deviceId: auth.deviceId,
    deviceName: auth.deviceName,
    summary,
    bundle: parsed.bundle,
  };

  const serializedSnapshot = JSON.stringify(snapshot);

  // Store immutable snapshot + edge-cached latest in KV
  await Promise.all([
    env.FLUX_KV.put(latestKey(auth.workspaceId), serializedSnapshot),
    env.FLUX_KV.put(revisionKey(auth.workspaceId, nextRevision), serializedSnapshot),
  ]);

  if (!existing) {
    await env.FLUX_DB.prepare(
      `INSERT INTO workspaces (workspace_id, auth_hash, current_revision, active_setup_id, encrypted, checksum, updated_at, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
    )
      .bind(
        auth.workspaceId,
        auth.authHash,
        nextRevision,
        activeSetupId,
        encrypted ? 1 : 0,
        checksum,
        now,
        now,
      )
      .run();
  } else {
    await env.FLUX_DB.prepare(
      `UPDATE workspaces
       SET current_revision = ?, active_setup_id = ?, encrypted = ?, checksum = ?, updated_at = ?
       WHERE workspace_id = ?`,
    )
      .bind(nextRevision, activeSetupId, encrypted ? 1 : 0, checksum, now, auth.workspaceId)
      .run();
  }

  await env.FLUX_DB.prepare(
    `INSERT INTO revisions (workspace_id, revision, checksum, device_id, device_name, summary, encrypted, size_bytes, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  )
    .bind(
      auth.workspaceId,
      nextRevision,
      checksum,
      auth.deviceId,
      auth.deviceName,
      summary,
      encrypted ? 1 : 0,
      bundleSize,
      now,
    )
    .run();

  await touchDevice(env, auth, nextRevision, now);

  // Prune old revisions beyond retention window
  const retention = maxRevisions(env);
  const pruneBefore = nextRevision - retention;
  if (pruneBefore >= 1) {
    const oldRows = await env.FLUX_DB.prepare(
      `SELECT revision FROM revisions WHERE workspace_id = ? AND revision <= ?`,
    )
      .bind(auth.workspaceId, pruneBefore)
      .all<{ revision: number }>();

    if (oldRows.results.length > 0) {
      await Promise.all(
        oldRows.results.map((row) => env.FLUX_KV.delete(revisionKey(auth.workspaceId, row.revision))),
      );
      await env.FLUX_DB.prepare(
        `DELETE FROM revisions WHERE workspace_id = ? AND revision <= ?`,
      )
        .bind(auth.workspaceId, pruneBefore)
        .run();
    }
  }

  return {
    revision: nextRevision,
    checksum,
    updatedAt: now,
    unchanged: false,
    etag: `"rev-${nextRevision}-${checksum.slice(0, 16)}"`,
  };
}

export async function listRevisions(env: Env, auth: AuthContext, limit = 25) {
  const workspace = await getWorkspace(env, auth.workspaceId);
  if (!workspace) {
    return { currentRevision: 0, revisions: [] };
  }
  assertAuthorized(workspace, auth);

  const boundedLimit = Math.max(1, Math.min(limit, 50));
  const result = await env.FLUX_DB.prepare(
    `SELECT revision, checksum, device_id, device_name, summary, encrypted, size_bytes, created_at
     FROM revisions
     WHERE workspace_id = ?
     ORDER BY revision DESC
     LIMIT ?`,
  )
    .bind(auth.workspaceId, boundedLimit)
    .all<Omit<RevisionRow, "workspace_id">>();

  return {
    currentRevision: workspace.current_revision,
    revisions: result.results.map((r) => ({
      revision: r.revision,
      checksum: r.checksum,
      deviceId: r.device_id,
      deviceName: r.device_name,
      summary: r.summary,
      encrypted: r.encrypted === 1,
      sizeBytes: r.size_bytes,
      createdAt: r.created_at,
    })),
  };
}

export async function getRevisionSnapshot(env: Env, auth: AuthContext, revision: number) {
  const workspace = await getWorkspace(env, auth.workspaceId);
  if (!workspace) {
    throw new HttpError(404, "WORKSPACE_NOT_FOUND", "Workspace not found.");
  }
  assertAuthorized(workspace, auth);

  const raw = await env.FLUX_KV.get(revisionKey(auth.workspaceId, revision), "text");
  if (!raw) {
    throw new HttpError(404, "REVISION_NOT_FOUND", `Revision ${revision} not found or pruned.`);
  }
  return JSON.parse(raw) as StoredKvSnapshot;
}

export async function restoreRevision(env: Env, auth: AuthContext, targetRevision: number) {
  const snapshot = await getRevisionSnapshot(env, auth, targetRevision);
  const workspace = await getWorkspace(env, auth.workspaceId);
  if (!workspace) {
    throw new HttpError(404, "WORKSPACE_NOT_FOUND", "Workspace not found.");
  }

  const restorePayload: PutBundleRequest = {
    baseRevision: workspace.current_revision,
    force: true,
    encrypted: snapshot.encrypted,
    activeSetupId: snapshot.activeSetupId,
    summary: `Restored revision #${targetRevision}`,
    bundle: snapshot.bundle,
  };
  return putBundle(env, auth, JSON.stringify(restorePayload));
}

export async function listDevices(env: Env, auth: AuthContext) {
  const workspace = await getWorkspace(env, auth.workspaceId);
  if (!workspace) {
    return { devices: [] };
  }
  assertAuthorized(workspace, auth);

  const result = await env.FLUX_DB.prepare(
    `SELECT device_id, device_name, platform, last_seen_at, last_revision
     FROM devices
     WHERE workspace_id = ?
     ORDER BY last_seen_at DESC`,
  )
    .bind(auth.workspaceId)
    .all<Omit<DeviceRow, "workspace_id">>();

  return {
    devices: result.results.map((d) => ({
      deviceId: d.device_id,
      deviceName: d.device_name,
      platform: d.platform,
      lastSeenAt: d.last_seen_at,
      lastRevision: d.last_revision,
    })),
  };
}

export async function deleteWorkspace(env: Env, auth: AuthContext) {
  const workspace = await getWorkspace(env, auth.workspaceId);
  if (!workspace) {
    return { deleted: false };
  }
  assertAuthorized(workspace, auth);

  const revRows = await env.FLUX_DB.prepare(
    `SELECT revision FROM revisions WHERE workspace_id = ?`,
  )
    .bind(auth.workspaceId)
    .all<{ revision: number }>();

  await Promise.all([
    env.FLUX_KV.delete(latestKey(auth.workspaceId)),
    ...revRows.results.map((r) => env.FLUX_KV.delete(revisionKey(auth.workspaceId, r.revision))),
  ]);

  await env.FLUX_DB.prepare(`DELETE FROM revisions WHERE workspace_id = ?`)
    .bind(auth.workspaceId)
    .run();
  await env.FLUX_DB.prepare(`DELETE FROM devices WHERE workspace_id = ?`)
    .bind(auth.workspaceId)
    .run();
  await env.FLUX_DB.prepare(`DELETE FROM workspaces WHERE workspace_id = ?`)
    .bind(auth.workspaceId)
    .run();

  return { deleted: true, workspaceId: auth.workspaceId };
}
