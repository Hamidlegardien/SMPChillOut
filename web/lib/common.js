import { createHash, timingSafeEqual } from "node:crypto";

// Upstash Redis over REST (the Vercel Marketplace integration sets KV_REST_API_*; a direct Upstash database sets UPSTASH_*).
const REDIS_URL = process.env.KV_REST_API_URL || process.env.UPSTASH_REDIS_REST_URL;
const REDIS_TOKEN = process.env.KV_REST_API_TOKEN || process.env.UPSTASH_REDIS_REST_TOKEN;

// "Redis" from the Vercel Storage tab (free plan) gives REDIS_URL (or <PREFIX>_URL if a prefix was typed when linking it):
// a normal connection, kept between calls.
const REDIS_TCP = process.env.REDIS_URL || Object.values(process.env).find((v) => /^rediss?:\/\//.test(v || ""));
let connecting = null;
function tcp() {
  connecting ??= import("redis").then(async ({ createClient }) => {
    const client = createClient({ url: REDIS_TCP });
    client.on("error", (e) => console.error("Redis", e.message));
    await client.connect();
    return client;
  }).catch((e) => {
    connecting = null; // retry at the next call
    throw e;
  });
  return connecting;
}

/** Runs Redis commands in one round trip; returns their results in order. */
export async function redis(...commands) {
  if (REDIS_TCP) {
    const client = await tcp();
    return Promise.all(commands.map((command) => client.sendCommand(command))); // sent together (auto-pipelined)
  }
  if (!REDIS_URL || !REDIS_TOKEN) {
    throw new Error("Base Redis non branchée : relie-la au projet (onglet Storage, cocher Production) puis fais Redeploy.");
  }
  const response = await fetch(`${REDIS_URL}/pipeline`, {
    method: "POST",
    headers: { Authorization: `Bearer ${REDIS_TOKEN}`, "Content-Type": "application/json" },
    body: JSON.stringify(commands),
  });
  if (!response.ok) throw new Error(`Redis : HTTP ${response.status}`);
  const results = await response.json();
  for (const r of results) if (r.error) throw new Error(`Redis : ${r.error}`);
  return results.map((r) => r.result);
}

/** Constant-time comparison of a sent secret with an environment variable (empty variable = always refused). */
export function same(sent, expected) {
  if (!expected || typeof sent !== "string") return false;
  const a = createHash("sha256").update(sent).digest();
  const b = createHash("sha256").update(expected).digest();
  return timingSafeEqual(a, b);
}

export function send(res, status, body) {
  res.setHeader("Cache-Control", "no-store");
  res.status(status).json(body);
}

/** Wraps a handler: any thrown error becomes a JSON 500 with its message. */
export function handle(fn) {
  return async (req, res) => {
    try {
      await fn(req, res);
    } catch (e) {
      send(res, 500, { error: e.message });
    }
  };
}

export const SECTIONS = ["vente", "boutique", "achat", "spawners"];
