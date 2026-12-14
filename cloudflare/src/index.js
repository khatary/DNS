const cors = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, POST, PATCH, DELETE, OPTIONS",
  "access-control-allow-headers": "Content-Type, Authorization",
  "cache-control": "no-store"
};
const json = (data, status = 200) => new Response(JSON.stringify(data), {
  status, headers: { ...cors, "content-type": "application/json; charset=utf-8" }
});
const iso = () => new Date().toISOString();
function safeEqual(left, right) {
  const a=new TextEncoder().encode(String(left||"")), b=new TextEncoder().encode(String(right||""));
  if(a.length!==b.length) return false;
  let diff=0; for(let i=0;i<a.length;i++) diff|=a[i]^b[i];
  return diff===0;
}
async function sha256(value) {
  const digest=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map(x=>x.toString(16).padStart(2,"0")).join("");
}
async function admin(request, env) {
  const supplied=(request.headers.get("authorization")||"").replace(/^Bearer\s+/i,"");
  if(!supplied) return false;
  if(env.ADMIN_TOKEN && safeEqual(supplied,env.ADMIN_TOKEN)) return true;
  if(!env.DB) return false;
  try {
    const hash=await sha256(supplied);
    const row=await env.DB.prepare("SELECT token_hash FROM admin_sessions WHERE token_hash=? AND datetime(expires_at)>datetime('now')").bind(hash).first();
    return !!row;
  } catch { return false; }
}
const parseBody = async request => { try { return await request.json(); } catch { return null; } };
export default {
 async fetch(request, env) {
  const url = new URL(request.url), path = url.pathname;
  if (request.method === "OPTIONS") return new Response(null,{status:204,headers:cors});
  if (request.method === "GET" && path === "/health") return json({ok:true,service:"ir-khatary-analytics"});
  if (request.method === "POST" && path === "/auth/login") {
   if(!env.DB || !env.ADMIN_EMAIL || !env.ADMIN_PASSWORD) return json({ok:false,error:"login_not_configured"},503);
   const b=await parseBody(request);
   if(!b) return json({ok:false,error:"invalid_json"},400);
   const email=String(b.email||"").trim().toLowerCase();
   const password=String(b.password||"");
   if(!safeEqual(email,String(env.ADMIN_EMAIL).trim().toLowerCase()) || !safeEqual(password,env.ADMIN_PASSWORD)) return json({ok:false,error:"invalid_credentials"},401);
   const bytes=new Uint8Array(32); crypto.getRandomValues(bytes);
   const session=[...bytes].map(x=>x.toString(16).padStart(2,"0")).join("");
   const hash=await sha256(session);
   const expires=new Date(Date.now()+12*60*60*1000).toISOString();
   try {
    await env.DB.prepare("INSERT INTO admin_sessions (token_hash,expires_at,created_at) VALUES (?,?,?)").bind(hash,expires,iso()).run();
    return json({ok:true,session_token:session,expires_at:expires});
   } catch { return json({ok:false,error:"session_create_failed"},500); }
  }

  if (request.method === "POST" && path === "/api/v1/heartbeat") {
   if (!env.DB) return json({ok:false,error:"database_binding_missing"},503);
   const body = await parseBody(request); if (!body) return json({ok:false,error:"invalid_json"},400);
   const installId=String(body.install_id||"").trim(), versionName=String(body.version_name||"").trim().slice(0,40);
   const versionCode=Number(body.version_code), appId=String(body.app_id||"com.irkhatary.dns").trim().slice(0,100);
   if (!(/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(installId) || /^IRK-[0-9a-f]{24}$/i.test(installId))) return json({ok:false,error:"invalid_install_id"},400);
   if (!versionName || !Number.isSafeInteger(versionCode) || versionCode<1) return json({ok:false,error:"invalid_app_version"},400);
   const now=iso();
   try {
    await env.DB.prepare(`INSERT INTO installations (install_id,app_id,version_name,version_code,first_seen,last_seen) VALUES (?,?,?,?,?,?) ON CONFLICT(install_id) DO UPDATE SET app_id=excluded.app_id,version_name=excluded.version_name,version_code=excluded.version_code,last_seen=excluded.last_seen`).bind(installId,appId,versionName,versionCode,now,now).run();
    return json({ok:true});
   } catch { return json({ok:false,error:"database_write_failed"},500); }
  }
  if (path.startsWith("/admin/")) {
   if (!await admin(request,env)) return json({ok:false,error:"unauthorized"},401);
   if (!env.DB) return json({ok:false,error:"database_binding_missing"},503);
   if (request.method==="GET" && path==="/admin/stats") {
    try {
     const [total,fresh,fresh7,active7,active30,versions,recent] = await Promise.all([
      env.DB.prepare("SELECT COUNT(*) total FROM installations").first(),
      env.DB.prepare("SELECT COUNT(*) total FROM installations WHERE first_seen >= datetime('now','-1 day')").first(),
      env.DB.prepare("SELECT COUNT(*) total FROM installations WHERE first_seen >= datetime('now','-7 day')").first(),
      env.DB.prepare("SELECT COUNT(*) total FROM installations WHERE last_seen >= datetime('now','-7 day')").first(),
      env.DB.prepare("SELECT COUNT(*) total FROM installations WHERE last_seen >= datetime('now','-30 day')").first(),
      env.DB.prepare("SELECT version_name,version_code,COUNT(*) installs FROM installations GROUP BY version_name,version_code ORDER BY version_code DESC").all(),
      env.DB.prepare("SELECT app_id,version_name,last_seen FROM installations ORDER BY last_seen DESC LIMIT 20").all()
     ]);
     const totalCount=total?.total||0, activeCount=active30?.total||0;
     return json({ok:true,total_installs:totalCount,new_24h:fresh?.total||0,new_7d:fresh7?.total||0,active_7d:active7?.total||0,active_30d:activeCount,inactive_30d:Math.max(0,totalCount-activeCount),versions:versions.results||[],recent:recent.results||[]});
    } catch { return json({ok:false,error:"stats_query_failed"},500); }
   }
   if (request.method==="GET" && path==="/admin/ads") {
    const rows=await env.DB.prepare("SELECT * FROM ads ORDER BY created_at DESC").all();
    return json({ok:true,ads:rows.results||[]});
   }
   if (request.method==="POST" && path==="/admin/ads") {
    const b=await parseBody(request); if(!b) return json({ok:false,error:"invalid_json"},400);
    const title=String(b.title||"").trim().slice(0,120), body=String(b.body||"").trim().slice(0,1000);
    const placement=String(b.placement||"home").trim().slice(0,40), target=String(b.target_url||"").trim().slice(0,1000);
    const image=String(b.image_url||"").trim().slice(0,1000), video=String(b.video_url||"").trim().slice(0,1000), mediaType=String(b.media_type||(video?"video":"image")).trim().slice(0,12), cta=String(b.cta||"مشاهده").trim().slice(0,40);
    const start=String(b.start_at||iso()), end=String(b.end_at||"");
    if(!title || !target || !/^https:\/\//i.test(target) || (image && !/^https:\/\//i.test(image)) || (video && !/^https:\/\//i.test(video)) || !["image","video"].includes(mediaType) || (mediaType==="video"&&!video) || (mediaType==="image"&&!image) || !end || Number.isNaN(Date.parse(start)) || Number.isNaN(Date.parse(end)) || Date.parse(end)<=Date.parse(start)) return json({ok:false,error:"invalid_ad_fields"},400);
    const id=crypto.randomUUID(), now=iso();
    await env.DB.prepare("INSERT INTO ads (id,title,body,image_url,video_url,media_type,target_url,placement,cta,start_at,end_at,status,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,'active',?)").bind(id,title,body,image,video,mediaType,target,placement,cta,start,end,now).run();
    return json({ok:true,id});
   }
   const adMatch=path.match(/^\/admin\/ads\/([0-9a-f-]+)$/i);
   if(adMatch && request.method==="PATCH") {
    const b=await parseBody(request); if(!b) return json({ok:false,error:"invalid_json"},400);
    const status=String(b.status||""); if(!["active","paused"].includes(status)) return json({ok:false,error:"invalid_status"},400);
    const result=await env.DB.prepare("UPDATE ads SET status=? WHERE id=?").bind(status,adMatch[1]).run();
    return json({ok:true,changes:result.meta?.changes||0});
   }
   if(adMatch && request.method==="DELETE") {
    await env.DB.prepare("DELETE FROM ads WHERE id=?").bind(adMatch[1]).run(); return json({ok:true});
   }
   return json({ok:false,error:"not_found"},404);
  }
  if (request.method==="GET" && path==="/api/v1/ads") {
   const placement=String(url.searchParams.get("placement")||"home").slice(0,40), now=iso();
   const rows=await env.DB.prepare("SELECT id,title,body,image_url,video_url,media_type,target_url,placement,cta FROM ads WHERE status='active' AND placement=? AND start_at<=? AND end_at>? ORDER BY created_at DESC").bind(placement,now,now).all();
   return json({ok:true,ads:rows.results||[]});
  }
  const metric=path.match(/^\/api\/v1\/ads\/([0-9a-f-]+)\/(impression|click)$/i);
  if(metric && request.method==="POST") {
   const column=metric[2]==="click"?"clicks":"impressions";
   await env.DB.prepare(`UPDATE ads SET ${column}=${column}+1 WHERE id=?`).bind(metric[1]).run();
   return json({ok:true});
  }
  return json({ok:false,error:"not_found"},404);
 }
};
