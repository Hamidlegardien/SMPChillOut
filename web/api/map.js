import { handle, redis, same, send } from "../lib/common.js";

/** For the web page: every known chunk color of a world, { "cx,cz": "16 or 64 colors" }. Header x-password, ?world=. */
export default handle(async (req, res) => {
  if (!same(req.headers["x-password"], process.env.PANEL_PASSWORD)) {
    await new Promise((r) => setTimeout(r, 800));
    return send(res, 401, { error: "Mot de passe incorrect" });
  }
  const world = String(req.query.world || "world");
  if (!/^[\w-]{1,32}$/.test(world)) return send(res, 400, { error: "Monde invalide" });
  const [flat] = await redis(["HGETALL", `map:${world}`]);
  const tiles = {};
  // Both Redis clients answer HGETALL as [field, value, field, value...].
  for (let i = 0; i + 1 < (flat || []).length; i += 2) tiles[flat[i]] = flat[i + 1];
  send(res, 200, { tiles });
});
