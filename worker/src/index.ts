import { extractAuthContext } from "./auth";
import {
  deleteWorkspace,
  getLatestBundle,
  getRevisionSnapshot,
  getSyncStatus,
  listDevices,
  listRevisions,
  putBundle,
  restoreRevision,
} from "./syncService";
import { Env, HttpError } from "./types";

const CORS_HEADERS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, PUT, POST, DELETE, OPTIONS",
  "Access-Control-Allow-Headers":
    "Content-Type, Authorization, If-None-Match, X-Flux-Workspace-Id, X-Flux-Device-Id, X-Flux-Device-Name, X-Flux-Platform",
  "Access-Control-Expose-Headers": "ETag, X-Flux-Revision",
};

function jsonResponse(
  body: unknown,
  status = 200,
  extraHeaders: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...CORS_HEADERS,
      ...extraHeaders,
    },
  });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";

    try {
      // Public health check
      if (request.method === "GET" && path === "/health") {
        return jsonResponse({
          status: "ok",
          service: "flux-foldable-keyboard-sync",
          version: env.SERVICE_VERSION ?? "1.0.0",
          storage: { d1: Boolean(env.FLUX_DB), kv: Boolean(env.FLUX_KV) },
          timestamp: Date.now(),
        });
      }

      // Authenticated sync routes
      if (path.startsWith("/v1/sync/")) {
        const auth = await extractAuthContext(request);

        if (request.method === "GET" && path === "/v1/sync/status") {
          const status = await getSyncStatus(env, auth);
          return jsonResponse(status, 200, {
            "X-Flux-Revision": String(status.revision),
          });
        }

        if (request.method === "GET" && path === "/v1/sync/bundle") {
          const result = await getLatestBundle(
            env,
            auth,
            request.headers.get("If-None-Match"),
          );
          if (result.notModified) {
            return new Response(null, {
              status: 304,
              headers: {
                ETag: result.etag,
                ...CORS_HEADERS,
              },
            });
          }
          return jsonResponse(result.snapshot, 200, {
            ETag: result.etag,
            "X-Flux-Revision": String(result.snapshot.revision),
          });
        }

        if (request.method === "PUT" && path === "/v1/sync/bundle") {
          const rawBody = await request.text();
          const result = await putBundle(env, auth, rawBody);
          return jsonResponse(result, 200, {
            ETag: result.etag,
            "X-Flux-Revision": String(result.revision),
          });
        }

        if (request.method === "GET" && path === "/v1/sync/revisions") {
          const limit = Number(url.searchParams.get("limit") ?? "25");
          const result = await listRevisions(env, auth, Number.isFinite(limit) ? limit : 25);
          return jsonResponse(result);
        }

        const revRestoreMatch = path.match(/^\/v1\/sync\/revisions\/(\d+)\/restore$/);
        if (request.method === "POST" && revRestoreMatch) {
          const rev = Number(revRestoreMatch[1]);
          const result = await restoreRevision(env, auth, rev);
          return jsonResponse(result, 200, {
            ETag: result.etag,
            "X-Flux-Revision": String(result.revision),
          });
        }

        const revMatch = path.match(/^\/v1\/sync\/revisions\/(\d+)$/);
        if (request.method === "GET" && revMatch) {
          const rev = Number(revMatch[1]);
          const snapshot = await getRevisionSnapshot(env, auth, rev);
          return jsonResponse(snapshot, 200, {
            "X-Flux-Revision": String(snapshot.revision),
          });
        }

        if (request.method === "GET" && path === "/v1/sync/devices") {
          const result = await listDevices(env, auth);
          return jsonResponse(result);
        }

        if (request.method === "DELETE" && path === "/v1/sync/workspace") {
          const result = await deleteWorkspace(env, auth);
          return jsonResponse(result);
        }
      }

      throw new HttpError(404, "NOT_FOUND", `Route not found: ${request.method} ${path}`);
    } catch (err) {
      if (err instanceof HttpError) {
        return jsonResponse(
          {
            error: err.code,
            message: err.message,
            ...(err.details ?? {}),
          },
          err.status,
        );
      }

      const message = err instanceof Error ? err.message : "Unexpected internal server error";
      return jsonResponse(
        {
          error: "INTERNAL_ERROR",
          message,
        },
        500,
      );
    }
  },
};
