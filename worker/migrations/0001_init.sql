-- Flux Foldable Keyboard Sync Database Schema (Cloudflare D1)

CREATE TABLE IF NOT EXISTS workspaces (
  workspace_id TEXT PRIMARY KEY,
  auth_hash TEXT NOT NULL,
  current_revision INTEGER NOT NULL DEFAULT 0,
  active_setup_id TEXT,
  encrypted INTEGER NOT NULL DEFAULT 0,
  checksum TEXT NOT NULL DEFAULT '',
  updated_at INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS revisions (
  workspace_id TEXT NOT NULL,
  revision INTEGER NOT NULL,
  checksum TEXT NOT NULL,
  device_id TEXT NOT NULL,
  device_name TEXT NOT NULL,
  summary TEXT NOT NULL DEFAULT '',
  encrypted INTEGER NOT NULL DEFAULT 0,
  size_bytes INTEGER NOT NULL,
  created_at INTEGER NOT NULL,
  PRIMARY KEY (workspace_id, revision),
  FOREIGN KEY (workspace_id) REFERENCES workspaces(workspace_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS devices (
  workspace_id TEXT NOT NULL,
  device_id TEXT NOT NULL,
  device_name TEXT NOT NULL,
  platform TEXT NOT NULL DEFAULT 'android',
  last_seen_at INTEGER NOT NULL,
  last_revision INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (workspace_id, device_id),
  FOREIGN KEY (workspace_id) REFERENCES workspaces(workspace_id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_revisions_workspace_created
  ON revisions (workspace_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_devices_workspace_seen
  ON devices (workspace_id, last_seen_at DESC);
