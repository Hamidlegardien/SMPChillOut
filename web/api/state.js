import { handle, redis, same, send } from "../lib/common.js";

/** For the web page: what the plugin last sent, and the actions not applied yet. Header x-password. */
export default handle(async (req, res) => {
  if (!same(req.headers["x-password"], process.env.PANEL_PASSWORD)) {
    await new Promise((r) => setTimeout(r, 800)); // slows password guessing
    return send(res, 401, { error: "Mot de passe incorrect" });
  }
  const [state, pending] = await redis(["GET", "state"], ["LRANGE", "actions", "0", "-1"]);
  send(res, 200, { state: state ? JSON.parse(state) : null, pending: pending.map((r) => JSON.parse(r)) });
});
