// Read-only proxy for the API-2020 JSON data bundle supplied for this project.
// The original ZIP rewrites every path to the upstream Render app; this scoped
// route preserves the repository's existing Vercel account and game endpoints.
const UPSTREAM = "https://blockmango-api-2020-bl4n.onrender.com";
const ALLOWED_CONFIG_FILES = new Set([
  "Decoration.json",
  "actions.json",
  "allskin.json",
  "announcement.json",
  "blockmods-v1.json",
  "halloween-info.json",
  "halloween-reward.json",
  "halloween-task.json",
  "new-skin.json",
  "signin.json",
  "skin1.json",
  "skin2.json",
  "skin3.json",
  "skin4.json",
  "skin5.json",
  "skin6.json",
  "skin7.json",
  "skin8.json",
  "skin9.json",
  "skin10.json",
  "update.json"
]);

module.exports = async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Vary", "Accept-Encoding");

  if (req.method !== "GET") {
    res.setHeader("Allow", "GET");
    return res.status(405).json({ code: 0, message: "method_not_allowed" });
  }

  const rawPath = req.query && req.query.path;
  const segments = Array.isArray(rawPath) ? rawPath : [String(rawPath || "")];
  const relativePath = segments.join("/").replace(/^\\/+|\\/+$/g, "");
  const match = /^config\\/([A-Za-z0-9._-]+)$/.exec(relativePath);
  if (!match || !ALLOWED_CONFIG_FILES.has(match[1])) {
    return res.status(404).json({ code: 0, message: "unknown_api2020_resource" });
  }

  try {
    const upstreamResponse = await fetch(UPSTREAM + "/" + relativePath, {
      method: "GET",
      headers: { Accept: "application/json" }
    });
    if (!upstreamResponse.ok) {
      return res.status(502).json({
        code: 0,
        message: "api2020_upstream_unavailable",
        upstreamStatus: upstreamResponse.status
      });
    }

    const payload = await upstreamResponse.json();
    res.setHeader("Content-Type", "application/json; charset=utf-8");
    res.setHeader("Cache-Control", "public, s-maxage=300, stale-while-revalidate=1800");
    return res.status(200).json(payload);
  } catch (error) {
    return res.status(502).json({ code: 0, message: "api2020_upstream_unavailable" });
  }
};
