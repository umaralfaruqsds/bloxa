// BLOXA — grant-reward Edge Function
//
// Lets TRUSTED game servers award approved virtual-credit rewards (public.credit_rewards) to a player.
// Clients can never call public.grant_reward directly (EXECUTE is granted to service_role only).
//
// Auth: header `x-bloxa-reward-secret` must equal the REWARD_SERVER_SECRET function secret
//       (constant-time compare). Fails closed if the secret is not configured.
// Body: {"user_id": uuid, "reward_id": "game_completed", "idempotency_key": "<8-100 chars, unique per award>"}
// Response: CreditResult (shared/contracts/marketplace/purchase-result.schema.json) or {"error":{code,message}}.
import { createClient } from "jsr:@supabase/supabase-js@2";

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const REWARD = /^[a-z0-9_]{2,40}$/;

function error(status: number, code: string, message: string): Response {
  return new Response(JSON.stringify({ error: { code, message } }), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function timingSafeEqual(a: string, b: string): boolean {
  const ea = new TextEncoder().encode(a);
  const eb = new TextEncoder().encode(b);
  let diff = ea.length ^ eb.length;
  for (let i = 0; i < Math.max(ea.length, eb.length); i++) diff |= (ea[i] ?? 0) ^ (eb[i] ?? 0);
  return diff === 0;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return error(405, "VALIDATION_FAILED", "Use POST.");

  const secret = Deno.env.get("REWARD_SERVER_SECRET") ?? "";
  if (secret.length < 32) return error(503, "SERVER_ERROR", "Reward service is not configured.");
  if (!timingSafeEqual(req.headers.get("x-bloxa-reward-secret") ?? "", secret)) {
    return error(401, "UNAUTHORIZED", "Invalid reward server credentials.");
  }

  let body: { user_id?: unknown; reward_id?: unknown; idempotency_key?: unknown };
  try {
    body = await req.json();
  } catch {
    return error(400, "VALIDATION_FAILED", "Body must be JSON.");
  }
  const { user_id, reward_id, idempotency_key } = body;
  if (typeof user_id !== "string" || !UUID.test(user_id) ||
      typeof reward_id !== "string" || !REWARD.test(reward_id) ||
      typeof idempotency_key !== "string" || idempotency_key.length < 8 || idempotency_key.length > 100) {
    return error(400, "VALIDATION_FAILED", "user_id, reward_id and idempotency_key are required.");
  }

  // SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY are injected by the Edge runtime; never shipped to clients.
  const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data, error: rpcError } = await admin.rpc("grant_reward", {
    p_user_id: user_id,
    p_reward_id: reward_id,
    p_idempotency_key: `server:${idempotency_key}`,
  });
  if (rpcError) {
    // P0001 business errors carry the BLOXA code in message and the human text in details.
    const code = rpcError.code === "P0001" ? rpcError.message : "SERVER_ERROR";
    const status = code === "NOT_FOUND" ? 404 : code === "REWARD_LIMIT_REACHED" ? 409 : code === "SERVER_ERROR" ? 500 : 400;
    return error(status, code, rpcError.details || "Reward could not be granted.");
  }
  return new Response(JSON.stringify(data), { headers: { "Content-Type": "application/json" } });
});
