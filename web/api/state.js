import { handle, redis, same, send } from "../lib/common.js";

/**
 * For the web page: what the plugin last sent, and the actions not applied yet. Header x-password.
 * ?watch=<uuid>: the page shows this player's inventory, the plugin sends it for the next 20 seconds.
 */
export default handle(async (req, res) => {
  if (!same(req.headers["x-password"], process.env.PANEL_PASSWORD)) {
    await new Promise((r) => setTimeout(r, 800)); // slows password guessing
    return send(res, 401, { error: "Mot de passe incorrect" });
  }
  const watch = String(req.query?.watch || "");
  const commands = [["GET", "state"], ["LRANGE", "actions", "0", "-1"]];
  if (/^[0-9a-f-]{36}$/.test(watch)) commands.push(["SET", "watch", watch, "EX", "20"]);
  const [state, pending] = await redis(...commands);
  send(res, 200, { state: state ? JSON.parse(state) : null, pending: pending.map((r) => JSON.parse(r)) });
});
