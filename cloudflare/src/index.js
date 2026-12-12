const json = (data, status = 200) =>
  new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "access-control-allow-origin": "*",
      "access-control-allow-methods": "GET, POST, OPTIONS",
      "access-control-allow-headers": "Content-Type"
    }
  });

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "access-control-allow-origin": "*",
          "access-control-allow-methods": "GET, POST, OPTIONS",
          "access-control-allow-headers": "Content-Type"
        }
      });
    }

    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "ir-khatary-analytics" });
    }

    if (request.method === "POST" && url.pathname === "/api/v1/heartbeat") {
      if (!env.DB) return json({ ok: false, error: "database_binding_missing" }, 503);

      let body;
      try {
        body = await request.json();
      } catch {
        return json({ ok: false, error: "invalid_json" }, 400);
      }

      const installId = String(body.install_id || "").trim();
      const versionName = String(body.version_name || "").trim().slice(0, 40);
      const versionCode = Number(body.version_code);
      const appId = String(body.app_id || "com.irkhatary.dns").trim().slice(0, 100);

      if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(installId)) {
        return json({ ok: false, error: "invalid_install_id" }, 400);
      }
      if (!versionName || !Number.isSafeInteger(versionCode) || versionCode < 1) {
        return json({ ok: false, error: "invalid_app_version" }, 400);
      }

      const now = new Date().toISOString();
      try {
        await env.DB.prepare(
          `INSERT INTO installations
            (install_id, app_id, version_name, version_code, first_seen, last_seen)
           VALUES (?, ?, ?, ?, ?, ?)
           ON CONFLICT(install_id) DO UPDATE SET
             app_id = excluded.app_id,
             version_name = excluded.version_name,
             version_code = excluded.version_code,
             last_seen = excluded.last_seen`
        ).bind(installId, appId, versionName, versionCode, now, now).run();

        return json({ ok: true });
      } catch {
        return json({ ok: false, error: "database_write_failed" }, 500);
      }
    }

    return json({ ok: false, error: "not_found" }, 404);
  }
};
