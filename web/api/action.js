import { randomUUID } from "node:crypto";
import { handle, redis, same, send } from "../lib/common.js";

const isUuid = (s) => typeof s === "string" && /^[0-9a-f-]{36}$/.test(s);
const isInt = (n, min, max) => Number.isInteger(n) && n >= min && n <= max;
const isKey = (s) => typeof s === "string" && /^[a-z0-9_:]{1,64}$/.test(s);

/** Checks an action from the web page; returns the action to queue, or an error message. */
function validate(body) {
  const a = body || {};
  switch (a.type) {
    case "clear":
    case "deaths":
    case "xp":
      if (!isUuid(a.uuid)) return "Joueur invalide";
      return { type: a.type, uuid: a.uuid, name: String(a.name || "").slice(0, 16) };
    case "item": {
      if (!isUuid(a.uuid)) return "Joueur invalide";
      if (!isInt(a.slot, 0, 40)) return "Case invalide";
      const type = String(a.item || "").trim().toLowerCase().replace(/ /g, "_");
      if (type && !isKey(type)) return "Nom d'objet invalide (ex : diamond_sword)";
      if (!type) return { type: "item", uuid: a.uuid, name: String(a.name || "").slice(0, 16), slot: a.slot, item: "" };
      if (!isInt(a.amount, 1, 99)) return "Quantité invalide (1 à 99)";
      const enchants = a.enchants && typeof a.enchants === "object" ? Object.entries(a.enchants) : [];
      if (enchants.length > 40 || enchants.some(([k, v]) => !isKey(k) || !isInt(v, 1, 255))) return "Enchantement invalide (niveau 1 à 255)";
      return { type: "item", uuid: a.uuid, name: String(a.name || "").slice(0, 16), slot: a.slot, item: type, amount: a.amount, enchants: Object.fromEntries(enchants) };
    }
    case "option":
      if (!/^[a-z]{1,32}$/.test(a.key || "") || typeof a.on !== "boolean") return "Option invalide";
      return { type: "option", key: a.key, on: a.on };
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
