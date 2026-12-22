module.exports = function handler(req, res) {
  res.setHeader("Cache-Control", "no-store");
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  if (req.method !== "GET" && req.method !== "HEAD") {
    res.setHeader("Allow", "GET, HEAD");
    return res.status(405).json({ ok: false, error: "method_not_allowed" });
  }
  return res.status(200).json({
    ok: true,
    service: "blockman-go-engine-api",
    apiVersion: 1,
    capabilities: {
      health: true,
      localSessions: true,
      gameConfig: true,
      raknetTransport: false
    },
    note: "HTTP API only. Game traffic uses the native RakNet server, not this endpoint."
  });
};
