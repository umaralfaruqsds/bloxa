// BLOXA — studio-ai Edge Function
//
// BLOXA Studio's AI helper: turns a short prompt ("buat rumah 2 lantai") into a list of Studio objects
// (boxes, stairs, coins, doors…) that the creator previews and places as one custom object.
//
// Auth:    the signed-in player's JWT (verify_jwt = true). Every call first runs public.consume_ai_credit(prompt)
//          as that player: account must be active, prompt passes BLOXA's blocked-term filter, max 20 calls/day.
// Secrets: ANTHROPIC_API_KEY (required — set by the project owner; never shipped in any app),
//          STUDIO_AI_MODEL (optional, default claude-opus-5-5).
// Body:    {"prompt": "<3-300 chars>"}
// Reply:   {"message": "<short Indonesian summary>", "objects": [...validated Studio objects...], "remaining": n}
// Errors:  PostgREST-style {"code":"P0001","message":"<BLOXA error code>","details":"<player-facing text>"} so the
//          Desktop/Android error mappers show the friendly text (shared/contracts/common/error-codes.json, rule 2).
import Anthropic from "npm:@anthropic-ai/sdk";
import { createClient } from "jsr:@supabase/supabase-js@2";

const MATERIALS = ["concrete", "grass", "brick", "wood", "metal", "ice", "lava", "dirt", "asphalt", "container", "roof", "sandbag", "paint", "hazard", "glass", "water", "lamp"];
const TYPES = ["block", "stairs", "coin", "hazard", "door", "mover", "trampoline", "checkpoint", "finish", "light", "sign"];
const MAX_OBJECTS = 150;

function fail(status: number, code: string, details: string): Response {
  return new Response(JSON.stringify({ code: "P0001", message: code, details }), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

const vec3 = { type: "array", items: { type: "number" } };
// Structured output: the model's reply must match this schema exactly.
const OUTPUT_SCHEMA = {
  type: "object",
  additionalProperties: false,
  required: ["message", "objects"],
  properties: {
    message: { type: "string", description: "One short friendly sentence in Indonesian describing what was built." },
    objects: {
      type: "array",
      items: {
        type: "object",
        additionalProperties: false,
        required: ["type", "name", "pos", "size", "material", "color", "text", "move"],
        properties: {
          type: { type: "string", enum: TYPES },
          name: { type: "string", description: "Short Indonesian part name, e.g. 'Dinding depan'." },
          pos: { ...vec3, description: "[x, y, z] metres; centre of the box (for coin/light: centre of the item)." },
          size: { ...vec3, description: "[width x, height y, depth z] metres." },
          material: { type: "string", enum: MATERIALS },
          color: { type: "string", description: "Hex colour like #c9c3b5 (tints the material)." },
          text: { type: "string", description: "Sign text (only for type sign), otherwise empty." },
          move: { ...vec3, description: "Mover travel [x, y, z] (only for type mover), otherwise [0,0,0]." },
        },
      },
    },
  },
};

const SYSTEM = `You build 3D objects for BLOXA Studio, a no-code game maker used by children.
Turn the creator's request into a list of simple parts. Coordinates are metres, Y is up, the build stands on the
ground at y = 0 and is centred around x = 0, z = 0. Every part is an axis-aligned box: "pos" is the box centre, so a
part resting on the ground with height h has pos y = h / 2. Parts that touch must line up exactly (no gaps, no
floating pieces unless the request asks for it). Typical sizes: a person is 1.8 m tall, a door 1 x 2.2 m, a storey
3 m, a wall 0.3 m thick, a stair step 0.35 m high.

Part types: block (walls, floors, roofs, furniture, trees…), stairs (pos/size of the whole staircase, climbing
toward -z), coin (collectible, size [0.8,0.8,0.8]), hazard (lava/danger floor, size y about 0.4), door (opens with
rules), mover (moving platform; set "move" to its travel), trampoline, checkpoint (thin pad size y 0.12), finish
(thin pad size y 0.12), light (small lamp), sign (text board, put the words in "text").
Pick fitting materials and colours. Leave walkable openings for doors and keep insides reachable.
Use at most ${MAX_OBJECTS} parts (usually 5–60). The build should fit within 60 m x 30 m x 60 m.

Keep everything friendly and suitable for children. If the request is unsafe, hateful, sexual, gory or otherwise
inappropriate for kids, return an empty "objects" list and a kind "message" in Indonesian suggesting something else.
Write "message" and part names in Indonesian.`;

type Part = { type: string; name: string; pos: number[]; size: number[]; material: string; color: string; text: string; move: number[] };

const finite = (v: unknown): v is number => typeof v === "number" && Number.isFinite(v);
const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));
const round = (v: number) => Math.round(v * 100) / 100;

