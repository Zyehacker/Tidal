import { createClient } from "npm:@supabase/supabase-js@2.49.4";
const CORS = { "access-control-allow-origin": "*", "access-control-allow-headers": "authorization, x-client-info, apikey, content-type", "access-control-allow-methods": "POST, OPTIONS", "content-type": "application/json", "cache-control": "no-store" };
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: CORS });
function key(direct: string, object: string): string | null { const v=Deno.env.get(direct); if(v)return v; const raw=Deno.env.get(object); if(!raw)return null; try { const p=JSON.parse(raw); return typeof p.default === "string" ? p.default : null; } catch { return raw; } }
Deno.serve(async req => {
  if(req.method === "OPTIONS") return new Response("ok",{headers:CORS});
  if(req.method !== "POST") return json({error:"method_not_allowed"},405);
  const url=Deno.env.get("SUPABASE_URL"), anon=key("SUPABASE_ANON_KEY","SUPABASE_PUBLISHABLE_KEYS"), secret=key("SUPABASE_SERVICE_ROLE_KEY","SUPABASE_SECRET_KEYS");
  const auth=req.headers.get("authorization")??"", token=auth.startsWith("Bearer ")?auth.slice(7):"";
  if(!url||!anon||!secret)return json({error:"service_unavailable"},503); if(!token)return json({error:"auth_required"},401);
  const userClient=createClient(url,anon,{global:{headers:{Authorization:auth}},auth:{persistSession:false,autoRefreshToken:false}});
  const {data:authData,error:authError}=await userClient.auth.getUser(token); if(authError||!authData.user)return json({error:"auth_required"},401);
  const userId=authData.user.id, admin=createClient(url,secret,{auth:{persistSession:false,autoRefreshToken:false}});
  let body:any; try{body=await req.json()}catch{return json({error:"invalid_json"},400)}
  if(!body||typeof body!=="object"||Array.isArray(body))return json({error:"invalid_request"},400);
  if(body.action==="heartbeat"){
    const version=typeof body.client_version==="string"?body.client_version.trim().slice(0,32):"unknown"; if(!version)return json({error:"invalid_client_version"},400);
    const {data:link,error:le}=await admin.from("minecraft_links").select("minecraft_uuid").eq("user_id",userId).limit(1).maybeSingle(); if(le)return json({error:"service_unavailable"},503); if(!link)return json({error:"minecraft_account_not_linked"},409);
    const {error}=await admin.from("tidal_presence").upsert({user_id:userId,client_version:version,last_seen_at:new Date().toISOString()},{onConflict:"user_id"}); if(error)return json({error:"service_unavailable"},503); return json({ok:true});
  }
  if(body.action==="leave") { const {error}=await admin.from("tidal_presence").delete().eq("user_id",userId); return error?json({error:"service_unavailable"},503):json({ok:true}); }
  if(body.action==="lookup"){
    if(!Array.isArray(body.minecraft_uuids)||body.minecraft_uuids.length>100)return json({error:"invalid_minecraft_uuids"},400);
    const uuids=[...new Set(body.minecraft_uuids.map((v:any)=>typeof v==="string"?v.toLowerCase():""))]; if(uuids.some((v:string)=>!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(v)))return json({error:"invalid_minecraft_uuid"},400); if(!uuids.length)return json({players:[]});
    const {data:ownLink,error:oe}=await admin.from("minecraft_links").select("user_id").eq("user_id",userId).limit(1).maybeSingle(); if(oe)return json({error:"service_unavailable"},503); if(!ownLink)return json({error:"minecraft_account_not_linked"},409);
    const {data:links,error:le}=await admin.from("minecraft_links").select("minecraft_uuid,user_id,minecraft_name").in("minecraft_uuid",uuids); if(le)return json({error:"service_unavailable"},503); if(!links?.length)return json({players:[]});
    const ids=[...new Set(links.map((x:any)=>x.user_id))].filter((id:string)=>id!==userId); if(!ids.length)return json({players:[]});
    const checks:any[]=[]; for(let i=0;i<ids.length;i+=20){const batch=ids.slice(i,i+20);checks.push(...await Promise.all(batch.map(async(id:string)=>{const {data,error}=await userClient.rpc("are_users_friends",{p_user_a:userId,p_user_b:id});return{id,data,error}})));}
    if(checks.some(x=>x.error||typeof x.data!=="boolean"))return json({error:"relationship_lookup_unavailable"},503);
    const friendIds=new Set(checks.filter(x=>x.data===true).map(x=>x.id)); if(!friendIds.size)return json({players:[]});
    const friendLinks=links.filter((x:any)=>friendIds.has(x.user_id)), cutoff=new Date(Date.now()-90_000).toISOString(); const {data:presences,error:pe}=await admin.from("tidal_presence").select("user_id").in("user_id",[...friendIds]).gt("last_seen_at",cutoff); if(pe)return json({error:"service_unavailable"},503);
    const active=new Set((presences??[]).map((x:any)=>x.user_id)), visible=friendLinks.filter((x:any)=>active.has(x.user_id)); if(!visible.length)return json({players:[]});
    const {data:ranks,error:re}=await userClient.rpc("get_ranks_by_minecraft_uuid",{p_uuids:visible.map((x:any)=>x.minecraft_uuid)}); if(re)return json({error:"service_unavailable"},503);
    const byUuid=new Map((ranks??[]).map((x:any)=>[String(x.minecraft_uuid).toLowerCase(),x])); const players=visible.flatMap((x:any)=>{const r:any=byUuid.get(String(x.minecraft_uuid).toLowerCase());return r?[{minecraft_uuid:x.minecraft_uuid,username:x.minecraft_name,rank_id:r.rank_id,rank_name:r.name,rank_color:r.color,rank_priority:r.priority,online:true}]:[]}); return json({players});
  }
  return json({error:"unknown_action"},400);
});
