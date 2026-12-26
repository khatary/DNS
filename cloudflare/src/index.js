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

  if (request.method === "POST" && path === "/api/v1/site-view") {
   if (!env.DB) return json({ok:false,error:"database_binding_missing"},503);
   const body=await parseBody(request)||{};
   const page=String(body.page||"/").slice(0,200);
   const ref=String(body.referrer||"").slice(0,300);
   const visitor=String(body.visitor_id||"").replace(/[^a-f0-9]/gi,"").slice(0,64);
   const day=iso().slice(0,10);
   try {
    await env.DB.prepare("INSERT INTO site_page_views (view_date,page_path,views,unique_visitors) VALUES (?,?,1,0) ON CONFLICT(view_date,page_path) DO UPDATE SET views=views+1").bind(day,page).run();
    if(visitor){
     const hash=await sha256(visitor+day);
     const seen=await env.DB.prepare("INSERT OR IGNORE INTO site_view_events (view_date,page_path,visitor_hash,referrer,created_at) VALUES (?,?,?,?,?)").bind(day,page,hash,ref,iso()).run();
     if((seen.meta?.changes||0)>0) await env.DB.prepare("UPDATE site_page_views SET unique_visitors=unique_visitors+1 WHERE view_date=? AND page_path=?").bind(day,page).run();
    }
    return json({ok:true});
   } catch { return json({ok:false,error:"site_view_write_failed"},500); }
  }
  if (request.method === "POST" && path === "/api/v1/heartbeat") {
   if (!env.DB) return json({ok:false,error:"database_binding_missing"},503);
   const body = await parseBody(request); if (!body) return json({ok:false,error:"invalid_json"},400);
   const installId=String(body.install_id||"").trim(), versionName=String(body.version_name||"").trim().slice(0,40);
   const versionCode=Number(body.version_code), appId=String(body.app_id||"com.irkhatary.dns").trim().slice(0,100);
   if (!(/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(installId) || /^IRK-[0-9a-f]{24}$/i.test(installId))) return json({ok:false,error:"invalid_install_id"},400);
   if (!versionName || !Number.isSafeInteger(versionCode) || versionCode<1) return json({ok:false,error:"invalid_app_version"},400);
   const now=iso(), foreground=body.app_foreground===true, vpn=body.vpn_connected===true;
   try {
    await env.DB.prepare(`INSERT INTO installations (install_id,app_id,version_name,version_code,first_seen,last_seen) VALUES (?,?,?,?,?,?) ON CONFLICT(install_id) DO UPDATE SET app_id=excluded.app_id,version_name=excluded.version_name,version_code=excluded.version_code,last_seen=excluded.last_seen`).bind(installId,appId,versionName,versionCode,now,now).run();
    await env.DB.prepare(`INSERT INTO live_sessions (install_id,app_foreground,vpn_connected,last_seen,version_name) VALUES (?,?,?,?,?) ON CONFLICT(install_id) DO UPDATE SET app_foreground=excluded.app_foreground,vpn_connected=excluded.vpn_connected,last_seen=excluded.last_seen,version_name=excluded.version_name`).bind(installId,foreground?1:0,vpn?1:0,now,versionName).run();
    const control=await env.DB.prepare("SELECT blocked,reason FROM user_controls WHERE install_id=?").bind(installId).first();
    const vip=await env.DB.prepare("SELECT starts_at,ends_at FROM vip_subscriptions WHERE install_id=? AND status='active' AND starts_at<=? AND ends_at>? ORDER BY ends_at DESC LIMIT 1").bind(installId,now,now).first();
    const update=await env.DB.prepare("SELECT version_name,version_code,apk_url,notes,force_update FROM app_updates WHERE active=1 ORDER BY version_code DESC LIMIT 1").first();
    const announcement=await env.DB.prepare("SELECT n.id,n.title,n.message FROM announcements n LEFT JOIN announcement_deliveries d ON d.announcement_id=n.id AND d.install_id=? WHERE n.active=1 AND d.install_id IS NULL ORDER BY n.created_at DESC LIMIT 1").bind(installId).first();
    return json({ok:true,blocked:!!control?.blocked,block_reason:control?.reason||"",vip:vip||null,update:update||null,announcement:announcement||null});
   } catch { return json({ok:false,error:"database_write_failed"},500); }
  }

  const announcementAck=path.match(/^\/api\/v1\/announcements\/([0-9a-f-]+)\/ack$/i);
  if(announcementAck && request.method==="POST") {
   if(!env.DB) return json({ok:false,error:"database_binding_missing"},503);
   const b=await parseBody(request)||{}, installId=String(b.install_id||"").trim();
   if(!/^(IRK-[0-9a-f]{24}|[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12})$/i.test(installId)) return json({ok:false,error:"invalid_install_id"},400);
   try {
    const row=await env.DB.prepare("SELECT id FROM announcements WHERE id=? AND active=1").bind(announcementAck[1]).first();
    if(!row) return json({ok:false,error:"announcement_not_found"},404);
    await env.DB.prepare("INSERT OR IGNORE INTO announcement_deliveries (announcement_id,install_id,shown_at) VALUES (?,?,?)").bind(row.id,installId,iso()).run();
    return json({ok:true});
   } catch { return json({ok:false,error:"announcement_ack_failed"},500); }
  }
  if (request.method === "POST" && path === "/api/v1/support/tickets") {
   if(!env.DB) return json({ok:false,error:"database_binding_missing"},503);
   const b=await parseBody(request)||{}, id=String(b.install_id||"").trim(), message=String(b.message||"").trim().slice(0,4000), subject="گفتگوی پشتیبانی IR_Khatary";
   if(!/^(IRK-[0-9a-f]{24}|[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{12})$/i.test(id)||!message) return json({ok:false,error:"invalid_message"},400);
   const ticket=crypto.randomUUID(), now=iso();
   try { await env.DB.prepare("INSERT INTO support_tickets (id,install_id,subject,status,created_at,updated_at) VALUES (?,?,?,'open',?,?)").bind(ticket,id,subject,now,now).run(); await env.DB.prepare("INSERT INTO support_messages (id,ticket_id,sender_type,message,created_at) VALUES (?,?,'user',?,?)").bind(crypto.randomUUID(),ticket,message,now).run(); return json({ok:true,ticket_id:ticket}); } catch { return json({ok:false,error:"ticket_create_failed"},500); }
  }
  if (request.method === "GET" && path === "/api/v1/support/tickets") {
   if(!env.DB) return json({ok:false,error:"database_binding_missing"},503);
   const id=String(url.searchParams.get("install_id")||"").trim(); if(!/^(IRK-[0-9a-f]{24}|[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12})$/i.test(id)) return json({ok:false,error:"invalid_install_id"},400);
   try { const rows=await env.DB.prepare("SELECT id,subject,status,created_at,updated_at FROM support_tickets WHERE install_id=? ORDER BY updated_at DESC LIMIT 50").bind(id).all(); const tickets=[]; for(const t of (rows.results||[])){const msgs=await env.DB.prepare("SELECT sender_type,message,created_at FROM support_messages WHERE ticket_id=? ORDER BY created_at ASC").bind(t.id).all();tickets.push({...t,messages:msgs.results||[]});} return json({ok:true,tickets}); } catch { return json({ok:false,error:"ticket_read_failed"},500); }
  }
  const publicReply=path.match(/^\/api\/v1\/support\/tickets\/([0-9a-f-]+)\/messages$/i);
  if(publicReply && request.method==="POST") { const b=await parseBody(request)||{}, id=String(b.install_id||"").trim(), message=String(b.message||"").trim().slice(0,4000); if(!id||!message)return json({ok:false,error:"invalid_message"},400); const ticket=await env.DB.prepare("SELECT id FROM support_tickets WHERE id=? AND install_id=? AND status<>'closed'").bind(publicReply[1],id).first(); if(!ticket)return json({ok:false,error:"ticket_not_found"},404); const now=iso(); await env.DB.prepare("INSERT INTO support_messages (id,ticket_id,sender_type,message,created_at) VALUES (?,?,'user',?,?)").bind(crypto.randomUUID(),ticket.id,message,now).run(); await env.DB.prepare("UPDATE support_tickets SET status='open',updated_at=? WHERE id=?").bind(now,ticket.id).run(); return json({ok:true}); }
  if (path.startsWith("/admin/")) {
   if (!await admin(request,env)) return json({ok:false,error:"unauthorized"},401);
   if (!env.DB) return json({ok:false,error:"database_binding_missing"},503);
    if(request.method==="GET" && path==="/admin/announcements") {
     const rows=await env.DB.prepare("SELECT n.id,n.title,n.message,n.active,n.created_at,(SELECT COUNT(*) FROM announcement_deliveries d WHERE d.announcement_id=n.id) delivered FROM announcements n ORDER BY n.created_at DESC LIMIT 100").all();
     return json({ok:true,announcements:rows.results||[]});
    }
    if(request.method==="POST" && path==="/admin/announcements") {
     const b=await parseBody(request); if(!b) return json({ok:false,error:"invalid_json"},400);
     const title=String(b.title||"").trim().slice(0,120), message=String(b.message||"").trim().slice(0,3000);
     if(!title||!message) return json({ok:false,error:"invalid_announcement"},400);
     const id=crypto.randomUUID(), now=iso();
     await env.DB.prepare("INSERT INTO announcements (id,title,message,active,created_at) VALUES (?,?,?,1,?)").bind(id,title,message,now).run();
     return json({ok:true,id});
    }
    const announcementToggle=path.match(/^\/admin\/announcements\/([0-9a-f-]+)$/i);
    if(announcementToggle && request.method==="PATCH") {
     const b=await parseBody(request)||{}, active=b.active===true?1:0;
     const result=await env.DB.prepare("UPDATE announcements SET active=? WHERE id=?").bind(active,announcementToggle[1]).run();
     return json({ok:true,changes:result.meta?.changes||0});
    }

    if(request.method==="GET" && path==="/admin/support/tickets"){const state=String(url.searchParams.get("status")||"all");const rows=state==="all"?await env.DB.prepare("SELECT t.id,t.install_id,t.subject,t.status,t.created_at,t.updated_at,(SELECT message FROM support_messages WHERE ticket_id=t.id ORDER BY created_at DESC LIMIT 1) last_message FROM support_tickets t ORDER BY CASE t.status WHEN 'open' THEN 0 WHEN 'answered' THEN 1 ELSE 2 END,t.updated_at DESC LIMIT 200").all():await env.DB.prepare("SELECT t.id,t.install_id,t.subject,t.status,t.created_at,t.updated_at,(SELECT message FROM support_messages WHERE ticket_id=t.id ORDER BY created_at DESC LIMIT 1) last_message FROM support_tickets t WHERE t.status=? ORDER BY t.updated_at DESC LIMIT 200").bind(state).all();return json({ok:true,tickets:rows.results||[]});}
    const adminTicket=path.match(/^\/admin\/support\/tickets\/([0-9a-f-]+)$/i);
    if(adminTicket&&request.method==="GET"){const t=await env.DB.prepare("SELECT * FROM support_tickets WHERE id=?").bind(adminTicket[1]).first();if(!t)return json({ok:false,error:"ticket_not_found"},404);const msgs=await env.DB.prepare("SELECT sender_type,message,created_at FROM support_messages WHERE ticket_id=? ORDER BY created_at ASC").bind(t.id).all();return json({ok:true,ticket:t,messages:msgs.results||[]});}
    if(adminTicket&&request.method==="POST"){const b=await parseBody(request)||{},message=String(b.message||"").trim().slice(0,4000);if(!message)return json({ok:false,error:"empty_reply"},400);const now=iso();await env.DB.prepare("INSERT INTO support_messages (id,ticket_id,sender_type,message,created_at) VALUES (?,?,'admin',?,?)").bind(crypto.randomUUID(),adminTicket[1],message,now).run();await env.DB.prepare("UPDATE support_tickets SET status='answered',updated_at=? WHERE id=?").bind(now,adminTicket[1]).run();return json({ok:true});}
    const closeTicket=path.match(/^\/admin\/support\/tickets\/([0-9a-f-]+)\/close$/i);if(closeTicket&&request.method==="POST"){await env.DB.prepare("UPDATE support_tickets SET status='closed',updated_at=? WHERE id=?").bind(iso(),closeTicket[1]).run();return json({ok:true});}
    if (request.method==="GET" && path==="/admin/site-stats") {
     const [totals,daily,pages]=await Promise.all([
      env.DB.prepare("SELECT COALESCE(SUM(views),0) total_views,COALESCE(SUM(unique_visitors),0) unique_visitors,COALESCE(SUM(CASE WHEN view_date=date('now') THEN views ELSE 0 END),0) views_today,COALESCE(SUM(CASE WHEN view_date>=date('now','-7 day') THEN views ELSE 0 END),0) views_7d,COALESCE(SUM(CASE WHEN view_date>=date('now','-30 day') THEN views ELSE 0 END),0) views_30d FROM site_page_views").first(),
      env.DB.prepare("SELECT view_date, SUM(views) views FROM site_page_views WHERE view_date>=date('now','-6 day') GROUP BY view_date ORDER BY view_date DESC").all(),
      env.DB.prepare("SELECT page_path, SUM(views) views FROM site_page_views GROUP BY page_path ORDER BY views DESC LIMIT 10").all()
     ]);
     return json({ok:true,...(totals||{}),daily:daily.results||[],pages:pages.results||[],checked_at:iso()});
    }
    if (request.method==="GET" && path==="/admin/live") {
     const row=await env.DB.prepare("SELECT SUM(CASE WHEN app_foreground=1 THEN 1 ELSE 0 END) foreground_users,SUM(CASE WHEN app_foreground=1 AND vpn_connected=1 THEN 1 ELSE 0 END) dns_connected_users FROM live_sessions WHERE datetime(last_seen)>=datetime('now','-45 seconds')").first();
     return json({ok:true,foreground_users:row?.foreground_users||0,dns_connected_users:row?.dns_connected_users||0,live_users:row?.dns_connected_users||0,checked_at:iso()});
    }
    if (request.method==="GET" && path==="/admin/users") {
     const q=String(url.searchParams.get("q")||"").trim().slice(0,100);
     const rows=q ? await env.DB.prepare("SELECT i.install_id,i.app_id,i.version_name,i.version_code,i.first_seen,i.last_seen,COALESCE(c.blocked,0) blocked,COALESCE(c.reason,'') reason FROM installations i LEFT JOIN user_controls c ON c.install_id=i.install_id WHERE i.install_id LIKE ? ORDER BY i.last_seen DESC LIMIT 100").bind("%"+q+"%").all()
      : await env.DB.prepare("SELECT i.install_id,i.app_id,i.version_name,i.version_code,i.first_seen,i.last_seen,COALESCE(c.blocked,0) blocked,COALESCE(c.reason,'') reason FROM installations i LEFT JOIN user_controls c ON c.install_id=i.install_id ORDER BY i.last_seen DESC LIMIT 100").all();
     return json({ok:true,users:rows.results||[]});
    }
    const userMatch=path.match(/^\/admin\/users\/(IRK-[0-9a-f]{24}|[0-9a-f-]{36})\/(block|unblock)$/i);
    if(userMatch && request.method==="POST") {
     const id=userMatch[1], blocked=userMatch[2]==="block", b=await parseBody(request)||{}, reason=String(b.reason||"").slice(0,500);
     await env.DB.prepare("INSERT INTO user_controls (install_id,blocked,reason,updated_at) VALUES (?,?,?,?) ON CONFLICT(install_id) DO UPDATE SET blocked=excluded.blocked,reason=excluded.reason,updated_at=excluded.updated_at").bind(id,blocked?1:0,reason,iso()).run();
     return json({ok:true,install_id:id,blocked});
    }
    if (request.method==="GET" && path==="/admin/vip") {
     const rows=await env.DB.prepare("SELECT id,install_id,starts_at,ends_at,status,note,created_at FROM vip_subscriptions ORDER BY created_at DESC LIMIT 200").all();
     return json({ok:true,subscriptions:rows.results||[]});
    }
    if (request.method==="POST" && path==="/admin/vip") {
     const b=await parseBody(request); if(!b) return json({ok:false,error:"invalid_json"},400);
     const id=String(b.install_id||"").trim(), start=String(b.starts_at||""), end=String(b.ends_at||""), note=String(b.note||"").slice(0,500);
     if(!(/^(IRK-[0-9a-f]{24}|[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12})$/i.test(id)) || Number.isNaN(Date.parse(start)) || Number.isNaN(Date.parse(end)) || Date.parse(end)<=Date.parse(start)) return json({ok:false,error:"invalid_vip_fields"},400);
     const subId=crypto.randomUUID();
     await env.DB.prepare("INSERT INTO vip_subscriptions (id,install_id,starts_at,ends_at,status,note,created_at) VALUES (?,?,?,?, 'active',?,?)").bind(subId,id,new Date(start).toISOString(),new Date(end).toISOString(),note,iso()).run();
     return json({ok:true,id:subId});
    }
    const vipMatch=path.match(/^\/admin\/vip\/([0-9a-f-]+)\/cancel$/i);
    if(vipMatch && request.method==="POST") { await env.DB.prepare("UPDATE vip_subscriptions SET status='cancelled' WHERE id=?").bind(vipMatch[1]).run(); return json({ok:true}); }
    if (request.method==="GET" && path==="/admin/updates") {
     const rows=await env.DB.prepare("SELECT * FROM app_updates ORDER BY version_code DESC LIMIT 100").all();
     return json({ok:true,updates:rows.results||[]});
    }
    if (request.method==="POST" && path==="/admin/updates") {
     const b=await parseBody(request); if(!b) return json({ok:false,error:"invalid_json"},400);
     const name=String(b.version_name||"").trim().slice(0,40), code=Number(b.version_code), apk=String(b.apk_url||"").trim(), notes=String(b.notes||"").slice(0,2000), force=b.force_update===true;
     if(!name || !Number.isSafeInteger(code) || code<1 || !/^https:\/\//i.test(apk)) return json({ok:false,error:"invalid_update_fields"},400);
     const id=crypto.randomUUID();
     await env.DB.prepare("UPDATE app_updates SET active=0").run();
     await env.DB.prepare("INSERT INTO app_updates (id,version_name,version_code,apk_url,notes,force_update,active,created_at) VALUES (?,?,?,?,?,?,1,?)").bind(id,name,code,apk,notes,force?1:0,iso()).run();
     return json({ok:true,id});
    }
   if (request.method==="GET" && path==="/admin/stats") {
    try {
     const [summary,versions,recent] = await Promise.all([
      env.DB.prepare("SELECT COUNT(*) total, SUM(CASE WHEN datetime(first_seen)>=datetime('now','-1 day') THEN 1 ELSE 0 END) new_24h, SUM(CASE WHEN datetime(first_seen)>=datetime('now','-7 day') THEN 1 ELSE 0 END) new_7d, SUM(CASE WHEN datetime(last_seen)>=datetime('now','-7 day') THEN 1 ELSE 0 END) active_7d, SUM(CASE WHEN datetime(last_seen)>=datetime('now','-30 day') THEN 1 ELSE 0 END) active_30d FROM installations").first(),
      env.DB.prepare("SELECT version_name,version_code,COUNT(*) installs FROM installations GROUP BY version_name,version_code ORDER BY version_code DESC").all(),
      env.DB.prepare("SELECT app_id,version_name,last_seen FROM installations ORDER BY last_seen DESC LIMIT 20").all()
     ]);
     const totalCount=summary?.total||0, activeCount=summary?.active_30d||0;
     return json({ok:true,total_installs:totalCount,new_24h:summary?.new_24h||0,new_7d:summary?.new_7d||0,active_7d:summary?.active_7d||0,active_30d:activeCount,inactive_30d:Math.max(0,totalCount-activeCount),versions:versions.results||[],recent:recent.results||[]});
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
