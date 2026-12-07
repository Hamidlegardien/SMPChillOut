import { handle, redis, same, send } from "../lib/common.js";

/** Live map: terrain colors per chunk, one Redis hash per world ("cx,cz" -> 16 colors). Anything malformed is dropped. */
function tileCommands(tiles) {
  const commands = [];
  if (!tiles || typeof tiles !== "object") return commands;
  for (const [world, chunks] of Object.entries(tiles).slice(0, 8)) {
    if (!/^[\w-]{1,32}$/.test(world) || !chunks || typeof chunks !== "object") continue;
    const fields = Object.entries(chunks).slice(0, 500)
      .filter(([key, colors]) => /^-?\d{1,6},-?\d{1,6}$/.test(key) && /^[0-9a-f]{96}$/.test(colors));
    if (fields.length) commands.push(["HSET", `map:${world}`, ...fields.flat()]);
  }
  return commands;
}

/**
 * Called by the plugin every few seconds (the server cannot be reached from outside, so it comes to us).
 * Body: { state: {...}, done: [action ids already applied] }. Answer: { actions: [pending actions], watch: uuid or null }
 * (watch = the player whose inventory is open on the web page, so the plugin sends only that one).
 */
export default handle(async (req, res) => {
  if (req.method !== "POST") return send(res, 405, { error: "POST" });
  const auth = req.headers.authorization || "";
  if (!same(auth.replace(/^Bearer /, ""), process.env.PLUGIN_SECRET)) return send(res, 401, { error: "Secret du plugin invalide" });

  const { state, done } = req.body || {};
  const doneIds = new Set(Array.isArray(done) ? done : []);
  const [raw] = await redis(["LRANGE", "actions", "0", "-1"]);
  const commands = raw.filter((r) => doneIds.has(JSON.parse(r).id)).map((r) => ["LREM", "actions", "1", r]);
  if (state && typeof state === "object") commands.push(["SET", "state", JSON.stringify({ ...state, seen: Date.now() })]);
  commands.push(...tileCommands(req.body?.tiles));
  commands.push(["LRANGE", "actions", "0", "-1"], ["GET", "watch"]);
  const results = await redis(...commands);
  send(res, 200, { actions: results[results.length - 2].map((r) => JSON.parse(r)), watch: results[results.length - 1] });
});