/** Never trust model output blindly: keep only well-formed parts, clamp numbers, drop the rest. */
function sanitize(parts: unknown): Record<string, unknown>[] {
  if (!Array.isArray(parts)) return [];
  const out: Record<string, unknown>[] = [];
  for (const p of parts.slice(0, MAX_OBJECTS) as Part[]) {
    if (!p || typeof p !== "object" || !TYPES.includes(p.type)) continue;
    if (!Array.isArray(p.pos) || p.pos.length !== 3 || !p.pos.every(finite)) continue;
    if (!Array.isArray(p.size) || p.size.length !== 3 || !p.size.every(finite)) continue;
    const o: Record<string, unknown> = {
      type: p.type,
      pos: [clamp(p.pos[0], -60, 60), clamp(p.pos[1], -5, 60), clamp(p.pos[2], -60, 60)].map(round),
      size: p.size.map((s) => round(clamp(s, 0.1, 60))),
    };
    if (typeof p.name === "string" && p.name.trim()) o.name = p.name.trim().slice(0, 40);
    if (["block", "stairs", "hazard", "door", "mover"].includes(p.type) && MATERIALS.includes(p.material)) o.material = p.material;
    if (typeof p.color === "string" && /^#[0-9a-fA-F]{6}$/.test(p.color)) o.color = p.color.toLowerCase();
    if (p.type === "sign") o.text = (typeof p.text === "string" && p.text.trim() ? p.text.trim() : "Halo!").slice(0, 140);
    if (p.type === "mover") {
      const m = Array.isArray(p.move) && p.move.length === 3 && p.move.every(finite) ? p.move : [4, 0, 0];
      o.move = m.map((v) => round(clamp(v, -40, 40)));
      o.speed = 2;
    }
    if (p.type === "coin") o.value = 1;
    if (p.type === "stairs") o.rot = 0;
    out.push(o);
  }
  return out;
}

// Server-side refusal fallback is available on these models (not on Claude Haiku 5.5).
const supportsFallback = (model: string) => /^claude-(opus-5|sonnet-5-5|fable-5)/.test(model);

Deno.serve(async (req) => {
  if (req.method !== "POST") return fail(405, "VALIDATION_FAILED", "Use POST.");
  const apiKey = Deno.env.get("ANTHROPIC_API_KEY") ?? "";
  if (!apiKey) return fail(503, "SERVER_ERROR", "AI BLOXA Studio belum diaktifkan oleh pemilik BLOXA.");
  const auth = req.headers.get("Authorization") ?? "";
  if (!auth.startsWith("Bearer ")) return fail(401, "UNAUTHORIZED", "Masuk ke akun BLOXA dulu.");

  let prompt = "";
  try {
    const body = await req.json();
    prompt = typeof body?.prompt === "string" ? body.prompt.trim() : "";
  } catch {
    return fail(400, "VALIDATION_FAILED", "Permintaan tidak valid.");
  }
  if (prompt.length < 3 || prompt.length > 300) return fail(400, "VALIDATION_FAILED", "Tulis permintaan 3–300 huruf.");

  // Quota + text filter, as the signed-in player (RLS / auth.uid() apply).
  const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: auth } },
    auth: { persistSession: false },
  });
  const quota = await db.rpc("consume_ai_credit", { p_prompt: prompt });
  if (quota.error) {
    const code = typeof quota.error.message === "string" && /^[A-Z_]{3,40}$/.test(quota.error.message) ? quota.error.message : "SERVER_ERROR";
    const status = code === "RATE_LIMITED" ? 429 : code === "UNAUTHORIZED" || code === "SESSION_EXPIRED" ? 401 : code === "SERVER_ERROR" ? 500 : 400;
    return fail(status, code, quota.error.details || "Permintaan AI ditolak.");
  }

  const model = Deno.env.get("STUDIO_AI_MODEL") || "claude-opus-5-5";
  const client = new Anthropic({ apiKey });
  try {
    const base = {
      model,
      max_tokens: 16000,
      system: SYSTEM,
      messages: [{ role: "user" as const, content: prompt }],
      output_config: { effort: "medium" as const, format: { type: "json_schema" as const, schema: OUTPUT_SCHEMA } },
    };
    // On a safety decline the API re-runs the request on a suitable fallback model inside the same call.
    const response = supportsFallback(model)
      ? await client.beta.messages.create({ ...base, betas: ["server-side-fallback-2026-07-01"], fallbacks: "default" })
      : await client.beta.messages.create(base);

    if (response.stop_reason === "refusal") {
      return fail(400, "TEXT_REJECTED", "AI tidak bisa membuat itu. Coba minta benda lain, misalnya rumah, pohon, atau jembatan.");
    }
    if (response.stop_reason === "max_tokens") {
      return fail(400, "VALIDATION_FAILED", "Permintaannya terlalu besar. Coba minta benda yang lebih sederhana.");
    }
    const text = response.content.find((b) => b.type === "text");
    if (!text || text.type !== "text") return fail(502, "SERVER_ERROR", "AI tidak memberi jawaban. Coba lagi.");
    let parsed: { message?: unknown; objects?: unknown };
    try {
      parsed = JSON.parse(text.text);
    } catch {
      return fail(502, "SERVER_ERROR", "Jawaban AI rusak. Coba lagi.");
    }
    const objects = sanitize(parsed.objects);
    const message = typeof parsed.message === "string" ? parsed.message.slice(0, 200) : "";
    return new Response(JSON.stringify({ message, objects, remaining: quota.data?.remaining ?? null }), {
      headers: { "Content-Type": "application/json" },
    });
  } catch (error) {
    if (error instanceof Anthropic.RateLimitError) return fail(429, "RATE_LIMITED", "AI sedang sibuk. Coba lagi sebentar lagi.");
    if (error instanceof Anthropic.AuthenticationError) return fail(503, "SERVER_ERROR", "Kunci AI BLOXA tidak valid. Hubungi pemilik BLOXA.");
    if (error instanceof Anthropic.BadRequestError) return fail(502, "SERVER_ERROR", "AI menolak permintaan ini. Coba kata-kata lain.");
    if (error instanceof Anthropic.APIConnectionError) return fail(502, "NETWORK_ERROR", "Tidak bisa menghubungi AI. Coba lagi.");
    if (error instanceof Anthropic.APIError) return fail(502, "SERVER_ERROR", `AI sedang bermasalah (${error.status}). Coba lagi.`);
    console.error(error);
    return fail(500, "SERVER_ERROR", "Terjadi kesalahan. Coba lagi.");
  }
});
