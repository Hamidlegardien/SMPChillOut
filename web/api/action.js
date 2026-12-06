import { randomUUID } from "node:crypto";
import { handle, redis, same, send, SECTIONS } from "../lib/common.js";

const MAX = 1_000_000_000_000;
const isAmount = (n) => Number.isInteger(n) && n >= 0 && n <= MAX;

/** Checks an action from the web page; returns the action to queue, or an error message. */
function validate(body) {
  const a = body || {};
  switch (a.type) {
    case "price":
      if (!SECTIONS.includes(a.section)) return "Section inconnue";
      if (typeof a.key !== "string" || !/^[A-Z0-9_]{1,64}$/.test(a.key)) return "Nom d'objet invalide (ex : DIAMOND)";
      if (!isAmount(a.price)) return "Prix invalide";
      return { type: "price", section: a.section, key: a.key, price: a.price };
    case "coins":
      if (typeof a.uuid !== "string" || !/^[0-9a-f-]{36}$/.test(a.uuid)) return "Joueur invalide";
      if (!["add", "take", "set"].includes(a.mode)) return "Opération invalide";
      if (!isAmount(a.amount) || (a.mode !== "set" && a.amount === 0)) return "Montant invalide";
      return { type: "coins", uuid: a.uuid, name: String(a.name || "").slice(0, 16), mode: a.mode, amount: a.amount };
    case "command": {
      const command = typeof a.command === "string" ? a.command.trim().replace(/^\//, "") : "";
      if (!command || command.length > 256) return "Commande vide ou trop longue";
      return { type: "command", command };
    }
    default:
      return "Action inconnue";
  }
}

/** For the web page: queues a change that the plugin applies at its next sync (a few seconds). Header x-password. */
export default handle(async (req, res) => {
  if (req.method !== "POST") return send(res, 405, { error: "POST" });
  if (!same(req.headers["x-password"], process.env.PANEL_PASSWORD)) {
    await new Promise((r) => setTimeout(r, 800));
    return send(res, 401, { error: "Mot de passe incorrect" });
  }
  const action = validate(req.body);
  if (typeof action === "string") return send(res, 400, { error: action });
  const [length] = await redis(["LLEN", "actions"]);
  if (length >= 200) return send(res, 429, { error: "Trop d'actions en attente : le serveur est-il allumé ?" });
  const queued = { ...action, id: randomUUID(), time: Date.now() };
  await redis(["RPUSH", "actions", JSON.stringify(queued)]);
  send(res, 200, { queued });
});
