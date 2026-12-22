// Vercel catch-all for the engine's ManorRequest Inner API.
// Read-only routes return safe standalone defaults. Mutations requiring durable
// storage deliberately fail closed instead of pretending purchases/saves worked.
const send = (res, status, payload) => res.status(status).setHeader("Cache-Control", "no-store").json(payload);
const ok = (data = {}) => ({ code: 1, data });
const unsupported = (operation) => ({ code: 0, message: operation + "_requires_persistent_backend" });

module.exports = function handler(req, res) {
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  const parts = Array.isArray(req.query.path) ? req.query.path : [];
  const path = parts.join("/");
  const method = req.method || "GET";

  if (method !== "GET" && method !== "POST") {
    res.setHeader("Allow", "GET, POST");
    return send(res, 405, { code: 0, message: "method_not_allowed" });
  }

  // Read endpoints used by ManorRequest.cpp.
  if (method === "GET" && /^user\/money\/\d+$/.test(path)) {
    return send(res, 200, ok({ userId: Number(path.split("/").pop()), amount: 0 }));
  }
  if (method === "GET" && path === "manor/level/config") {
    return send(res, 200, ok({ levels: [], standalone: true }));
  }
  if (method === "GET" && path === "manor/charm") {
    return send(res, 200, ok({ charm: 0, list: [] }));
  }
  if (method === "GET" && /^manor\/cost\/\d+$/.test(path)) {
    return send(res, 200, ok({ userId: Number(path.split("/").pop()), value: 0 }));
  }
  if (method === "GET" && /^manor\/find\/\d+$/.test(path)) {
    return send(res, 200, ok({ exists: false, manorId: "", userId: Number(path.split("/").pop()) }));
  }
  if (method === "GET" && /^manor\/(receive|sale)\/\d+$/.test(path)) {
    return send(res, 200, ok({ exists: false, items: [] }));
  }
  if (method === "GET" && /^furniture\/[^/]+$/.test(path)) {
    return send(res, 200, ok({ furnitures: [] }));
  }
  if (method === "GET" && /^house\/[^/]+$/.test(path)) {
    return send(res, 200, ok({ houses: [] }));
  }

  // Never simulate successful purchases, currency changes, or persistent saves.
  if (method === "POST" || /^(manor|furniture|house|crop|plough|inventory|block|message)\//.test(path)) {
    return send(res, 501, unsupported(path.replace(/[^a-zA-Z0-9_-]/g, "_")));
  }

  return send(res, 404, { code: 0, message: "unknown_inner_api_route", path });
};
