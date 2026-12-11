import { describe, expect, it } from "vitest";
import worker from "../src/index";
import type { Env } from "../src/types";

/**
 * Lightweight in-memory KV + D1 test double that exercises all SQL statements
 * and KV operations used by Flux Foldable Keyboard Sync Worker.
 */
class MockKV {
  store = new Map<string, string>();

  async get(key: string): Promise<string | null> {
    return this.store.get(key) ?? null;
  }

  async put(key: string, value: string): Promise<void> {
    this.store.set(key, value);
  }

  async delete(key: string): Promise<void> {
    this.store.delete(key);
  }
}

interface WorkspaceRec {
  workspace_id: string;
  auth_hash: string;
  current_revision: number;
  active_setup_id: string | null;
  encrypted: number;
  checksum: string;
  updated_at: number;
  created_at: number;
}

interface RevisionRec {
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

interface DeviceRec {
  workspace_id: string;
  device_id: string;
  device_name: string;
  platform: string;
  last_seen_at: number;
  last_revision: number;
}

class MockD1 {
  workspaces = new Map<string, WorkspaceRec>();
  revisions: RevisionRec[] = [];
  devices = new Map<string, DeviceRec>();

  prepare(query: string) {
    const normalized = query.replace(/\s+/g, " ").trim();
    const db = this;

    const execute = (params: unknown[]) => ({
      async first<T>(): Promise<T | null> {
        if (normalized.startsWith("SELECT workspace_id, auth_hash")) {
          return (db.workspaces.get(String(params[0])) ?? null) as T | null;
        }
        if (normalized.startsWith("SELECT COUNT(*) AS cnt FROM devices")) {
          const ws = String(params[0]);
          const cnt = [...db.devices.values()].filter((d) => d.workspace_id === ws).length;
          return { cnt } as T;
        }
        throw new Error(`Unhandled first() SQL: ${normalized}`);
      },
      async all<T>(): Promise<{ results: T[] }> {
        if (normalized.startsWith("SELECT revision FROM revisions WHERE workspace_id = ? AND revision <=")) {
          const ws = String(params[0]);
          const maxRev = Number(params[1]);
          const results = db.revisions
            .filter((r) => r.workspace_id === ws && r.revision <= maxRev)
            .map((r) => ({ revision: r.revision })) as T[];
          return { results };
        }
        if (normalized.startsWith("SELECT revision FROM revisions WHERE workspace_id = ?")) {
          const ws = String(params[0]);
          const results = db.revisions
            .filter((r) => r.workspace_id === ws)
            .map((r) => ({ revision: r.revision })) as T[];
          return { results };
        }
        if (normalized.startsWith("SELECT revision, checksum, device_id")) {
          const ws = String(params[0]);
          const limit = Number(params[1]);
          const results = db.revisions
            .filter((r) => r.workspace_id === ws)
            .sort((a, b) => b.revision - a.revision)
            .slice(0, limit) as T[];
          return { results };
        }
        if (normalized.startsWith("SELECT device_id, device_name, platform")) {
          const ws = String(params[0]);
          const results = [...db.devices.values()]
            .filter((d) => d.workspace_id === ws)
            .sort((a, b) => b.last_seen_at - a.last_seen_at) as T[];
          return { results };
        }
        throw new Error(`Unhandled all() SQL: ${normalized}`);
      },
      async run(): Promise<{ success: boolean }> {
        if (normalized.startsWith("INSERT INTO workspaces")) {
          const rec: WorkspaceRec = {
            workspace_id: String(params[0]),
            auth_hash: String(params[1]),
            current_revision: Number(params[2]),
            active_setup_id: params[3] as string | null,
            encrypted: Number(params[4]),
            checksum: String(params[5]),
            updated_at: Number(params[6]),
            created_at: Number(params[7]),
          };
          db.workspaces.set(rec.workspace_id, rec);
          return { success: true };
        }
        if (normalized.startsWith("UPDATE workspaces")) {
          const ws = db.workspaces.get(String(params[5]));
          if (ws) {
            ws.current_revision = Number(params[0]);
            ws.active_setup_id = params[1] as string | null;
            ws.encrypted = Number(params[2]);
            ws.checksum = String(params[3]);
            ws.updated_at = Number(params[4]);
          }
          return { success: true };
        }
        if (normalized.startsWith("INSERT INTO revisions")) {
          db.revisions.push({
            workspace_id: String(params[0]),
            revision: Number(params[1]),
            checksum: String(params[2]),
            device_id: String(params[3]),
            device_name: String(params[4]),
            summary: String(params[5]),
            encrypted: Number(params[6]),
            size_bytes: Number(params[7]),
            created_at: Number(params[8]),
          });
          return { success: true };
        }
        if (normalized.startsWith("INSERT INTO devices")) {
          const key = `${params[0]}:${params[1]}`;
          db.devices.set(key, {
            workspace_id: String(params[0]),
            device_id: String(params[1]),
            device_name: String(params[2]),
            platform: String(params[3]),
            last_seen_at: Number(params[4]),
            last_revision: Number(params[5]),
          });
          return { success: true };
        }
        if (normalized.startsWith("DELETE FROM revisions WHERE workspace_id = ? AND revision <=")) {
          const ws = String(params[0]);
          const maxRev = Number(params[1]);
          db.revisions = db.revisions.filter((r) => !(r.workspace_id === ws && r.revision <= maxRev));
          return { success: true };
        }
        if (normalized.startsWith("DELETE FROM revisions WHERE workspace_id = ?")) {
          const ws = String(params[0]);
          db.revisions = db.revisions.filter((r) => r.workspace_id !== ws);
          return { success: true };
        }
        if (normalized.startsWith("DELETE FROM devices WHERE workspace_id = ?")) {
          const ws = String(params[0]);
          for (const [k, d] of db.devices.entries()) {
            if (d.workspace_id === ws) db.devices.delete(k);
          }
          return { success: true };
        }
        if (normalized.startsWith("DELETE FROM workspaces WHERE workspace_id = ?")) {
          db.workspaces.delete(String(params[0]));
          return { success: true };
        }
        throw new Error(`Unhandled run() SQL: ${normalized}`);
      },
    });

    return {
      bind(...params: unknown[]) {
        return execute(params);
      },
    };
  }
}

function createEnv(overrides: Partial<Env> = {}): { env: Env; kv: MockKV; db: MockD1 } {
  const kv = new MockKV();
  const db = new MockD1();
  const env: Env = {
    FLUX_DB: db as unknown as D1Database,
    FLUX_KV: kv as unknown as KVNamespace,
    MAX_PAYLOAD_BYTES: "2097152",
    MAX_REVISIONS_PER_WORKSPACE: "3",
    SERVICE_VERSION: "1.0.0-test",
    ...overrides,
  };
  return { env, kv, db };
}

const WS_ID = "a1b2c3d4e5f60718293a4b5c6d7e8f90";
const TOKEN_GOOD = "flux-super-secret-derived-token-1234567890";
const TOKEN_BAD = "flux-wrong-derived-token-99999999999999999";

function authHeaders(
  token = TOKEN_GOOD,
  deviceId = "zfold6-main",
  deviceName = "Galaxy Z Fold6",
): Record<string, string> {
  return {
    "Content-Type": "application/json",
    "X-Flux-Workspace-Id": WS_ID,
    Authorization: `Bearer ${token}`,
    "X-Flux-Device-Id": deviceId,
    "X-Flux-Device-Name": deviceName,
  };
}

describe("Flux Foldable Keyboard Cloudflare Worker Sync API", () => {
  it("serves /health", async () => {
    const { env } = createEnv();
    const res = await worker.fetch(new Request("https://sync.example.workers.dev/health"), env);
    expect(res.status).toBe(200);
    const body = (await res.json()) as Record<string, unknown>;
    expect(body.status).toBe("ok");
    expect(body.service).toBe("flux-foldable-keyboard-sync");
  });

  it("creates workspace on first PUT, reads status/bundle, and supports ETag 304", async () => {
    const { env } = createEnv();

    // Initial status before any upload
    const status0 = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/status", {
        headers: authHeaders(),
      }),
      env,
    );
    expect(status0.status).toBe(200);
    expect((await status0.json()) as Record<string, unknown>).toMatchObject({
      exists: false,
      revision: 0,
    });

    // First PUT
    const put1 = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        method: "PUT",
        headers: authHeaders(),
        body: JSON.stringify({
          baseRevision: 0,
          encrypted: false,
          activeSetupId: "setup-radial-default",
          summary: "Initial radial setup",
          bundle: { setups: [{ id: "setup-radial-default", name: "Radial Pro" }] },
        }),
      }),
      env,
    );
    expect(put1.status).toBe(200);
    const put1Json = (await put1.json()) as { revision: number; etag: string };
    expect(put1Json.revision).toBe(1);

    // GET bundle
    const get1 = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        headers: authHeaders(),
      }),
      env,
    );
    expect(get1.status).toBe(200);
    const etag = get1.headers.get("ETag")!;
    expect(etag).toBeTruthy();

    // Conditional GET with matching ETag -> 304
    const get304 = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        headers: { ...authHeaders(), "If-None-Match": etag },
      }),
      env,
    );
    expect(get304.status).toBe(304);
  });

  it("enforces Sync Key auth isolation", async () => {
    const { env } = createEnv();
    await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        method: "PUT",
        headers: authHeaders(TOKEN_GOOD),
        body: JSON.stringify({
          baseRevision: 0,
          encrypted: false,
          bundle: { setups: [] },
        }),
      }),
      env,
    );

    const badGet = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        headers: authHeaders(TOKEN_BAD),
      }),
      env,
    );
    expect(badGet.status).toBe(401);

    const badPut = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        method: "PUT",
        headers: authHeaders(TOKEN_BAD),
        body: JSON.stringify({
          baseRevision: 1,
          encrypted: false,
          bundle: { setups: [] },
        }),
      }),
      env,
    );
    expect(badPut.status).toBe(401);
  });

  it("detects revision conflicts (409) and allows force override or merge", async () => {
    const { env } = createEnv();

    // Device A writes rev 1
    await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        method: "PUT",
        headers: authHeaders(TOKEN_GOOD, "fold-a", "Pixel Fold"),
        body: JSON.stringify({
          baseRevision: 0,
          encrypted: false,
          bundle: { v: 1 },
        }),
      }),
      env,
    );

    // Device A writes rev 2
    await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        method: "PUT",
        headers: authHeaders(TOKEN_GOOD, "fold-a", "Pixel Fold"),
        body: JSON.stringify({
          baseRevision: 1,
          encrypted: false,
          bundle: { v: 2 },
        }),
      }),
      env,
    );

    // Stale Device B tries to write with baseRevision = 1 -> 409 Conflict
    const conflict = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        method: "PUT",
        headers: authHeaders(TOKEN_GOOD, "tab-b", "Galaxy Tab S10"),
        body: JSON.stringify({
          baseRevision: 1,
          encrypted: false,
          bundle: { v: "stale" },
        }),
      }),
      env,
    );
    expect(conflict.status).toBe(409);
    const conflictBody = (await conflict.json()) as {
      error: string;
      serverRevision: number;
      serverSnapshot: { bundle: { v: number } };
    };
    expect(conflictBody.error).toBe("REVISION_CONFLICT");
    expect(conflictBody.serverRevision).toBe(2);
    expect(conflictBody.serverSnapshot.bundle.v).toBe(2);

    // Force push succeeds as rev 3
    const forced = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        method: "PUT",
        headers: authHeaders(TOKEN_GOOD, "tab-b", "Galaxy Tab S10"),
        body: JSON.stringify({
          baseRevision: 1,
          force: true,
          encrypted: false,
          bundle: { v: "merged" },
        }),
      }),
      env,
    );
    expect(forced.status).toBe(200);
    expect(((await forced.json()) as { revision: number }).revision).toBe(3);

    // Both devices tracked
    const devicesRes = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/devices", {
        headers: authHeaders(),
      }),
      env,
    );
    const devicesJson = (await devicesRes.json()) as { devices: unknown[] };
    expect(devicesJson.devices).toHaveLength(2);
  });

  it("tracks revision history, prunes old revisions, supports restore & workspace delete", async () => {
    const { env, kv } = createEnv({ MAX_REVISIONS_PER_WORKSPACE: "3" });

    for (let i = 1; i <= 5; i++) {
      const res = await worker.fetch(
        new Request("https://sync.example.workers.dev/v1/sync/bundle", {
          method: "PUT",
          headers: authHeaders(),
          body: JSON.stringify({
            baseRevision: i - 1,
            encrypted: false,
            summary: `Change #${i}`,
            bundle: { step: i },
          }),
        }),
        env,
      );
      expect(res.status).toBe(200);
    }

    // Only revisions 3, 4, 5 should remain (retention = 3)
    const revListRes = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/revisions", {
        headers: authHeaders(),
      }),
      env,
    );
    const revList = (await revListRes.json()) as {
      currentRevision: number;
      revisions: { revision: number }[];
    };
    expect(revList.currentRevision).toBe(5);
    expect(revList.revisions.map((r) => r.revision)).toEqual([5, 4, 3]);
    expect(await kv.get(`ws:${WS_ID}:rev:1`)).toBeNull();
    expect(await kv.get(`ws:${WS_ID}:rev:2`)).toBeNull();

    // Restore revision 3 -> creates revision 6 with step: 3
    const restoreRes = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/revisions/3/restore", {
        method: "POST",
        headers: authHeaders(),
      }),
      env,
    );
    expect(restoreRes.status).toBe(200);
    expect(((await restoreRes.json()) as { revision: number }).revision).toBe(6);

    const latestRes = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        headers: authHeaders(),
      }),
      env,
    );
    const latest = (await latestRes.json()) as { bundle: { step: number } };
    expect(latest.bundle.step).toBe(3);

    // Delete workspace removes KV and D1 records
    const delRes = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/workspace", {
        method: "DELETE",
        headers: authHeaders(),
      }),
      env,
    );
    expect(delRes.status).toBe(200);
    expect(kv.store.size).toBe(0);
  });

  it("rejects oversized payloads with 413", async () => {
    const { env } = createEnv({ MAX_PAYLOAD_BYTES: "256" });
    const res = await worker.fetch(
      new Request("https://sync.example.workers.dev/v1/sync/bundle", {
        method: "PUT",
        headers: authHeaders(),
        body: JSON.stringify({
          baseRevision: 0,
          encrypted: false,
          bundle: { blob: "x".repeat(500) },
        }),
      }),
      env,
    );
    expect(res.status).toBe(413);
  });
});
