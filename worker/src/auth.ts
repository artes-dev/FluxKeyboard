import { AuthContext, HttpError } from "./types";

const WORKSPACE_ID_PATTERN = /^[a-f0-9]{16,64}$/;
const DEVICE_ID_PATTERN = /^[a-zA-Z0-9._:-]{2,64}$/;

export async function sha256Hex(input: string): Promise<string> {
  const bytes = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

/**
 * Constant-time string comparison for fixed-length hex digests.
 */
export function timingSafeEqualHex(a: string, b: string): boolean {
  if (a.length !== b.length) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export async function extractAuthContext(request: Request): Promise<AuthContext> {
  const workspaceId = (request.headers.get("X-Flux-Workspace-Id") ?? "").trim().toLowerCase();
  if (!WORKSPACE_ID_PATTERN.test(workspaceId)) {
    throw new HttpError(
      400,
      "INVALID_WORKSPACE_ID",
      "Header X-Flux-Workspace-Id must be a 16-64 character lowercase hex string.",
    );
  }

  const authHeader = request.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) {
    throw new HttpError(401, "MISSING_AUTH", "Authorization Bearer token is required.");
  }

  const token = authHeader.slice("Bearer ".length).trim();
  if (token.length < 16 || token.length > 512) {
    throw new HttpError(401, "INVALID_TOKEN", "Sync bearer token has invalid length.");
  }

  const rawDeviceId = (request.headers.get("X-Flux-Device-Id") ?? "unknown-device").trim();
  const deviceId = DEVICE_ID_PATTERN.test(rawDeviceId) ? rawDeviceId : "unknown-device";
  const deviceName = (request.headers.get("X-Flux-Device-Name") ?? "Android Device")
    .trim()
    .slice(0, 80);
  const platform = (request.headers.get("X-Flux-Platform") ?? "android")
    .trim()
    .slice(0, 32);

  const authHash = await sha256Hex(`flux-token-v1:${workspaceId}:${token}`);

  return {
    workspaceId,
    authHash,
    deviceId,
    deviceName: deviceName || "Android Device",
    platform: platform || "android",
  };
}
